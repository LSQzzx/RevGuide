package rev

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.jupiter.api.Test

class ReportTest {
    @Test
    fun readingSurfacesShareInlineEmphasisAndCode() {
        val text = readingText("检查 **标志** 和 `header[0]`。", Color.Cyan)
        check(text.text == "检查 标志 和 header[0]。")
        val (emphasis, code) = text.spanStyles
        check(text.text.substring(emphasis.start, emphasis.end) == "标志")
        check(emphasis.item.fontWeight == FontWeight.SemiBold)
        check(text.text.substring(code.start, code.end) == "header[0]")
        check(code.item.fontFamily == FontFamily.Monospace && code.item.color == Color.Cyan)
        check(readingText("a * b, **unfinished", Color.Gray).text == "a * b, **unfinished")
    }

    @Test
    fun separatesMarkdownAndPreservesCode() {
        val parts =
            reportParts(
                """
            ## Header

            Read **four** bytes.
            ```c
            if(x < 3) {
              return -1;
            }
            ```
            |offset|field|
            |---:|:---|
            |0|magic|
            |4|version|
            - next check
        """
                    .trimIndent()
            )
        check(parts[0] == ReportPart.Paragraph("Header", true))
        check(parts[1] == ReportPart.Paragraph("Read **four** bytes."))
        check(parts[2] == ReportPart.Snippet("c", "if(x < 3) {\n  return -1;\n}"))
        check((parts[3] as ReportPart.Grid).rows.last() == listOf("4", "version"))
        check(parts[4] == ReportPart.Paragraph("• next check"))
    }

    @Test
    fun legacyReportsAndPartialCode() {
        val parts = reportParts("【最终分析报告】\n二、结构恢复\n```asm\nmov w0, w1")
        check((parts[0] as ReportPart.Paragraph).heading)
        check((parts[1] as ReportPart.Paragraph).heading)
        check(parts[2] == ReportPart.Snippet("asm", "mov w0, w1"))
    }
}
