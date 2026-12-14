package rev

import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

data class GuideFrame(
    val lesson: Lesson,
    val phase: String,
    val target: String,
    val symbol: String,
    val view: String,
    val points: List<EvidencePoint> = emptyList(),
)

internal fun panelFor(op: String) =
    when (op) {
        "decompile",
        "rename",
        "variable",
        "signature",
        "structure" -> "Decompiler"
        "program",
        "import",
        "recall",
        "finish",
        "manual" -> ""
        "functions" -> "Symbol Tree"
        else -> "Listing"
    }

/** Use only the result actually returned by the bridge. No additional inference requests. */
class Guidance(val desk: Desk) {
    val ui = desk.ui
    val ctrl
        get() = desk.ctrl

    var frame by mutableStateOf<GuideFrame?>(null)
    var follow by mutableStateOf(ui.prefs.getProperty("follow", "true") == "true")
        private set

    fun setFollowing(value: Boolean) {
        follow = value
        ui.prefs["follow"] = value.toString()
        ui.save()
        if (value) frame?.let { show(it) }
    }

    fun clear() {
        frame = null
    }

    fun show(f: GuideFrame) {
        if (f.target.isBlank()) return
        runCatching {
                val s = f.lesson.step
                desk.bridge.focus(
                    f.target,
                    s.d.args.str("span").toIntOrNull() ?: 1,
                    if (f.view == "Decompiler") f.lesson.excerpt else "",
                    f.view,
                )
            }
            .onFailure { ui.status = it.message.orEmpty() }
    }

    private fun describe(lesson: Lesson, phase: String): GuideFrame {
        val s = lesson.step
        val target =
            when {
                s.failure -> ""
                s.d.op == "decompile" ->
                    desk.bridge.resolveLine(s.d.at, lesson.excerpt) ?: s.offsetAddress
                s.d.op == "finish" -> ""
                else -> s.offsetAddress
            }
        val symbol = s.d.args.str("symbol").ifBlank { desk.bridge.nameAt(target) }
        return GuideFrame(lesson, phase, target, symbol, panelFor(s.d.op), lesson.evidencePoints())
    }

    fun restore(index: Int, move: Boolean = true) {
        val lesson = ctrl.steps.lesson(index)
        frame =
            lesson?.let {
                val stored = it.step
                // Older recordings stored only the address requested by the model.
                val step =
                    if ("spot" !in stored.d.args && !stored.failure)
                        stored.copy(decision = desk.bridge.annotate(stored.d, stored.result))
                    else stored
                describe(it.copy(step = step), "result")
            }
        if (move) frame?.let(::show)
    }

    private suspend fun linger(ms: Long) {
        if (follow && ctrl.running && ui.page == "browser")
            delay((ms / desk.history.speed).toLong())
    }

    suspend fun introduce(d: Decision) {
        val last = ctrl.steps.lastIndex
        val prev = ctrl.steps.lastOrNull()
        if (
            prev != null &&
                !prev.failure &&
                prev.result.isNotBlank() &&
                prev.session == ctrl.session &&
                d.args.str("reviewOf").toIntOrNull() == last + 1
        ) {
            val review = Lesson(prev, last + 1, d, excerptFor(prev, d.args.str("quote")))
            val evaluated = describe(review, "reviewing")
            frame = evaluated
            if (follow && ui.page == "browser") show(evaluated)
            linger(2300)
        }
        val opening = describe(Lesson(Step(d, ""), last + 2, null, ""), "inspecting")
        frame = opening
        if (follow && ui.page == "browser" && opening.target.isNotBlank()) show(opening)
        linger(1200)
    }

    suspend fun completed(index: Int) {
        restore(index, follow && ui.page == "browser")
        linger(950)
    }
}
