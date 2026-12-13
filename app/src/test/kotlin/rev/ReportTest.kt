package rev

import org.junit.jupiter.api.Test

class ReportTest {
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
