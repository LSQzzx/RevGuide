package rev

import java.io.File
import java.sql.*
import java.util.UUID

fun uid() = UUID.randomUUID().toString()

data class Branch(
    val id: String,
    val sample: String,
    val file: String,
    val name: String,
    val path: String,
)

data class Session(
    val id: String,
    val goal: String,
    val state: String,
    val review: OpenCheck? = null,
)

class Store(val home: File) : AutoCloseable {
    private val db =
        org.sqlite
            .JDBC()
            .connect("jdbc:sqlite:" + File(home, "workspace.sqlite"), java.util.Properties())

    init {
        db.createStatement().use { it.execute("PRAGMA journal_mode=WAL") }
        exec(
            "CREATE TABLE IF NOT EXISTS steps(branch TEXT,seq INTEGER,args TEXT,result TEXT,snap TEXT,session TEXT,inp INT,outp INT,cost REAL,PRIMARY KEY(branch,seq))"
        )
        exec(
            "CREATE TABLE IF NOT EXISTS sessions(id TEXT PRIMARY KEY,branch TEXT,goal TEXT,state TEXT)"
        )
        exec(
            "CREATE TABLE IF NOT EXISTS session_checks(branch TEXT,session TEXT PRIMARY KEY,kind TEXT,detail TEXT,lead TEXT,after_step INTEGER)"
        )
        exec(
            """CREATE TABLE IF NOT EXISTS questions(branch TEXT NOT NULL,session TEXT NOT NULL,
            seq INTEGER NOT NULL,question TEXT NOT NULL,answer TEXT NOT NULL)"""
        )
        exec("CREATE INDEX IF NOT EXISTS questions_by_step ON questions(branch,session,seq)")
        exec("CREATE TABLE IF NOT EXISTS pending(branch TEXT PRIMARY KEY, detail TEXT)")
        exec("CREATE TABLE IF NOT EXISTS ancestry(branch TEXT PRIMARY KEY,parent TEXT,seq INT)")
        exec(
            "CREATE TABLE IF NOT EXISTS usage_total(branch TEXT, session TEXT, inp INTEGER,outp INTEGER,cached INTEGER,usd REAL,missing INTEGER,PRIMARY KEY(branch,session))"
        )
        exec("UPDATE sessions SET state='paused' WHERE state='working'")
        exec(
            "CREATE TABLE IF NOT EXISTS branches(id TEXT PRIMARY KEY,sample TEXT,file TEXT,name TEXT,path TEXT,UNIQUE(sample,name))"
        )
    }

    @Synchronized
    fun exec(sql: String, vararg values: Any?): Int =
        db.prepareStatement(sql).use { s ->
            values.forEachIndexed { i, x -> s.setObject(i + 1, x) }
            s.executeUpdate()
        }

    @Synchronized
    fun <T> query(sql: String, vararg values: Any?, read: (ResultSet) -> T): List<T> =
        db.prepareStatement(sql).use { s ->
            values.forEachIndexed { i, x -> s.setObject(i + 1, x) }
            s.executeQuery().use { r -> buildList { while (r.next()) add(read(r)) } }
        }

    fun branches() =
        query("SELECT * FROM branches ORDER BY rowid") {
            Branch(
                it.getString(1),
                it.getString(2),
                it.getString(3),
                it.getString(4),
                it.getString(5),
            )
        }

    fun add(b: Branch) =
        exec("INSERT INTO branches VALUES(?,?,?,?,?)", b.id, b.sample, b.file, b.name, b.path)

    @Synchronized
    fun <T> transaction(block: () -> T): T {
        db.autoCommit = false
        try {
            return block().also { db.commit() }
        } catch (t: Throwable) {
            db.rollback()
            throw t
        } finally {
            db.autoCommit = true
        }
    }

    fun history(id: String) = historyRows(id).map { it.second }

    fun historyRows(id: String) =
        query("SELECT * FROM steps WHERE branch=? ORDER BY seq", id) {
            it.getInt("seq") to
                Step(
                    Decision(obj(it.getString("args")), it.getInt("inp"), it.getInt("outp")),
                    it.getString("result"),
                    it.getString("snap"),
                    it.getString("session"),
                    it.getDouble("cost").takeUnless { _ -> it.wasNull() },
                )
        }

    fun append(id: String, n: Int, s: Step) = transaction {
        exec(
            "INSERT INTO steps VALUES(?,?,?,?,?,?,?,?,?)",
            id,
            n,
            s.d.args.toString(),
            s.result,
            s.snapshot,
            s.session,
            s.d.input,
            s.d.output,
            s.cost,
        )
        exec("DELETE FROM pending WHERE branch=?", id)
    }

    fun sessions(id: String) =
        query(
            "SELECT s.*,c.kind,c.detail,c.lead,c.after_step FROM sessions s LEFT JOIN session_checks c ON s.id=c.session AND s.branch=c.branch WHERE s.branch=? ORDER BY s.rowid DESC",
            id,
        ) { row ->
            val review =
                row.getString("kind")?.let {
                    OpenCheck(
                        it,
                        row.getString("detail"),
                        row.getString("lead"),
                        row.getInt("after_step"),
                    )
                }
            Session(row.getString("id"), row.getString("goal"), row.getString("state"), review)
        }

    fun session(
        branch: String,
        id: String,
        goal: String,
        state: String,
        review: OpenCheck? = null,
    ) = transaction {
        exec(
            "INSERT INTO sessions VALUES(?,?,?,?) ON CONFLICT(id) DO UPDATE SET goal=excluded.goal,state=excluded.state",
            id,
            branch,
            goal,
            state,
        )
        if (review == null) exec("DELETE FROM session_checks WHERE session=?", id)
        else
            exec(
                "INSERT OR REPLACE INTO session_checks VALUES(?,?,?,?,?,?)",
                branch,
                id,
                review.kind,
                review.detail,
                review.next,
                review.afterStep,
            )
    }

    fun usage(branch: String, session: String): Usage {
        val existing =
            query(
                    "SELECT inp,outp,cached,usd,missing FROM usage_total WHERE branch=? AND session=?",
                    branch,
                    session,
                ) {
                    Usage(
                        it.getLong(1),
                        it.getLong(2),
                        it.getLong(3),
                        it.getDouble(4),
                        it.getInt(5),
                    )
                }
                .firstOrNull()
        // Pre-upgrade steps did not distinguish absent prices from free requests.
        return existing
            ?: query(
                    "SELECT sum(inp),sum(outp),sum(cost),sum(CASE WHEN (inp+outp)>0 AND coalesce(cost,0)=0 THEN 1 ELSE 0 END) FROM steps WHERE branch=? AND session=?",
                    branch,
                    session,
                ) {
                    Usage(it.getLong(1), it.getLong(2), 0, it.getDouble(3), it.getInt(4))
                }
                .single()
    }

    fun charge(branch: String, session: String, delta: Usage) = transaction {
        val total = usage(branch, session) + delta
        exec(
            "INSERT OR REPLACE INTO usage_total VALUES(?,?,?,?,?,?,?)",
            branch,
            session,
            total.input,
            total.output,
            total.cached,
            total.usd,
            total.missing,
        )
        total
    }

    override fun close() = db.close()
}
