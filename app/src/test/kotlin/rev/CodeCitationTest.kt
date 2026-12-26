package rev

import org.junit.jupiter.api.Test

class CodeCitationTest {
    private val saved = "iVar7 = *piVar3 + (int)uVar9;"
    private val shown = "iVar12 = *piVar1 + (int)uVar4;"

    private fun resolve(line: String = saved, quote: String = line, live: List<String> = listOf(shown),
        anchors: List<Int> = live.indices.toList(), exact: Int? = null) =
        resolveCitation(EvidencePoint("", quote, line, ""), exact, anchors) { live[it] }

    @Test fun followRenumberedLocalsOnlyAtTheirInstruction() {
        check(resolve() == CodeCitation(0, shown))
        check(resolve(quote = "*piVar3") == CodeCitation(0, "*piVar1"))
        check(resolve(anchors = emptyList()) == null)
        check(resolve(live = listOf(saved, shown), anchors = listOf(1), exact = 0) == CodeCitation(1, shown))
        check(resolve(live = listOf(shown, shown)) == null)
    }

    @Test fun keepOriginalExactMatchForUnmappedLines() {
        check(resolve(live = listOf(saved), anchors = emptyList(), exact = 0) == CodeCitation(0, saved))
        check(resolve(anchors = emptyList(), exact = -1) == null)
    }

    @Test fun rejectDifferentStatementOrUnrelatedNames() {
        for (different in listOf(shown.replace("+", "-"), shown.replace("int", "short"),
            shown.replace("uVar4", "uVar4 + 1"), shown.replace("piVar1", "pcVar1"))) {
            check(resolve(live = listOf(different)) == null)
        }
        check(resolve("return 11;", live = listOf("return 12;")) == null)
        check(resolve("return input1;", live = listOf("return input2;")) == null)
        check(resolve("return \"iVar2\";", live = listOf("return \"iVar7\";")) == null)
        check(resolve(quote = "Var7") == null)
    }

    @Test fun preserveRepeatedOperandIdentity() {
        check(resolve("iVar1 = iVar1 + 3;", live = listOf("iVar4 = iVar4 + 3;")) != null)
        check(resolve("iVar1 = iVar1 + 3;", live = listOf("iVar4 = iVar5 + 3;")) == null)
        check(resolve("iVar1 = iVar2 + 3;", live = listOf("iVar4 = iVar4 + 3;")) == null)
    }
}
