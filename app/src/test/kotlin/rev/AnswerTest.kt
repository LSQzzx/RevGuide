package rev

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Test

class AnswerTest {
    private fun point(note: String, quote: String) = EvidencePoint(note, quote, quote, "")
    private fun AnswerPart.prose() = readingText((part as ReportPart.Paragraph).value, Color.Blue).text

    @Test
    fun linksStayInTheirOwnSentenceAfterFormatting() {
        val points = listOf(point("DEMO", "0x4f4d4544"), point("返回错误", "return -1;"))
        val text = "先看**第 1 步**的 `DEMO`，不符合就返回错误。再对照 #3 和 Step 3。"
        val p = answerParts(text, setOf(1, 3), points, setOf(1, 3)).single()
        val visible = p.prose()
        check(visible == "先看第 1 步的 DEMO，不符合就返回错误。再对照 #3 和 Step 3。")
        check(p.mentions.filter { it.step != null }.map { visible.substring(it.range) } ==
            listOf("第 1 步", "#3", "Step 3"))
        check(p.mentions.filter { it.point != null }.map { visible.substring(it.range) } ==
            listOf("DEMO", "返回错误"))
    }

    @Test
    fun namedLinksKeepLaterArrowOffsets() {
        val text = "从[导入样本](#step-1)到 #3，验证 `DEMO`。"
        val answer = answerParts(text, setOf(1, 3), listOf(point("DEMO", "0x4f4d4544"))).single()
        val (rich, spans) = decorateSteps(readingText(text, Color.Blue), answer.mentions)
        check(rich.text == "从导入样本\u202f↗到 #3\u202f↗，验证 DEMO。")
        check(rich.text.substring(spans.single { it.point == 0 }.range) == "DEMO")
        check(spans.mapNotNull { it.step } == listOf(1, 3))
    }

    @Test
    fun sideRepliesDoNotAppendUnmentionedNotes() {
        val response = answerParts("Matches `DEMO`.", points = listOf(
            point("DEMO", "0x4f4d4544"), point("failure", "return -1;"),
        ), preserveNotes = false).single()
        check(response.mentions.single().point == 0)
        check(response.prose() == "Matches DEMO.")
    }

    @Test
    fun exportedMarkdownPreservesLabelsAndCode() {
        val text = "见[解析](#step-2)和第 1 步，忽略 #99。\n```\n#1\n```"
        check(markdownSteps(text, setOf(1, 2)) == text.replace("第 1 步", "[第 1 步](#step-1)"))
    }

    @Test
    fun ignoresUncitedStepsAndFencedCode() {
        val parts = answerParts("第 2 步和 #91\n```asm\nadd x0, #1\n```", setOf(1))
        check(parts.all { it.mentions.isEmpty() })
        check((parts.last().part as ReportPart.Snippet).code == "add x0, #1")
    }

    @Test
    fun citationsBelongToTheirOwnCells() {
        val grid = answerParts("|步骤|结果|\n|---|---|\n|#2|**不匹配**|", setOf(2),
            listOf(point("不匹配", "return -1;")), setOf(2)).single()
        check(grid.mentions.single { it.step == 2 }.cell == 2)
        check(grid.mentions.single { it.point == 0 }.cell == 3)
    }

    @Test
    fun oldRecordsKeepTheirTargetsWithoutAnExtraList() {
        val p = answerParts("失败返回 -1。", setOf(1, 2), listOf(point("", "return -1;")),
            setOf(1, 9)).single()
        check(p.prose() == "失败返回 -1。 #1")
        check(p.mentions.mapNotNull { it.step } == listOf(1))
        check(p.prose().substring(p.mentions.single { it.point == 0 }.range) == "-1")
    }
}
