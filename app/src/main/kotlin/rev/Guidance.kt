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
    val codeAddresses: Map<EvidencePoint, String> = emptyMap(),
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
        "functions" -> "Functions Window"
        "strings" -> "Defined Strings"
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

    // A single pending cursor keeps model context current without moving the native UI.
    // Only the EDT writes it. The analysis dispatcher reads it when building prompts.
    @Volatile private var pendingCursor: String? = null
    internal val contextLocation get() = pendingCursor ?: ui.location

    internal fun suspendPresentation() {
        if (follow && ui.page == "browser" && (ui.pair.settling || ui.arrows.locating))
            pendingCursor = contextLocation
    }

    internal fun resumePresentation() {
        if (pendingCursor == null || ui.minimized) return
        pendingCursor = null
        if (!follow || ui.page != "browser" || desk.closing) return
        val current = frame
        if (current == null) ui.pair.arrange(null) else show(current)
    }

    fun setFollowing(value: Boolean) {
        follow = value
        ui.prefs["follow"] = value.toString()
        ui.save()
        if (value) frame?.let { show(it) }
        else Host.edt {
            pendingCursor = null
            ui.pair.arrange(null)
        }
    }

    fun clear() {
        frame = null
        Host.edt {
            pendingCursor = null
            ui.pair.arrange(null)
        }
    }

    fun show(f: GuideFrame) {
        runCatching {
                val points = f.points
                val primary = points.primaryViews()
                val code = points.filter { it.view == EvidenceView.CODE && it.view in primary }
                    .minByOrNull { if (it.priority > 0) it.priority else 3 }
                val target = code?.function?.takeIf { it.isNotBlank() && it != f.lesson.step.d.at } ?: f.target
                Host.edt {
                    if (frame != f || desk.closing) return@edt
                    if (ui.minimized) {
                        if (follow && ui.page == "browser")
                            pendingCursor = target.ifBlank { contextLocation }
                        return@edt
                    }
                    pendingCursor = null
                    if (follow) ui.pair.arrange(f)
                    val multi = ui.pair.comparing
                    if (target.isNotBlank() && !(multi && code == null && primary.all { it.isTable })) {
                        desk.bridge.focus(
                            target,
                            f.lesson.step.d.args.str("span").toIntOrNull() ?: 1,
                            code?.line ?: if (f.view == "Decompiler") f.lesson.excerpt else "",
                            if (multi || f.view == "Functions Window" || f.view == "Defined Strings") "" else f.view,
                        )
                    }
                    if (follow) ui.arrows.follow(f)
                }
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
        val points = lesson.evidencePoints { number ->
            if (number - 1 in ctrl.visibleIndices) ctrl.steps.getOrNull(number - 1) else null
        }
        // Reuse the background decompilation. Never use a step's generic cursor as
        // the address of every citation or start another decompiler from the EDT.
        val anchors = points.mapNotNull { point ->
            if (point.view != EvidenceView.CODE || point.function != s.d.at ||
                point.source != lesson.number || s.d.op != "decompile") return@mapNotNull null
            desk.bridge.lineAddress(point.function, point.line)?.let { point to it }
        }.toMap()
        return GuideFrame(lesson, phase, target, symbol, panelFor(s.d.op), points, anchors)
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
        else if (follow) Host.edt {
            if (ui.minimized && ui.page == "browser") pendingCursor = contextLocation
            else ui.pair.arrange(frame)
        }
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
