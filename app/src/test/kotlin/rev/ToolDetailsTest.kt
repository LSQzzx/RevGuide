package rev

import org.junit.jupiter.api.Test

class ToolDetailsTest {
    @Test
    fun showToolArgumentsAndMeasuredResult() {
        val s =
            Step(
                Decision(obj("""{"op":"data","address":"001000","length":24}""")),
                "001000 · 8 bytes\n00 01 02 03 04 05 06 07",
            )
        val detail = checkNotNull(toolDetails(s, "demo", "header"))
        check(detail.name.contains("Memory") && detail.name.endsWith("data"))
        check(
            detail.action.contains("header · 001000") &&
                "24 字节" in detail.action &&
                detail.summary == "实际读到 8 字节"
        )
        val page =
            Step(
                Decision(obj("""{"op":"functions","query":"read","offset":80}""")),
                "read_1\nread_2",
            )
        val en = checkNotNull(toolDetails(page, "demo", zh = false))
        check(
            "read" in en.action &&
                "81" in en.action &&
                "2 internal functions" in en.summary &&
                "End of results" in en.summary
        )
        check(toolDetails(page.copy(result = ""), "demo")!!.summary.isEmpty())
    }

    @Test
    fun localizedOperationDescriptions() {
        for (op in reads + writes + listOf("import", "manual")) {
            val s = Step(Decision(obj("""{"op":"$op","address":"123"}""")), "out")
            if (op == "finish") check(toolDetails(s, "demo") == null)
            else {
                val zh = checkNotNull(toolDetails(s, "demo"))
                val en = checkNotNull(toolDetails(s, "demo", zh = false))
                check(zh.action != en.action && op in zh.name && "{" !in zh.action)
            }
        }
    }
}
