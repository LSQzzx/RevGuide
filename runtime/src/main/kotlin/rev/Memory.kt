package rev

import com.knuddels.jtokkit.Encodings
import com.knuddels.jtokkit.api.EncodingType
import kotlinx.serialization.json.*

/** Offline BPE estimate. Never treat strings from a sample as tokenizer control tokens. */
object Tokens {
    private val encoding by lazy {
        Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.O200K_BASE)
    }

    fun count(text: String) = encoding.countTokensOrdinary(text)

    fun prefix(text: String, budget: Int): String {
        if (budget <= 0) return ""
        // Avoid tokenizing an entire multi-megabyte result for a small preview.
        val sample =
            if (text.length.toLong() > budget.toLong() * 8)
                text.substring(0, boundary(text, budget * 8))
            else text
        val encoded = encoding.encodeOrdinary(sample, budget)
        if (!encoded.isTruncated) return sample
        val fragment = encoding.decode(encoded.tokens)
        if (sample.startsWith(fragment)) return fragment
        var i = 0
        while (i < minOf(fragment.length, sample.length) && sample[i] == fragment[i]) i++
        return sample.substring(0, boundary(sample, i))
    }

    private fun boundary(s: String, end: Int) =
        if (end > 0 && s[end - 1].isHighSurrogate()) end - 1 else end

    fun available(profile: Profile, overhead: Int): Int {
        val input = minOf(profile.context - profile.output, profile.caps?.maxInput ?: Int.MAX_VALUE)
        val reserved = (input / 12).coerceIn(128, 13000)
        val budget = input - reserved - overhead
        require(budget >= 192) { "Insufficient input budget. Increase context or reduce output." }
        return budget
    }
}

/** Keep the entire original result on disk. Offsets in continuation markers are UTF-16 indices. */
class Memory {
    var repeats = 0
    private var previous = ""
    private val lengths =
        object : LinkedHashMap<String, Int>(512, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>) =
                size > 2048
        }

    private fun count(s: String) =
        if (s.length > 65536) Tokens.count(s) else lengths.getOrPut(s) { Tokens.count(s) }

    fun observe(step: Step) {
        val key =
            listOf(step.d.op, step.d.at, step.d.query, step.d.offset, step.result.hashCode())
                .joinToString()
        repeats = if (key == previous) repeats + 1 else 0
        previous = key
    }

    fun page(text: String, step: Int, offset: Int, limit: Int): String {
        require(
            offset in 0..text.length && (offset == text.length || !text[offset].isLowSurrogate())
        ) {
            "Invalid offset for #$step"
        }
        val rest = text.substring(offset)
        if (rest.length.toLong() <= limit.toLong() * 8 && count(rest) <= limit) return rest
        val partial = Tokens.prefix(rest, limit - 48)
        val last = partial.lastIndexOf('\n')
        val page = if (last > partial.length * 2 / 3) partial.substring(0, last + 1) else partial
        return page + "\n[continued: recall source=$step offset=${offset+page.length}]"
    }

    private fun result(s: Step) =
        if (s.d.op == "data" && s.result.isBlank())
            "No data returned by an older version. Retry data with the explicit address."
        else s.result

    fun prompt(
        goal: String,
        info: String,
        location: String,
        steps: List<Step>,
        budget: Int,
        visible: Set<Int>? = null,
    ): String {
        require(budget >= 128)
        val warn =
            if (repeats >= 2) "Repeated action with no new evidence. Change approach or finish."
            else ""
        val header =
            "Goal: ${Tokens.prefix(goal,budget/5)}\n${Tokens.prefix(info,budget/6)}\nCursor: $location\nEvidence IDs: cite only # numbers shown below. Latest visible result: ${(visible?.maxOrNull()?:steps.lastIndex)+1}.\n$warn\n"
        var free = (budget - count(header) - 8).coerceAtLeast(0)
        val recent = ArrayDeque<String>()
        val older = StringBuilder()
        val picked = mutableSetOf<Int>()
        fun add(i: Int, allowance: Int, old: Boolean, from: Int = 0): Boolean {
            if (i in picked || allowance < 80) return false
            val s = steps[i]
            val question = Tokens.prefix(s.d.objective, allowance / 12)
            val prior = Tokens.prefix(s.d.assessment, allowance / 12)
            val title = "#${i+1} ${s.d.op} ${s.d.at} question=$question prior=$prior\nResult:\n"
            val room = allowance - count(title) - 4
            if (room < 60) return false
            val line =
                title +
                    (if (from > 0) "[match at offset $from] " else "") +
                    page(result(s), i + 1, from, room) +
                    "\n"
            val size = count(line) + 2
            if (size > free) return false
            if (old) older.append(line) else recent.addFirst(line)
            picked.add(i)
            free -= size
            return true
        }
        // Reserve a quarter for older cited or matching evidence before using spare space.
        var left = free * 3 / 4
        var boundary = steps.size
        for (i in steps.indices.reversed()) {
            if (visible != null && i !in visible) continue
            val before = free
            if (!add(i, left, false)) break
            boundary = i
            left -= before - free
        }
        val last = steps.getOrNull(visible?.maxOrNull() ?: steps.lastIndex)?.d
        val refs =
            (last?.args?.get("evidence") as? JsonArray).orEmpty().mapNotNull {
                it.plain()?.toIntOrNull()?.minus(1)
            }
        val terms =
            (listOf(location, last?.at, last?.query, last?.args?.str("hypothesis")) +
                    Regex("""[A-Za-z_][A-Za-z_0-9]{3,}|0x[0-9a-fA-F]+|[\p{IsHan}]{2,}""")
                        .findAll(goal)
                        .take(12)
                        .map { it.value })
                .filterNotNull()
                .filter { it.length >= 2 }
                .distinct()
        for (i in refs) if (i in 0 until boundary && (visible == null || i in visible))
            add(i, free / 2, true)
        for (i in boundary - 1 downTo 0) {
            if (free < 120) break
            val s = steps[i]
            if (i in picked || (visible != null && i !in visible)) continue
            val match =
                terms.firstNotNullOfOrNull { term ->
                    s.result.indexOf(term, ignoreCase = true).takeIf { it >= 0 }
                }
            if (match != null || terms.any { term -> s.d.args.toString().contains(term, true) }) {
                val start = if (match != null && match > free / 4) match else 0
                add(i, free / 2, true, start)
            }
        }
        for (i in boundary - 1 downTo 0) {
            if (free < 24) break
            if (i in picked || (visible != null && i !in visible)) continue
            val d = steps[i].d
            if (d.assessment.isNotBlank() || d.op in writes) {
                val summary =
                    Tokens.prefix(
                        "#${i+1} ${d.at} ${d.op} ${d.args.str("hypothesis")} ${d.assessment}",
                        minOf(180, free - 3),
                    ) + "\n"
                older.append(summary)
                free -= count(summary) + 1
            }
        }
        val combined = header + older + recent.joinToString("")
        if (Tokens.count(combined) <= budget) return combined
        // BPE at concatenation boundaries can differ from the sum. Preserve the newest page.
        val tail = recent.joinToString("")
        return Tokens.prefix(
            header +
                Tokens.prefix(older.toString(), budget - count(header) - count(tail) - 8) +
                tail,
            budget,
        )
    }

    fun recall(
        steps: List<Step>,
        query: String,
        offset: Int,
        source: Int? = null,
        budget: Int = 8192,
        visible: Set<Int>? = null,
    ): String {
        if (source != null) {
            require(source in 1..steps.size && (visible == null || source - 1 in visible)) {
                "Unknown source step"
            }
            val s = steps[source - 1]
            return page(result(s), source, offset, budget)
        }
        val hits =
            steps
                .withIndex()
                .asSequence()
                .filter { visible == null || it.index in visible }
                .filter { (_, s) ->
                    s.result.contains(query, true) || s.d.args.toString().contains(query, true)
                }
                .drop(offset)
                .take(minOf(6, maxOf(1, budget / 128)))
                .toList()
        if (hits.isEmpty()) return "No matching evidence"
        return hits.joinToString("\n") { (i, s) ->
            val per = budget / hits.size
            val body = result(s)
            val match = body.indexOf(query, ignoreCase = true)
            val from = if (match > 0 && count(body.substring(0, match)) > per / 2) match else 0
            "#${i+1} ${s.d.at} " + page(body, i + 1, from, per - 24)
        }
    }
}
