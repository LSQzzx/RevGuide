package rev

import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test

class WalkthroughTest {
    private fun step(session: String, out: String, review: Int? = null, quote: String = "") =
        Step(
            Decision(
                buildJsonObject {
                    put("op", "decompile")
                    put("address", "ram:4000")
                    put("assessment", "prior")
                    if (review != null) {
                        put("reviewOf", review)
                        put("quote", quote)
                        put("finding", "checked")
                    }
                }
            ),
            out,
            session = session,
        )

    @Test
    fun verifiedLineAndOrdering() {
        val first = step("a", "if (n < 1) return;\nreturn size;")
        val visible = listOf(first)
        check(visible.lesson(0)!!.conclusion.isEmpty())
        val reviewed = (visible + step("a", "second", 1, "return size;")).lesson(0)!!
        check(reviewed.conclusion == "checked" && reviewed.excerpt == "return size;")
        check("invented" !in excerptFor(first, "invented"))
        check((visible + step("b", "second", 1)).lesson(0)!!.review == null)
        check(
            listOf(step("a", "Error: no result"), step("a", "second", 1))
                .lesson(0)!!
                .conclusion
                .isBlank()
        )
    }

    @Test
    fun sessionBoundaries() {
        val steps =
            listOf(
                step("", "common"),
                step("a", "privateA"),
                step("b", "privateB"),
                step("a", "otherA"),
            )
        val visible = sessionIndices(steps, "a", setOf("a", "b")).toSet()
        check(visible == setOf(0, 1, 3))
        val mem = Memory()
        val prompt = mem.prompt("Explain", "", "", steps, 3000, visible)
        check("privateB" !in prompt && "#4" in prompt && "otherA" in prompt)
        check("privateB" !in mem.recall(steps, "private", 0, visible = visible))
        check(runCatching { mem.recall(steps, "", 0, 3, visible = visible) }.isFailure)
    }
}
