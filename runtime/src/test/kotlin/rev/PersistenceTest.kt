package rev

import java.io.File
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PersistenceTest {
    @Test
    fun restartAndRecall(@TempDir root: File) {
        val mem = Memory()
        val steps = mutableListOf<Step>()
        Store(root).use { db ->
            db.session("a", "s", "review", "working")
            repeat(1010) { i ->
                val step =
                    Step(
                        Decision(
                            buildJsonObject {
                                put("op", "listing")
                                put("address", "ram:$i")
                            }
                        ),
                        "fact $i " + "x".repeat(200),
                        session = "s",
                    )
                steps.add(step)
                db.append("a", i + 1, step)
            }
        }
        Store(root).use { db ->
            check(db.sessions("a").single().state == "paused")
            check(db.history("a") == steps && db.history("b").isEmpty())
            val prompt = mem.prompt("review", "info", "", steps, 1500)
            check(Tokens.count(prompt) <= 1500 && prompt.contains("fact 1009"))
            check(mem.recall(steps, "ram:7", 0).contains("fact 7 "))
            repeat(5) { mem.observe(steps.first()) }
            check(mem.repeats == 4)
        }
    }
}
