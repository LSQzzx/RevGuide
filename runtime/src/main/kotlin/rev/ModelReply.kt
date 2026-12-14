package rev

import kotlinx.serialization.json.*

/** No provider text, model content or credentials in diagnostic messages. */
internal enum class ReplyIssue(val hint: String, val zh: String, val retry: Boolean = true) {
    MISSING(
        "No tool call. Return exactly one inspect call, using op=finish for a final answer.",
        "模型没有返回工具调用。请确认模型支持工具调用，或切换模型后继续。",
    ),
    TRUNCATED(
        "Output was truncated. Use one concise inspect call. Increase the response token limit if needed.",
        "模型输出被截断。请在设置的高级参数中增大单次响应长度，或切换模型后继续。",
    ),
    MALFORMED(
        "Invalid response. Return exactly one inspect call with valid JSON arguments.",
        "模型返回的工具调用格式不正确。请检查接口兼容性后继续。",
    ),
    MULTIPLE(
        "Multiple calls received. Return only one inspect action per turn.",
        "模型一次返回了多个操作。为防止重复执行，本轮未执行任何操作。",
    ),
    ADDRESS(
        "The chosen operation requires a hexadecimal address in the address field. Use one from the evidence.",
        "模型未提供操作所需的地址。请指定目标地址后继续。",
    ),
    BLOCKED("The provider declined this request.", "模型服务拒绝了本次请求。", false),
    SERVICE(
        "Provider returned an error. Check the endpoint, model and account.",
        "服务返回了错误。请检查服务地址、模型配置和账户状态。",
        false,
    ),
}

internal class ReplyException(val issue: ReplyIssue) : Exception(issue.name)

private fun reject(issue: ReplyIssue = ReplyIssue.MALFORMED): Nothing = throw ReplyException(issue)

internal fun JsonElement?.plain() = (this as? JsonPrimitive)?.contentOrNull

internal fun parseEnvelope(raw: String): JsonObject =
    try {
        obj(raw)
    } catch (_: IllegalArgumentException) {
        reject()
    }

private fun functionCall(message: JsonObject): JsonObject {
    val calls = message["tool_calls"]
    if (calls == null || calls == JsonNull || calls is JsonArray && calls.isEmpty()) {
        // Some Chat Completions implementations use the legacy structured field.
        return message["function_call"] as? JsonObject ?: reject(ReplyIssue.MISSING)
    }
    if (calls !is JsonArray) reject()
    if (calls.size != 1) reject(ReplyIssue.MULTIPLE)
    val entry = calls.single() as? JsonObject ?: reject()
    if (entry["type"] != null && entry["type"].plain() != "function") reject()
    return entry["function"] as? JsonObject ?: reject()
}

internal fun decodeAction(json: JsonObject): JsonObject {
    if (json["error"] != null && json["error"] != JsonNull) reject(ReplyIssue.SERVICE)
    val choice = (json["choices"] as? JsonArray)?.singleOrNull() as? JsonObject ?: reject()
    when (choice["finish_reason"].plain()) {
        "length",
        "max_tokens" -> reject(ReplyIssue.TRUNCATED)
        "content_filter",
        "refusal" -> reject(ReplyIssue.BLOCKED)
        "error" -> reject(ReplyIssue.SERVICE)
    }
    val message = choice["message"] as? JsonObject ?: reject()
    if (!message["refusal"].plain().isNullOrBlank()) reject(ReplyIssue.BLOCKED)
    val fn = functionCall(message)
    if (fn["name"].plain() != "inspect") reject()
    val args =
        when (val value = fn["arguments"]) {
            is JsonObject -> value
            is JsonPrimitive -> parseEnvelope(value.content)
            else -> reject()
        }
    val op = args["op"].plain() ?: reject()
    if (op !in reads && op !in writes) reject()
    for ((k, value) in args) {
        if (k == "points") continue // Optional visual hints are checked against the prior output.
        if (k == "evidence") {
            if (value !is JsonArray || value.any { it.plain()?.toIntOrNull() == null }) reject()
        } else if (value !is JsonPrimitive) reject()
    }
    if (
        (op in writes ||
            op in listOf("decompile", "listing", "calls", "references", "data", "navigate")) &&
            args.str("address").isBlank()
    )
        reject(ReplyIssue.ADDRESS)
    if (op == "finish" && args.str("assessment").isBlank()) reject()
    if (op == "recall" && args["source"] != null && (args.str("source").toIntOrNull() ?: 0) < 1)
        reject()
    if ("points" !in args) return args
    val points = (args["points"] as? JsonArray).orEmpty().mapNotNull { raw ->
        val point = raw as? JsonObject ?: return@mapNotNull null
        val quote = (point["quote"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val note = (point["note"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (quote.isNullOrBlank() || note.isNullOrBlank()) return@mapNotNull null
        val source = point["source"].plain()?.toIntOrNull()
        if ("source" in point && (source == null || source < 1)) return@mapNotNull null
        buildJsonObject {
            put("quote", quote)
            put("note", note)
            if (source != null) put("source", source)
            point["priority"].plain()?.toIntOrNull()?.takeIf { it in 1..2 }?.let { put("priority", it) }
        }
    }
    return JsonObject(args - "points" + if (points.isEmpty()) emptyMap() else mapOf("points" to JsonArray(points)))
}
