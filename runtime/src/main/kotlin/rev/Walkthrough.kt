package rev

import kotlinx.serialization.json.*

/**
 * Step numbers always refer to the visible playback sequence before session filtering, even in a
 * filtered view.
 */
fun sessionIndices(steps: List<Step>, session: String, sessions: Set<String>): List<Int> =
    steps.indices.filter { i ->
        val owner = steps[i].session
        // Include the imported program, manual checkpoints and inherited fork history.
        owner.isBlank() || owner == session || owner !in sessions
    }

val Step.evidenceIds: List<Int>
    get() = (d.args["evidence"] as? JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.intOrNull }
val Step.failure
    get() = result.startsWith("Error:")
val Step.offsetAddress
    get() = d.args.str("spot").ifBlank { d.at }

/** A result exists only after a tool returns. A later, explicitly linked review may explain it. */
data class Lesson(val step: Step, val number: Int, val review: Decision?, val excerpt: String) {
    val prior
        get() = step.d.observation

    val why
        get() =
            step.d.args.str("why").ifBlank { if (step.d.op == "finish") "" else step.d.assessment }

    val expect
        get() = step.d.args.str("lookFor")

    val conclusion
        get() =
            when {
                step.failure -> ""
                step.d.op == "finish" -> step.d.assessment
                else ->
                    review?.args?.str("finding").orEmpty().ifBlank {
                        if (review?.op == "finish") review.observation
                        else review?.assessment.orEmpty()
                    }
            }

    val next
        get() =
            if (step.d.op == "finish") step.openCheck?.next.orEmpty()
            else review?.objective.orEmpty().ifBlank { step.d.next }
}

// Model text is only used to locate a line actually present in the tool result.
fun excerptFor(step: Step, quote: String = ""): String {
    if (step.failure || step.result.isBlank() || step.d.op == "finish") return ""
    val lines =
        step.result
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it !in listOf("{", "}") }
    val needle = quote.trim().takeIf { it.length in 3..240 && '\n' !in it }
    val verified = needle?.let { q -> lines.firstOrNull { it.contains(q) } }
    val chosen =
        verified
            ?: when (step.d.op) {
                "decompile" ->
                    lines.firstOrNull {
                        it.startsWith("if (") ||
                            it.startsWith("switch(") ||
                            it.startsWith("switch (") ||
                            it.startsWith("while (")
                    } ?: lines.firstOrNull { it.startsWith("return ") }
                "data" -> lines.drop(1).firstOrNull()
                "functions",
                "strings" ->
                    lines.firstOrNull { it.contains(step.d.query.ifBlank { "main" }, true) }
                "calls" -> lines.firstOrNull { it != "Callees" && it != "Callers" }
                else -> null
            }
            ?: lines.firstOrNull().orEmpty()
    return if (verified != null && verified.length > 240) needle.orEmpty() else chosen.take(240)
}

fun List<Step>.lesson(index: Int): Lesson? {
    val s = getOrNull(index) ?: return null
    val next = getOrNull(index + 1)
    val review =
        next
            ?.takeIf {
                s.session.isNotBlank() &&
                    it.session == s.session &&
                    !s.failure &&
                    s.result.isNotBlank() &&
                    (it.d.args.str("reviewOf").toIntOrNull() == index + 1 ||
                        (!it.previousHidden && index + 1 in it.evidenceIds))
            }
            ?.d
    return Lesson(s, index + 1, review, excerptFor(s, review?.args?.str("quote").orEmpty()))
}
