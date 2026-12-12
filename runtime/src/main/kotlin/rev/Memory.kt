package rev

/** Keep full results on disk. Pack the newest results first and retain an older indexed summary. */
class Memory {
    var repeats = 0
    private var previous = ""

    fun observe(step: Step) {
        val key =
            listOf(step.d.op, step.d.at, step.d.query, step.d.offset, step.result.hashCode())
                .joinToString()
        repeats = if (key == previous) repeats + 1 else 0
        previous = key
    }

    fun prompt(
        goal: String,
        info: String,
        location: String,
        steps: List<Step>,
        budget: Int,
    ): String {
        val n = steps.size
        val warn =
            if (repeats >= 2) "Repeated action with no new evidence. Change approach or finish."
            else ""
        val head =
            "Goal: ${goal.take(budget/5)}\n${info.take(budget/6)}\nCursor: $location\nEvidence IDs: ${if(n==0)"none, use []" else "1..$n"}\n$warn\n"
        val space = (budget - head.length).coerceAtLeast(0)
        val recent = ArrayDeque<String>()
        var remaining = space * 3 / 4
        for (i in steps.indices.reversed()) {
            if (remaining < 65) break
            val step = steps[i]
            val result =
                if (step.d.op == "data" && step.result.isBlank())
                    "No data returned by an older version. Retry data with the explicit address."
                else step.result.take(3500)
            val line =
                "#${i+1} ${step.d.op} ${step.d.at} ${step.d.assessment.take(300)}\n${result}\n"
                    .take(remaining)
            recent.addFirst(line)
            remaining -= line.length
        }
        val memory = StringBuilder()
        for (i in n - recent.size - 1 downTo 0) {
            if (memory.length >= space / 4) break
            val d = steps[i].d
            if (d.assessment.isNotBlank() || d.op in writes)
                memory.append(
                    "#${i+1} ${d.at} ${d.op} ${d.args.str("hypothesis")} ${d.assessment.take(140)}\n"
                )
        }
        return (head + memory.take(space / 4) + recent.joinToString("")).take(budget)
    }

    fun recall(steps: List<Step>, query: String, offset: Int) =
        steps
            .withIndex()
            .asSequence()
            .filter { (_, s) ->
                s.result.contains(query, true) || s.d.args.toString().contains(query, true)
            }
            .drop(offset)
            .take(6)
            .joinToString("\n") { (i, s) -> "#${i+1} ${s.d.at} ${s.result.take(1600)}" }
}
