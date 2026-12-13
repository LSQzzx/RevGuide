package rev

/** A proposed finish can be refused without generating a historical step. */
data class OpenCheck(
    val kind: String,
    val detail: String = "",
    val next: String = "",
    val afterStep: Int = 0,
) {
    fun feedback(): String {
        val reason =
            when (kind) {
                "blocked" ->
                    "Reassess the blocker using any new user input. Pause if it still applies."
                "checkEvidence" ->
                    "Cite valid visible evidence IDs, not summaries. Inspect the program if evidence is missing."
                "checkCoverage" ->
                    "Check every part of the goal. If all are established, return completion=complete, a supported answer and evidence."
                else ->
                    "Verify the open question. To finish, cite relevant new evidence after #$afterStep. Inspect it if missing, or identify a concrete blocker."
            }
        return "Completion review: $reason\nUnverified issue: $detail\nPossible lead (check independently): $next"
    }
}

private val Decision.unresolved: OpenCheck?
    get() {
        val remaining = args.str("remaining").trim()
        val pending = args.str("state") == "pending" && args.str("hypothesis").isNotBlank()
        val blocker = args.str("blocker").trim()
        return when {
            args.str("completion") == "blocked" && blocker.isNotEmpty() ->
                OpenCheck("blocked", blocker, next)
            pending || remaining.isNotEmpty() || args.str("completion") == "partial" ->
                OpenCheck(
                    "partial",
                    remaining.ifBlank { args.str("hypothesis").ifBlank { args.str("finding") } },
                    next,
                )
            else -> null
        }
    }

/** Legacy reports keep their evidence and IDs. Only the presentation changes. */
val Step.openCheck: OpenCheck?
    get() = if (d.op == "finish") d.unresolved else null

val Step.displayOp: String
    get() = openCheck?.kind ?: d.op

fun Session.withReview(steps: List<Step>): Session {
    if (state != "finish") return this
    val index = steps.indexOfLast { it.session == id && it.d.op == "finish" }
    val gap = steps.getOrNull(index)?.openCheck ?: return this
    return copy(state = gap.kind, review = gap.copy(afterStep = index + 1))
}

/** Rejected proposals do not consume steps. Only a recorded read or edit resets the retry guard. */
class CompletionGate(initial: OpenCheck? = null) {
    var review = initial
        private set

    private var refusals = 0
    val shouldPause
        get() = review?.kind == "blocked" || refusals >= 2

    fun accept(d: Decision, steps: List<Step>, visible: Set<Int>): Boolean {
        require(d.op == "finish")
        val ids = Step(d, "").evidenceIds
        val gap = d.unresolved
        val open = review?.takeIf { it.kind == "partial" }
        val next =
            when {
                gap?.kind == "blocked" -> gap
                gap != null -> gap.copy(afterStep = steps.size)
                d.args.str("completion") != "complete" ||
                    d.assessment.isBlank() ||
                    d.args.str("blocker").isNotBlank() -> open ?: OpenCheck("checkCoverage")
                ids.isEmpty() ||
                    ids.any { n ->
                        val s = steps.getOrNull(n - 1)
                        n - 1 !in visible ||
                            s == null ||
                            s.d.op == "finish" ||
                            s.result.isBlank() ||
                            s.noResult
                    } -> open ?: OpenCheck("checkEvidence")
                open != null && ids.none { it > open.afterStep } -> open
                else -> null
            }
        review = next
        if (next != null) refusals++
        return next == null
    }

    fun progress() {
        refusals = 0
        if (review?.kind != "partial") review = null
    }
}
