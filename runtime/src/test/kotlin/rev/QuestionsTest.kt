package rev

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class QuestionsTest {
    private val step =
        Step(
            Decision(obj("""{"op":"data","address":"ram:4000","objective":"Inspect header"}""")),
            "44 45 4d 4f",
            "snap",
            "s",
        )

    @Test
    fun restartAndIsolation(@TempDir dir: File) {
        val key = ThreadKey("b", "s", 3)
        val turn = Exchange("Why?", "DEMO")
        Store(dir).use { db ->
            db.append("b", 1, step)
            db.append("b", 2, step.copy(result = "Error: read"))
            db.append("b", 3, step.copy(result = "version"))
            val log = StepLog()
            val playback = log.load(db.historyRows("b"))
            check(playback.size == 2 && log.storedNumber(1) == key.seq)
            db.addExchange(key, turn)
            check(db.history("b").size == 3 && db.sessions("b").isEmpty())
            check(db.thread(key.copy(seq = 1)).isEmpty())
            check(db.thread(key.copy(session = "other")).isEmpty())
            check(db.thread(key.copy(branch = "fork")).isEmpty())
            check(runCatching { db.addExchange(key.copy(seq = 4), turn) }.isFailure)
        }
        Store(dir).use { db -> check(db.thread(key) == listOf(turn)) }
    }

    @Test
    fun readOnlyChatHasNoToolsAndCountsUsage() {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = mutableListOf<JsonObject>()
        srv.createContext("/v1/chat/completions") { req ->
            requests += obj(req.requestBody.bufferedReader().readText())
            val message =
                if (requests.size == 1) """{"content":"DEMO"}"""
                else
                    """{"content":"never execute","tool_calls":[{"function":{"name":"inspect"}}]}"""
            val out =
                """{"choices":[{"finish_reason":"stop","message":$message}],"usage":{"prompt_tokens":25,"completion_tokens":4}}"""
                    .toByteArray()
            req.sendResponseHeaders(200, out.size.toLong())
            req.responseBody.use { it.write(out) }
        }
        srv.start()
        val profile =
            Profile(
                "test",
                Profile.defaults +
                    mapOf(
                        "url" to "http://127.0.0.1:${srv.address.port}/v1",
                        "model" to "test",
                        "context" to "4096",
                        "output" to "1024",
                    ),
            )
        var total = Usage()
        try {
            runBlocking {
                OpenModel(profile, "", false, onUsage = { total += it }).use { model ->
                    val turn =
                        StepQuestion(
                            step,
                            4,
                            "What bytes?",
                            listOf(Exchange("prior", "local answer")),
                        )
                    check(model.answer(turn) == "DEMO")
                    check(runCatching { model.answer(turn) }.isFailure)
                    check(total.input == 50L && total.output == 8L)
                }
            }
            check(requests.size == 2)
            val request = requests.first()
            check("tools" !in request && "tool_choice" !in request)
            val body = request["messages"].toString()
            check(
                listOf("local answer", "ram:4000", "44 45", "What bytes?", "Step #4").all {
                    it in body
                }
            )
            val big =
                StepQuestion(
                        step.copy(result = "abc ".repeat(50000)),
                        4,
                        "Full?",
                        List(500) { Exchange("why", "answer") },
                    )
                    .body(profile, true)
            check(Tokens.count(big.toString()) < 3072 && "truncated" in big.toString())
        } finally {
            srv.stop(0)
        }
    }
}
