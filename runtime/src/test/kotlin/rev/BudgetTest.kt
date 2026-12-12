package rev

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.Properties
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BudgetTest {
    val id = "test/glm-5.4"
    val base =
        Profile(
            "default",
            Profile.defaults + mapOf("url" to "https://example.invalid/v1", "model" to id),
        )
    val metadata =
        obj(
            """{"id":"$id","context_length":1048576,"max_input_tokens":1048576,"max_output_tokens":131072,"tool_call":true,"reasoning":true,"pricing":{"prompt":"0.00000119516","completion":"0.00000418306","input_cache_read":"0.00000029879"}}"""
        )
    val caps = Capabilities.parse(metadata)

    @Test
    fun modelDefaultsAndBounds() {
        val glm = base.copy(caps = caps)
        glm.validate()
        check(glm.context == 500000 && glm.output == 32768 && glm.temperature == null)
        check(glm.inputPrice == 1.19516 && glm.outputPrice == 4.18306 && glm.cachePrice == 0.29879)
        val other = base.copy(fields = base.fields + ("model" to "other"))
        check(other.context == 131072 && other.output == 32768)
        check(other.copy(caps = Capabilities(window = 4096)).output == 2048)
        check(glm.copy(caps = caps.copy(window = 8192, maxOutput = 1024)).output == 1024)
        check(glm.copy(caps = caps.copy(window = 8192, maxOutput = 1024)).context == 8192)
        check(glm["timeout"] == "600" && glm["retry"] == "3")
        check((0..3).map(::retryDelay) == listOf(1000L, 2000L, 4000L, 8000L))
        check(runCatching { glm.copy(caps = caps.copy(tools = false)).validate() }.isFailure)
        check(
            runCatching { glm.copy(fields = glm.fields + ("output" to "150000")).validate() }
                .isFailure
        )
    }

    @Test
    fun migrationAndMetadataIsolation() {
        val p = Properties()
        for ((k, v) in
            mapOf(
                "context" to "16384",
                "output" to "1024",
                "temperature" to "0.2",
                "timeout" to "180",
                "retry" to "2",
                "costIn" to "0",
                "costOut" to "0",
                "model" to id,
            )) p["profile.default.$k"] = v
        val fresh = Profile.from(p)
        check(
            fresh.context == 500000 &&
                fresh.output == 32768 &&
                fresh.temperature == null &&
                fresh.inputPrice == null
        )
        p["profile.default.timeout"] = "199"
        check(Profile.from(p)["timeout"] == "199")
        val manual =
            fresh.copy(
                fields =
                    fresh.fields +
                        mapOf("temperature" to "0.2", "output" to "1024", "costIn" to "0"),
                caps = caps,
            )
        manual.store(p)
        check(Profile.from(p) == manual && Profile.from(p).inputPrice == 0.0)
        p["profile.default.url"] = "http://127.0.0.1:9999/v1"
        check(Profile.from(p).caps == null)
    }

    @Test
    fun manualModeAndUnknownPrice() {
        val p =
            base.copy(
                fields =
                    base.fields + mapOf("smart" to "false", "context" to "8192", "output" to "2048")
            )
        p.validate()
        check(p.context == 8192 && p.output == 2048 && p.estimate(100, 10) == null)
        val free = p.copy(fields = p.fields + mapOf("costIn" to "0", "costOut" to "0"))
        check(free.estimate(100, 10) == 0.0)
        check(Usage.from(free, null).missing == 1)
        check(Usage.from(p, obj("""{"prompt_tokens":25,"completion_tokens":3}""")).missing == 1)
        check((Usage(input = 2100000000) + Usage(input = 2100000000)).input == 4200000000L)
    }

    @Test
    fun pagedCodeAndUnicode() {
        val m = Memory()
        val original = (1..900).joinToString("\n") { "int 变量$it = call_$it(); // 👩‍💻 process" }
        val step = Step(Decision(obj("""{"op":"decompile","address":"ram:4000"}""")), original)
        val steps = listOf(step)
        val long = m.prompt("Explain", "demo", "", steps, 60000)
        check(original in long)
        val short = m.prompt("Explain", "demo", "", steps, 900)
        check(Tokens.count(short) <= 900 && "recall source=1" in short)
        var offset = 0
        val received = StringBuilder()
        while (true) {
            val page = m.recall(steps, "", offset, 1, 610)
            check(Tokens.count(page) <= 610)
            val match = Regex("""\n\[continued: recall source=1 offset=(\d+)\]$""").find(page)
            if (match == null) {
                received.append(page)
                break
            }
            received.append(page.take(match.range.first))
            val next = match.groupValues[1].toInt()
            check(next > offset && next == received.length)
            offset = next
        }
        check(received.toString() == original)
        check(m.recall(steps, "call_890", 0, budget = 300).contains("call_890"))
        check(
            Tokens.count("long_function_name".repeat(100)) < "long_function_name".repeat(100).length
        )
        check(
            "call_890" in
                m.prompt(
                    "call_890",
                    "demo",
                    "",
                    steps +
                        List(70) {
                            Step(Decision(obj("""{"op":"program"}""")), "repeat noise ".repeat(30))
                        },
                    5000,
                )
        )
    }

    @Test
    fun requestAndUsage(@TempDir home: File) = runBlocking {
        val sent = AtomicReference<JsonObject>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/models") { e ->
            val bytes = """{"data":[{"id":"other"},$metadata]}""".toByteArray()
            e.sendResponseHeaders(200, bytes.size.toLong())
            e.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v1/chat/completions") { e ->
            sent.set(obj(e.requestBody.bufferedReader().use { it.readText() }))
            val bytes =
                """{"choices":[{"message":{"tool_calls":[{"function":{"name":"inspect","arguments":{"op":"program"}}}]}}],"usage":{"prompt_tokens":1000,"completion_tokens":100,"prompt_tokens_details":{"cached_tokens":200}}}"""
                    .toByteArray()
            e.sendResponseHeaders(200, bytes.size.toLong())
            e.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val endpoint =
                base.copy(
                    fields = base.fields + ("url" to "http://127.0.0.1:${server.address.port}/v1")
                )
            val p = Catalog.refresh(endpoint, "")
            val other = endpoint.copy(fields = endpoint.fields + ("model" to "unknown"))
            check(Catalog.refresh(other, "").caps == null)
            check(Catalog.refresh(other.copy(caps = caps), "").caps == caps)
            check(p.caps == caps)
            Store(home).use { db ->
                OpenModel(p, "", true, onUsage = { db.charge("b", "s", it) }).use { model ->
                    check(model.budget(p) < p.context - p.output && model.budget(p) > 400000)
                    check(model.decide("fixture").cached == 200)
                }
                check("temperature" !in sent.get() && sent.get().str("max_tokens") == "32768")
                OpenModel(
                        p.copy(fields = p.fields + mapOf("temperature" to "0", "output" to "6144")),
                        "",
                        true,
                    )
                    .use { it.decide("fixture") }
                check(
                    sent.get().str("temperature") == "0.0" && sent.get().str("max_tokens") == "6144"
                )
            }
            Store(home).use { db ->
                val usage = db.usage("b", "s")
                check(usage.input == 1000L && usage.cached == 200L && usage.missing == 0)
                check(
                    kotlin.math.abs(
                        usage.usd - (800 * 1.19516 + 200 * 0.29879 + 100 * 4.18306) / 1e6
                    ) < 1e-10
                )
                check(db.usage("b", "other") == Usage())
            }
        } finally {
            server.stop(0)
        }
    }
}
