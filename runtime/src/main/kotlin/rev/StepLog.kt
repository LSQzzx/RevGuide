package rev

import kotlinx.serialization.json.*

/**
 * Storage IDs remain immutable for older branches. Playback IDs are dense and never include failed
 * or empty attempts. Translate structured references at the boundary.
 */
class StepLog {
    private val storageIds = mutableListOf<Int>()
    private val playbackIds = mutableMapOf<Int, Int>()
    private val seen = mutableMapOf<ReadKey, Int>()
    var lastStored = 0
        private set

    private var lastSnapshot: String? = null

    private data class ReadKey(
        val session: String,
        val op: String,
        val address: String,
        val query: String,
        val offset: Int,
        val length: Int,
        val result: String,
        val hypothesis: String,
        val state: String,
    )

    private fun key(step: Step): ReadKey? {
        val d = step.d
        if (
            d.op !in
                setOf(
                    "program",
                    "functions",
                    "strings",
                    "listing",
                    "calls",
                    "references",
                    "data",
                    "decompile",
                )
        )
            return null
        return ReadKey(
            step.session,
            d.op,
            if (d.op in setOf("program", "functions", "strings")) "" else d.at,
            if (d.op == "functions" || d.op == "strings") d.query else "",
            if (d.op in setOf("functions", "strings", "listing", "references")) d.offset else 0,
            if (d.op == "data") d.args.str("length").toIntOrNull() ?: 16 else 0,
            step.result,
            d.args.str("hypothesis"),
            if (d.args.str("hypothesis").isBlank()) "" else d.args.str("state"),
        )
    }

    fun storedNumber(index: Int) = storageIds[index]

    private fun duplicate(s: Step): Int? =
        if (lastSnapshot == s.snapshot) key(s)?.let { seen[it] } else null

    private fun register(s: Step, seq: Int) {
        if (s.snapshot != lastSnapshot || s.d.op in writes || s.d.op == "manual") seen.clear()
        lastSnapshot = s.snapshot
        storageIds.add(seq)
        playbackIds[seq] = storageIds.size
        key(s)?.let { seen[it] = storageIds.size }
    }

    private fun mapRefs(s: Step, convert: (Int) -> Int?): Step {
        val args = s.d.args.toMutableMap()
        if ("evidence" in args)
            args["evidence"] =
                JsonArray(s.evidenceIds.mapNotNull(convert).distinct().map(::JsonPrimitive))
        (args["points"] as? JsonArray)?.let { points ->
            args["points"] = JsonArray(points.mapNotNull { raw ->
                val point = raw as? JsonObject ?: return@mapNotNull null
                if ("source" !in point) return@mapNotNull point
                val n = point["source"].plain()?.toIntOrNull()?.let(convert) ?: return@mapNotNull null
                JsonObject(point + ("source" to JsonPrimitive(n)))
            })
        }
        for (key in listOf("reviewOf", "source")) {
            val number = args[key].plain()?.toIntOrNull() ?: continue
            val translated = convert(number)
            if (translated != null) args[key] = JsonPrimitive(translated)
            else {
                args.remove(key)
                if (key == "reviewOf") {
                    args.remove("finding")
                    args.remove("quote")
                    args.remove("points")
                }
            }
        }
        return if (args == s.d.args) s else s.copy(decision = s.d.copy(args = JsonObject(args)))
    }

    fun load(rows: List<Pair<Int, Step>>): List<Step> = buildList {
        check(lastStored == 0)
        for ((seq, row) in rows) {
            require(seq > lastStored)
            lastStored = seq
            if (row.noResult) continue
            val prior = duplicate(row)
            if (prior != null) {
                playbackIds[seq] = prior
                continue
            }
            val step =
                mapRefs(row) { playbackIds[it] }
                    .copy(previousHidden = seq != (storageIds.lastOrNull() ?: 0) + 1)
            register(step, seq)
            add(step)
        }
    }

    /**
     * Called on the serialized workspace dispatcher. Commit the index only after SQLite succeeds.
     */
    fun append(step: Step, write: (Int, Step) -> Unit): Attempt? {
        if (step.noResult) return Attempt(step)
        duplicate(step)?.let {
            return Attempt(step, it)
        }
        val next = lastStored + 1
        write(next, mapRefs(step) { storageIds.getOrNull(it - 1) })
        register(step, next)
        lastStored = next
        return null
    }
}

val Step.noResult: Boolean
    get() =
        when {
            d.op in setOf("import", "manual", "finish") -> false
            failure || result.isBlank() -> true
            d.op == "recall" && result.trim() == "No matching evidence" -> true
            d.op == "calls" &&
                result.lineSequence().none {
                    it.isNotBlank() && it != "Callers" && it != "Callees"
                } -> true
            else -> false
        }

/** Ephemeral feedback, never an evidence ID. Keep the next decision from retrying blindly. */
data class Attempt(val step: Step, val duplicateOf: Int? = null) {
    fun feedback(): String {
        val d = step.d
        val reason =
            when {
                duplicateOf != null -> "Identical to #$duplicateOf. Cite that step instead."
                step.failure -> step.result.take(280)
                else -> "No results. A page with zero rows ends this query."
            }
        return "Unrecorded attempt: ${d.op} address=${d.at} offset=${d.offset} query=${d.query.take(90)}. $reason This is not evidence. Change the operation or parameters, or finish. Do not cite this attempt."
    }
}
