package rev

import java.io.File
import java.sql.*
import java.util.UUID

fun uid()=UUID.randomUUID().toString()
data class Branch(val id:String,val sample:String,val file:String,val name:String,val path:String)
class Store(val home:File):AutoCloseable {
    private val db=org.sqlite.JDBC().connect("jdbc:sqlite:"+File(home,"workspace.sqlite"),java.util.Properties())
    init {
        db.createStatement().use{it.execute("PRAGMA journal_mode=WAL")}
        exec("CREATE TABLE IF NOT EXISTS branches(id TEXT PRIMARY KEY,sample TEXT,file TEXT,name TEXT,path TEXT,UNIQUE(sample,name))")
    }
    @Synchronized fun exec(sql:String,vararg values:Any?):Int=db.prepareStatement(sql).use{ s->
        values.forEachIndexed{i,x->s.setObject(i+1,x)}
        s.executeUpdate()
    }
    @Synchronized fun <T> query(sql:String,vararg values:Any?,read:(ResultSet)->T):List<T> = db.prepareStatement(sql).use{ s->
        values.forEachIndexed{i,x->s.setObject(i+1,x)}
        s.executeQuery().use { r-> buildList {while(r.next())add(read(r))} }
    }
    fun branches()=query("SELECT * FROM branches ORDER BY rowid"){
        Branch(it.getString(1),it.getString(2),it.getString(3),it.getString(4),it.getString(5))
    }
    fun add(b:Branch)=exec("INSERT INTO branches VALUES(?,?,?,?,?)",b.id,b.sample,b.file,b.name,b.path)
    override fun close()=db.close()
}
