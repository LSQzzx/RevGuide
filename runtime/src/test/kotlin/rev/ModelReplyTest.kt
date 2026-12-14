package rev

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ModelReplyTest {
    private val data = """{"op":"data","address":"ram:4000","length":16,"evidence":[3]}"""

    private fun call(args: String) =
        """{"type":"function","function":{"name":"inspect","arguments":$args}}"""

    private fun response(message: String, reason: String = "stop") =
        """{"choices":[{"message":$message,"finish_reason":"$reason"}],"usage":{"prompt_tokens":20,"completion_tokens":10}}"""

    private fun reply(vararg calls: String) =
        response("""{"tool_calls":[${calls.joinToString(",")}]}""", "tool_calls")

    @Test
    fun legacyAndModernArguments() {
        val legacy =
            response(
                """{"function_call":{"name":"inspect","arguments":${JsonPrimitive(data)}}}""",
                "function_call",
            )
        for (s in listOf(legacy, reply(call(data)), reply(call(JsonPrimitive(data).toString())))) {
            check(decodeAction(obj(s)) == obj(data))
        }
    }

    @Test
    fun optionalPointHintsCannotInvalidateAnAction() {
        val arg = """{"op":"program","reviewOf":3,"points":[{"note":"one","quote":"item"},null,{"quote":42},{"note":"missing citation"}]}"""
        val parsed = decodeAction(obj(reply(call(arg))))
        check(parsed.str("op") == "program")
        check(parsed["points"]!!.jsonArray.single().jsonObject.str("quote") == "item")
        check("points" !in decodeAction(obj(reply(call("""{"op":"program","points":{}}""")))))
    }

    @Test
    fun rejectsMissingOrUnsafeCalls() {
        val cases =
            listOf(
                response("""{"content":"plain text"}""") to ReplyIssue.MISSING,
                response("""{"tool_calls":null}""") to ReplyIssue.MISSING,
                reply() to ReplyIssue.MISSING,
                reply(call(data), call(data)) to ReplyIssue.MULTIPLE,
                reply(call("""{"op":"data"}""")) to ReplyIssue.ADDRESS,
                reply(call("""{"op":"nonexistent"}""")) to ReplyIssue.MALFORMED,
                reply(call(JsonPrimitive("{").toString())) to ReplyIssue.MALFORMED,
                response("""{"tool_calls":[${call(data)}]}""", "length") to ReplyIssue.TRUNCATED,
                response("""{"refusal":"no"}""") to ReplyIssue.BLOCKED,
                """{"error":{"message":"private"}}""" to ReplyIssue.SERVICE,
            )
        for ((s, expected) in cases) {
            val error = assertThrows<ReplyException> { decodeAction(obj(s)) }
            check(error.issue == expected)
        }
    }

    private fun withServer(
        replies: List<String>,
        retries: Int,
        block: suspend (OpenModel, AtomicInteger) -> Unit,
    ) {
        val calls = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { e ->
            e.requestBody.use { it.readBytes() }
            val bytes =
                replies[calls.getAndIncrement().coerceAtMost(replies.lastIndex)].toByteArray()
            e.sendResponseHeaders(200, bytes.size.toLong())
            e.responseBody.use { it.write(bytes) }
        }
        server.start()
        val profile =
            Profile(
                "test",
                Profile.defaults +
                    mapOf(
                        "url" to "http://127.0.0.1:${server.address.port}/v1",
                        "model" to "fixture",
                        "retry" to retries.toString(),
                    ),
            )
        try {
            runBlocking { OpenModel(profile, "", true).use { block(it, calls) } }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun repairsOneTurnWithoutReplayingTools() {
        val plain = response("""{"content":"{\"op\":\"rename\"}"}""")
        withServer(listOf(plain, reply(call("""{"op":"data"}""")), reply(call(data))), 2) {
            model,
            calls ->
            var actions = 0
            Agent().run(model, { "local fixture" }, true) { decision ->
                check(decision.op == "data" && decision.at == "ram:4000")
                check(decision.input == 60 && decision.output == 30)
                actions++
                "done"
            }
            check(calls.get() == 3 && actions == 1)
        }
    }

    @Test
    fun persistentMissingCallHasBoundedRetryAndSafeMessage() {
        withServer(listOf(response("""{"content":"do not log this"}""")), 1) { model, calls ->
            val error = runCatching { model.decide("local fixture") }.exceptionOrNull()
            check(error?.message == ReplyIssue.MISSING.zh && calls.get() == 2)
        }
    }

    @Test
    fun oldBlankReadsAreIdentifiedInMemory() {
        val old = Step(Decision(obj(data)), "")
        val prompt = Memory().prompt("review", "", "", listOf(old), 4096)
        check(prompt.contains("Retry data") && old.result.isEmpty())
    }
}
