package rev

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test

class AgentTest {
    private fun decision(op: String) = Decision(buildJsonObject { put("op", op) })

    @Test
    fun longRun() = runBlocking {
        var calls = 0
        var steps = 0
        Agent().run(
            Model { decision(if (++calls > 1200) "finish" else "listing") },
            { "goal" },
            false,
        ) {
            steps++
            "$steps"
        }
        check(calls == 1201 && steps == 1201)
    }

    @Test
    fun pauseBeforeAction() = runBlocking {
        val a = Agent()
        a.run(
            Model {
                a.paused = true
                decision("program")
            },
            { "" },
            false,
        ) {
            error("Executed while paused")
        }
    }

    @Test
    fun singleStep() = runBlocking {
        var count = 0
        Agent().run(Model { decision("program") }, { "" }, true) {
            count++
            "ok"
        }
        check(count == 1)
    }
}
