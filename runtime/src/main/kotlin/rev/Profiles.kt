package rev

import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import java.net.URI
import java.util.Properties
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** A provider's advertised limits. Never reuse them across endpoints or model IDs. */
data class Capabilities(
    val window: Int? = null,
    val maxInput: Int? = null,
    val maxOutput: Int? = null,
    val tools: Boolean? = null,
    val reasoning: Boolean? = null,
    val inputPrice: String? = null,
    val outputPrice: String? = null,
    val cachePrice: String? = null,
) {
    fun encode() = buildJsonObject {
        window?.let { put("context_window", it) }
        maxInput?.let { put("max_input_tokens", it) }
        maxOutput?.let { put("max_output_tokens", it) }
        tools?.let { put("tool_call", it) }
        reasoning?.let { put("reasoning", it) }
        inputPrice?.let { put("input_per_million", it) }
        outputPrice?.let { put("output_per_million", it) }
        cachePrice?.let { put("cache_per_million", it) }
    }

    companion object {
        fun parse(item: JsonObject): Capabilities {
            fun limit(vararg keys: String) =
                keys.firstNotNullOfOrNull { item[it].plain()?.toIntOrNull()?.takeIf { it > 0 } }
            val params =
                (item["supported_parameters"] as? JsonArray)?.mapNotNull { it.plain() }.orEmpty()
            val top = item["top_provider"] as? JsonObject
            val pricing = item["pricing"] as? JsonObject
            // OpenRouter-compatible pricing fields are USD per token.
            fun price(perMillion: String, key: String): String? {
                val direct = item[perMillion].plain()?.toBigDecimalOrNull()
                val v =
                    direct
                        ?: pricing
                            ?.get(key)
                            .plain()
                            ?.toBigDecimalOrNull()
                            ?.takeIf { it.scale() in -9..36 }
                            ?.movePointRight(6)
                        ?: return null
                return v.takeIf {
                        it.signum() >= 0 && it.scale() in -15..30 && it.precision() <= 32
                    }
                    ?.stripTrailingZeros()
                    ?.toPlainString()
            }
            return Capabilities(
                limit("context_window", "context_length", "max_context_length", "contextWindow"),
                limit("max_input_tokens", "input_token_limit"),
                limit("max_output_tokens", "max_completion_tokens", "output_token_limit")
                    ?: top?.get("max_completion_tokens").plain()?.toIntOrNull()?.takeIf { it > 0 },
                item["tool_call"].plain()?.toBooleanStrictOrNull()
                    ?: item["supports_tools"].plain()?.toBooleanStrictOrNull()
                    ?: true.takeIf { "tools" in params },
                item["reasoning"].plain()?.toBooleanStrictOrNull()
                    ?: true.takeIf { "reasoning" in params },
                price("input_per_million", "prompt"),
                price("output_per_million", "completion"),
                price("cache_per_million", "input_cache_read"),
            )
        }
    }
}

data class Profile(
    val id: String,
    val fields: Map<String, String>,
    val caps: Capabilities? = null,
) {
    operator fun get(k: String) = fields[k]?.trim().orEmpty()

    val endpoint
        get() = get("url").trimEnd('/')

    val smart
        get() = fields["smart"] != "false"

    val identity
        get() = endpoint + "\n" + get("model")

    private val glm54
        get() = get("model").substringAfterLast('/').substringBefore(':').equals("glm-5.4", true)

    private val local
        get() =
            runCatching { URI(endpoint).host in listOf("localhost", "127.0.0.1", "[::1]") }
                .getOrDefault(false)

    val recommendedContext: Int
        get() {
            val ceiling = caps?.window ?: caps?.maxInput
            return when {
                glm54 -> minOf(500000, ceiling ?: 500000)
                ceiling != null -> ceiling
                local -> 32768
                else -> 131072
            }
        }

    val context: Int
        get() = get("context").ifBlank { recommendedContext.toString() }.toInt()

    fun recommendedOutput(window: Int) = minOf(32768, window / 2, caps?.maxOutput ?: Int.MAX_VALUE)

    val output: Int
        get() = get("output").ifBlank { recommendedOutput(context).toString() }.toInt()

    val temperature
        get() = get("temperature").takeIf { it.isNotBlank() }?.toDouble()

    val inputPrice
        get() = get("costIn").ifBlank { caps?.inputPrice.orEmpty() }.toDoubleOrNull()

    val outputPrice
        get() = get("costOut").ifBlank { caps?.outputPrice.orEmpty() }.toDoubleOrNull()

    val cachePrice
        get() = if (get("costIn").isBlank()) caps?.cachePrice?.toDoubleOrNull() else null

    fun estimate(input: Int, output: Int, cached: Int = 0): Double? {
        val hit = cached.coerceIn(0, input)
        val read = cachePrice ?: inputPrice
        if (
            (input > hit && inputPrice == null) ||
                (output > 0 && outputPrice == null) ||
                (hit > 0 && read == null)
        )
            return null
        return ((input - hit) * (inputPrice ?: 0.0) +
            hit * (read ?: 0.0) +
            output * (outputPrice ?: 0.0)) / 1e6
    }

    fun validateEndpoint() {
        val u = URI(endpoint)
        require(
            !u.host.isNullOrBlank() && u.userInfo == null && u.query == null && u.fragment == null
        ) {
            "Invalid Base URL"
        }
        require(u.scheme == "https" || (u.scheme == "http" && local)) { "Use HTTPS or localhost" }
        require(get("model").isNotBlank() && get("provider").isNotBlank()) {
            "Provider and model ID required"
        }
    }

    fun validate(requireTools: Boolean = true) {
        validateEndpoint()
        require(smart || (get("context").isNotBlank() && get("output").isNotBlank())) {
            "Manual mode requires context and output"
        }
        require(context in 2048..(caps?.window ?: Int.MAX_VALUE)) {
            "Invalid context window: $context"
        }
        require(
            output >= 128 &&
                output <= context - 1024 &&
                output <= (caps?.maxOutput ?: Int.MAX_VALUE)
        ) {
            "Invalid output limit: $output"
        }
        require(get("timeout").toLong() in 1..3600 && get("retry").toInt() in 0..10) {
            "Invalid timeout or retries"
        }
        temperature?.let { require(it in 0.0..2.0) { "Invalid temperature" } }
        for (k in listOf("costIn", "costOut")) require(
            get(k).isBlank() || get(k).toDouble().let { it.isFinite() && it >= 0 }
        ) {
            "Invalid price"
        }
        require(!requireTools || caps?.tools != false) { "Model does not support tool calls" }
    }

    fun store(p: Properties) {
        val prefix = "profile.$id."
        defaults.keys.forEach { p[prefix + it] = fields[it] ?: defaults.getValue(it) }
        p[prefix + "smart"] = smart.toString()
        p[prefix + "metadataFor"] = identity
        p[prefix + "metadata"] = caps?.encode()?.toString().orEmpty()
    }

    companion object {
        val defaults =
            linkedMapOf(
                "provider" to "Local",
                "url" to "http://127.0.0.1:11434/v1",
                "model" to "",
                "context" to "",
                "output" to "",
                "temperature" to "",
                "timeout" to "600",
                "retry" to "3",
                "costIn" to "",
                "costOut" to "",
                "smart" to "true",
            )
        private val legacy =
            mapOf(
                "context" to "16384",
                "output" to "1024",
                "temperature" to "0.2",
                "timeout" to "180",
                "retry" to "2",
                "costIn" to "0",
                "costOut" to "0",
            )

        fun from(p: Properties, id: String = p.getProperty("selected", "default")): Profile {
            val prefix = "profile.$id."
            val old = !p.containsKey(prefix + "smart")
            val profile =
                Profile(
                    id,
                    defaults.mapValues { (k, v) ->
                        val saved = p.getProperty(prefix + k)
                        if (saved == null || (old && legacy[k] == saved)) v else saved
                    },
                )
            if (p.getProperty(prefix + "metadataFor") != profile.identity) return profile
            val metadata = p.getProperty(prefix + "metadata").orEmpty()
            return if (metadata.isBlank()) profile
            else profile.copy(caps = runCatching { Capabilities.parse(obj(metadata)) }.getOrNull())
        }
    }
}

object Catalog {
    suspend fun lookup(profile: Profile, key: String): Capabilities? {
        profile.validateEndpoint()
        return withTimeoutOrNull(10000) {
            HttpClient(CIO) {
                    followRedirects = false
                    engine { requestTimeout = 8000 }
                }
                .use { client ->
                    val response =
                        client.get(profile.endpoint + "/models") {
                            if (key.isNotBlank()) bearerAuth(key)
                        }
                    if (!response.status.isSuccess()) return@use null
                    val items = obj(response.bodyAsText())["data"] as? JsonArray ?: return@use null
                    val item =
                        items.filterIsInstance<JsonObject>().firstOrNull {
                            it["id"].plain() == profile["model"]
                        }
                    item?.let(Capabilities::parse)?.takeUnless { it == Capabilities() }
                }
        }
    }

    suspend fun refresh(profile: Profile, key: String): Profile {
        if (!profile.smart) return profile.copy(caps = null)
        val caps =
            try {
                lookup(profile, key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        return profile.copy(caps = caps ?: profile.caps)
    }
}

data class Usage(
    val input: Long = 0,
    val output: Long = 0,
    val cached: Long = 0,
    val usd: Double = 0.0,
    val missing: Int = 0,
) {
    operator fun plus(other: Usage) =
        Usage(
            input + other.input,
            output + other.output,
            cached + other.cached,
            usd + other.usd,
            missing + other.missing,
        )

    companion object {
        fun from(profile: Profile, raw: JsonObject?): Usage {
            val input = raw?.get("prompt_tokens").plain()?.toIntOrNull()?.coerceAtLeast(0)
            val output = raw?.get("completion_tokens").plain()?.toIntOrNull()?.coerceAtLeast(0)
            val details = raw?.get("prompt_tokens_details") as? JsonObject
            val cached =
                (details?.get("cached_tokens").plain()?.toIntOrNull()
                        ?: raw?.get("prompt_cache_hit_tokens").plain()?.toIntOrNull()
                        ?: 0)
                    .coerceIn(0, input ?: 0)
            val price =
                if (input != null && output != null) profile.estimate(input, output, cached)
                else null
            return Usage(
                input?.toLong() ?: 0,
                output?.toLong() ?: 0,
                cached.toLong(),
                price ?: 0.0,
                if (price == null) 1 else 0,
            )
        }
    }
}
