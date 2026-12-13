package rev

import java.io.File
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StepLogTest {
    private fun step(op: String, result: String, fields: String = "") =
        Step(Decision(obj("""{"op":"$op"$fields}""")), result, "base", "A")

    @Test
    fun legacyRecordingFiltersAndRoundTrips(@TempDir home: File) {
        val functions = step("functions", "main\nhelper")
        val old =
            listOf(
                step("import", "sample"),
                functions,
                step("decompile", "main"),
                step("data", "Error: Address required"),
                step("data", " "),
                step(
                    "data",
                    "header",
                    ""","evidence":[3,5],"reviewOf":5,"finding":"bad review" """,
                ),
                step("decompile", "foo"),
                step("decompile", "bar"),
                step("decompile", "baz"),
                step("functions", "", ""","offset":8"""),
                step("strings", "example"),
                functions,
                functions,
                step("listing", "a", ""","evidence":[7,8,12,13]"""),
                step("listing", "b"),
                step("listing", "c"),
                step("data", "x"),
                step("data", "y"),
                step(
                    "finish",
                    "done",
                    ""","reviewOf":18,"evidence":[3,6,7,8,9,11,14,15,16,17,18]""",
                ),
            )
        val log = StepLog()
        val more = step("recall", "y", ""","source":13,"evidence":[4,13]""")
        val projected =
            Store(home).use { db ->
                old.forEachIndexed { i, s -> db.append("b", i + 1, s) }
                val steps = log.load(db.historyRows("b"))
                check(steps.size == 14 && log.storedNumber(12) == 18 && log.storedNumber(13) == 19)
                check(steps[3].evidenceIds == listOf(3) && "finding" !in steps[3].d.args)
                check(steps.lesson(2)!!.review == null)
                check(steps[8].evidenceIds == listOf(5, 6, 2))
                check(
                    steps.last().evidenceIds == (3..13).toList() &&
                        steps.last().d.args.str("reviewOf") == "13"
                )
                check(log.append(more) { n, s -> db.append("b", n, s) } == null)
                check(db.history("b").take(19) == old)
                val saved = db.history("b").last()
                check(saved.d.args.str("source") == "18" && saved.evidenceIds == listOf(6, 18))
                steps + more
            }
        Store(home).use { db ->
            check(StepLog().load(db.historyRows("b")) == projected)
            val fork =
                StepLog().load(db.historyRows("b").takeWhile { it.first <= log.storedNumber(12) })
            check(fork == projected.take(13))
        }
    }

    @Test
    fun attemptsNeverReachStorageOrConsumeANumber() {
        val log = StepLog()
        val rows = mutableListOf<Pair<Int, Step>>()
        fun record(s: Step) = log.append(s) { n, r -> rows.add(n to r) }
        val read = step("functions", "main")
        check(record(read) == null)
        for (s in
            listOf(
                step("comment", "Error: protected"),
                step("data", " "),
                step("calls", "Callers\n\nCallees\n"),
                step("recall", "No matching evidence"),
                step("references", ""),
            )) {
            check(record(s)!!.feedback().contains("Unrecorded attempt"))
        }
        check(record(read)!!.duplicateOf == 1)
        check(rows.size == 1 && log.lastStored == 1)
        check(
            runCatching { log.append(step("data", "abc")) { _, _ -> error("storage failed") } }
                .isFailure
        )
        check(record(step("data", "abc")) == null && rows.last().first == 2)
    }

    @Test
    fun distinctTargetsSnapshotsSessionsAndCheckpointsSurvive() {
        val log = StepLog()
        val listing = step("listing", "ret", ""","address":"100" """)
        val write = step("comment", "ok")
        val keep =
            listOf(
                listing,
                listing.copy(session = "B"),
                step("listing", "ret", ""","address":"101" """),
                step("listing", "ret", ""","address":"100","offset":50"""),
                step("listing", "ret", ""","address":"100","hypothesis":"new" """),
                listing.copy(result = "changed"),
                write,
                write,
                listing,
                listing.copy(snapshot = "new"),
                step("manual", ""),
                step("navigate", "ret"),
                step("finish", ""),
            )
        for (s in keep) check(log.append(s) { _, _ -> } == null)
    }
}
