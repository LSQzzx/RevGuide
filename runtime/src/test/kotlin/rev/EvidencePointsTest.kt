package rev

import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test

class EvidencePointsTest {
    private fun lesson(op: String, result: String, hints: String, reviewOf: Int = 4): Lesson {
        val step = Step(Decision(obj("""{"op":"$op","address":"ram:00001000"}""")), result)
        val review = Decision(obj("""{"reviewOf":$reviewOf,$hints}"""))
        return Lesson(step, 4, review, excerptFor(step, review.args.str("quote")))
    }

    @Test
    fun onlyUniqueCitationsFromThisStep() {
        val result = "if (x == 3) {\nreturn -1;\n}\nreturn 2;\nreturn 2;"
        val hints = """"points":[{"quote":"x == 3","note":"gate"},{"quote":"return -1","note":"exit"},{"quote":"return 2","note":"ambiguous"},{"quote":"no such code","note":"invented"},{"quote":"return -1","note":"duplicate"}]"""
        val valid = lesson("decompile", result, hints).evidencePoints()
        check(valid.map { it.note } == listOf("gate", "exit"))
        check(lesson("decompile", result, hints, 3).evidencePoints().none { it.note.isNotEmpty() })
    }

    @Test
    fun legacyReviewUsesLiteralsWithoutExtraModelRequests() {
        val result = "if (*ptr != 0x4f4d4544) {\nreturn -1;\n}\nASCII (program byte order): 0x4f4d4544 = DEMO"
        val hints = """"quote":"0x4f4d4544","finding":"不匹配时返回 -1。""""
        check(lesson("decompile", result, hints).evidencePoints().map { it.quote } ==
            listOf("0x4f4d4544", "return -1;"))
    }

    @Test
    fun addressesComeFromToolRowsAndAlignedByteSpans() {
        val hints = """"points":[{"quote":"00ff1000 MOV","note":"one"},{"quote":"00ff1080 RET","note":"two"}]"""
        val items = lesson("listing", "00ff1000 MOV X0,X1\n00ff1080 RET", hints).evidencePoints()
        check(items.map { it.address } == listOf("00ff1000", "00ff1080"))
        val data = lesson("data", "ram:00001000 · 4 bytes\n44 45 4d 4f",
            """"points":[{"quote":"4d 4f","note":"tail"}]""")
        check(data.evidencePoints().single().address == "ram:00001002")
    }
}
