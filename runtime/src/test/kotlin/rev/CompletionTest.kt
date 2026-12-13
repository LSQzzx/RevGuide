package rev

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class CompletionTest {
    private fun action(fields: String) = Decision(obj("{$fields}"))

    private val read = action(""""op":"listing","address":"1000" """)
    private val partial =
        action(
            """"op":"finish","assessment":"Two outputs","hypothesis":"Equal regions","state":"pending","next":"Verify layout","evidence":[1]"""
        )
    private val done =
        action(
            """"op":"finish","assessment":"Two equal regions","completion":"complete","evidence":[1,2]"""
        )
    private val blocked =
        action(
            """"op":"finish","assessment":"Unknown","completion":"blocked","blocker":"Need config","next":"Provide configuration" """
        )
    private val first = Step(read, "count=2", session = "a")
    private val second = Step(read, "equal sizes", session = "a")

    @Test
    fun legacyReviewStaysInItsSession() {
        val report = Step(partial, partial.assessment, session = "a")
        val session = Session("a", "count and layout", "finish")
        val steps = listOf(first, report, Step(done, done.assessment, session = "b"))
        val s = session.withReview(steps)
        check(s.state == "partial" && s.review?.detail == "Equal regions")
        check(steps.lesson(1)?.next == "Verify layout" && report.displayOp == "partial")
        check(session.copy(id = "b").withReview(steps).state == "finish")
        check(session.copy(state = "stopped").withReview(steps).state == "stopped")
        check(session.withReview(steps + Step(done, done.assessment, session = "a")) == session)
        check(
            session.withReview(listOf(Step(action(""""op":"finish" """), "old", session = "a"))) ==
                session
        )
    }

    @Test
    fun earlyFinishIsNotAnActionOrATerminalEvent() = runBlocking {
        val gate = CompletionGate()
        val steps = mutableListOf(first)
        val replies = listOf(partial, read, done).iterator()
        val contexts = mutableListOf<String>()
        Agent().run(
            Model {
                contexts += it
                replies.next()
            },
            { gate.review?.feedback().orEmpty() },
            false,
            acceptFinish = { gate.accept(it, steps, steps.indices.toSet()) },
        ) { d ->
            if (d.op == "finish") steps += Step(d, d.assessment)
            else {
                steps += second
                gate.progress()
            }
            "ok"
        }
        check(steps.size == 3 && steps.last().d == done)
        check(contexts[1].contains("Verify layout") && contexts[1].contains("Equal regions"))
        check(gate.review == null && !gate.shouldPause)
    }

    @Test
    fun missingCoverageAndBadCitationsCannotFinish() {
        val steps = listOf(first, second, Step(done, done.assessment))
        for (fields in
            listOf(
                """"evidence":[]""",
                """"evidence":[1,4]""",
                """"evidence":[2]""",
                """"evidence":[3]""",
            )) {
            val check = CompletionGate()
            check(
                !check.accept(
                    action(""""op":"finish","assessment":"ok","completion":"complete",$fields"""),
                    steps,
                    setOf(0, 2),
                )
            )
            check(check.review?.kind == "checkEvidence")
        }
        val gate = CompletionGate()
        check(
            !gate.accept(
                action(""""op":"finish","assessment":"x","evidence":[1]"""),
                steps,
                setOf(0),
            )
        )
        check(gate.review?.kind == "checkCoverage")
        check(gate.accept(done, steps, setOf(0, 1)))
        val unfinished =
            action(
                """"op":"finish","assessment":"ok","remaining":"layout","completion":"complete","evidence":[1]"""
            )
        check(!gate.accept(unfinished, steps, setOf(0, 1)))
        check(!gate.accept(done, steps, setOf(0, 1)) && gate.shouldPause)
    }

    @Test
    fun aRewordedOldAnswerStillNeedsFreshEvidence() {
        val gate = CompletionGate()
        check(!gate.accept(partial, listOf(first), setOf(0)))
        gate.progress()
        val steps = listOf(first, second)
        val oldOnly =
            action(""""op":"finish","assessment":"Two","completion":"complete","evidence":[1]""")
        check(!gate.accept(oldOnly, steps, setOf(0, 1)))
        check(gate.review?.afterStep == 1)
        check(gate.accept(done, steps, setOf(0, 1)))
    }

    @Test
    fun blockedAndSingleStepNeverTriggerExtraCalls() = runBlocking {
        for (d in listOf(blocked, partial)) {
            val gate = CompletionGate()
            val a = Agent()
            var calls = 0
            a.run(
                Model {
                    check(++calls == 1)
                    d
                },
                { "" },
                d == partial,
                acceptFinish = {
                    val accepted = gate.accept(it, listOf(first), setOf(0))
                    a.paused = gate.shouldPause
                    accepted
                },
            ) {
                error("should not record")
            }
            check(calls == 1 && gate.shouldPause == (d == blocked))
        }
    }

    @Test
    fun unresolvedChecksSurviveRestartOutsideHistory(@TempDir dir: File) {
        val open = OpenCheck("blocked", "Need config", "Provide configuration")
        Store(dir).use { db ->
            db.session("b", "a", "check", "blocked", open)
            db.session("b", "other", "else", "finish")
            db.append("b", 1, first)
        }
        Store(dir).use { db ->
            val state = db.sessions("b").single { it.id == "a" }
            check(state.review == open && state.state == "blocked")
            check(db.sessions("b").single { it.id == "other" }.review == null)
            check(db.history("b") == listOf(first))
            db.session("b", "a", "check", "finish")
            check(db.sessions("b").all { it.review == null })
        }
    }
}
