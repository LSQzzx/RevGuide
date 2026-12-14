package rev

import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test

class ViewChoiceTest {
    private val code = Step(Decision(obj("""{"op":"decompile","address":"ram:1000"}""")), "return header->size;", session="a")
    private val strings = Step(Decision(obj("""{"op":"strings"}""")), "ram:2000  field_label", session="a")
    private val listing = Step(Decision(obj("""{"op":"listing","address":"ram:1000"}""")), "00001000 MOV X0,X1", session="a")
    private val review = Decision(obj("""{"op":"finish","reviewOf":3,"evidence":[1,2,3],
        "points":[{"note":"move","source":2,"quote":"MOV X0"},
        {"note":"label","source":1,"quote":"field_label","priority":2},
        {"note":"field","quote":"header->size","priority":1}]}"""))

    @Test
    fun twoRankedViewsKeepAllVerifiedTargets() {
        val points = Lesson(code,3,review,"").evidencePoints { listOf(strings, listing)[it-1] }
        check(points.size == 3)
        check(points.primaryViews() == listOf(EvidenceView.CODE, EvidenceView.STRINGS))
        check(points[0].address == "00001000" && points[1].address == "ram:2000")
        check(points[2].function == "ram:1000")
        check((points + points).primaryViews().size == 2)
        check(points.take(1).primaryViews() == listOf(EvidenceView.LISTING))
    }

    @Test
    fun invisibleUncitedOrFabricatedSourcesCannotChooseAView() {
        val restricted = review.copy(args = JsonObject(review.args + ("evidence" to JsonArray(listOf(JsonPrimitive(3))))))
        val local = Lesson(code,3,restricted,"").evidencePoints { error("uncited lookup") }
        check(local.single().view == EvidenceView.CODE)
        check(Lesson(code,3,review,"").evidencePoints { null } == local)
        check(Lesson(code,3,review,"").evidencePoints { strings.copy(result="not present") } == local)
    }

    @Test
    fun sourceNumbersSurviveHiddenRowsAndRestart() {
        val log = StepLog()
        val rows = listOf(1 to code.copy(result="Error: hidden"), 2 to strings, 3 to listing, 4 to code)
        val earlier = log.load(rows)
        var written: Step? = null
        val last = Step(review, "finished", session="a")
        log.append(last) { id, stored -> check(id==5); written = stored }
        val stored = checkNotNull(written)
        check(stored.d.args["points"]!!.jsonArray[0].jsonObject.str("source") == "3")
        check(StepLog().load(rows + (5 to stored)) == earlier + last)
    }
}
