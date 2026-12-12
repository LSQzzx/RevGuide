package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*

@Composable
fun Shell.providerSettings() {
    val ctrl = desk.ctrl
    var current by remember { mutableStateOf(ctrl.profile) }
    val values = remember(current.id) { current.fields.toList().toMutableStateMap() }
    var key by remember(current.id) { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    val draft = Profile(current.id, values.toMap())
    val known =
        when {
            ctrl.profile.id == current.id && ctrl.profile.identity == draft.identity ->
                ctrl.profile.caps
            current.identity == draft.identity -> current.caps
            else -> null
        }
    var found by remember(draft.identity, current.id) { mutableStateOf<Capabilities?>(null) }
    val caps = if (draft.smart) found ?: known else null
    val configured = draft.copy(caps = caps)
    val manual = !draft.smart
    val inherited = remember(current.id) { mutableMapOf<String, String>() }
    fun flag(b: Boolean?) =
        t(
            when (b) {
                true -> "yes"
                false -> "no"
                null -> "unknown"
            }
        )
    val context = values["context"]?.toIntOrNull() ?: configured.recommendedContext
    val hints =
        mapOf(
            "context" to configured.recommendedContext.toString(),
            "output" to configured.recommendedOutput(context).toString(),
            "temperature" to t("defaultTemp"),
            "costIn" to (caps?.inputPrice ?: t("unknown")),
            "costOut" to (caps?.outputPrice ?: t("unknown")),
        )
    fun commit(test: Boolean = false, refreshOnly: Boolean = false) {
        val inputKey = key
        desk.work {
            configured.validateEndpoint()
            status = t("working")
            val secret =
                inputKey.ifEmpty { if (configured.smart || test) Keys.access(configured) else "" }
            val result =
                if (configured.smart) Catalog.refresh(configured.copy(caps = null), secret)
                else configured
            val p = result.copy(caps = result.caps ?: caps)
            found = p.caps
            val feedback =
                when {
                    manual -> ""
                    result.caps != null -> t("catalog")
                    p.caps != null -> t("cachedMeta")
                    else -> t("fallback")
                }
            if (refreshOnly) {
                status = feedback
                return@work
            }
            p.validate()
            if (test) {
                OpenModel(p, secret, aiZh, zh).use {
                    it.decide("Connection test. Call finish immediately with a short assessment.")
                }
                status = "✓ " + t("test")
            } else {
                if (inputKey.isNotEmpty()) Keys.access(p, inputKey)
                key = ""
                ctrl.rememberProfile(p)
                current = p
                status = "✓ " + t("save") + "   " + feedback
            }
        }
    }

    Text(t("providerHelp"), color = quiet, fontSize = 13.sp)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        prefs.getProperty("profiles", "default").split(",").forEach { id ->
            val p = Profile.from(prefs, id)
            TextButton(
                {
                    current = p
                    ctrl.selectProfile(p)
                },
                enabled = !desk.busy,
            ) {
                Text((if (current.id == id) "● " else "") + p["provider"])
            }
        }
        TextButton({ current = Profile(uid(), Profile.defaults) }, enabled = !desk.busy) {
            Text("＋ " + t("new"))
        }
    }
    for (k in listOf("provider", "url", "model")) {
        OutlinedTextField(
            values[k].orEmpty(),
            { values[k] = it },
            Modifier.fillMaxWidth(),
            enabled = !desk.busy,
            label = { Text(t(k)) },
            singleLine = true,
        )
    }
    OutlinedTextField(
        key,
        { key = it },
        Modifier.fillMaxWidth(),
        enabled = !desk.busy,
        label = { Text(t("key")) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(t("smart"), Modifier.weight(1f))
        if (draft.smart)
            TextButton(
                { commit(refreshOnly = true) },
                enabled = !desk.busy && draft["model"].isNotEmpty(),
            ) {
                Text(t("lookup"))
            }
        Switch(
            draft.smart,
            { enabled ->
                if (!enabled) {
                    for (k in listOf("context", "output", "costIn", "costOut")) {
                        if (values[k].isNullOrBlank() && hints[k]?.toDoubleOrNull() != null) {
                            values[k] = hints.getValue(k)
                            inherited[k] = hints.getValue(k)
                        }
                    }
                } else {
                    // Re-enable automatic values without clearing manual overrides silently.
                    for (k in listOf("context", "output", "costIn", "costOut")) {
                        if (values[k] == inherited.remove(k)) values[k] = ""
                    }
                }
                values["smart"] = enabled.toString()
            },
            enabled = !desk.busy,
        )
    }
    if (draft.smart) {
        val title = if (caps == null) t("fallback") else t("catalog")
        val autoOutput = values["output"]?.ifBlank { null } ?: hints["output"]
        val summary = buildString {
            append("${t("context")}  $context    ·    ${t("output")}  $autoOutput")
            if (caps != null) {
                append(
                    "\n${t("limits")}   ${caps.window?:t("unknown")}  /  ${caps.maxOutput?:t("unknown")}"
                )
                append(
                    "\n${t("tools")}  ${flag(caps.tools)}    ·    ${t("reasoning")}  ${flag(caps.reasoning)}"
                )
            }
            append(
                "\nUSD / 1M   ${t("inputTokens")}  ${values["costIn"].orEmpty().ifBlank{hints.getValue("costIn")}}    ·    ${t("outputTokens")}  ${values["costOut"].orEmpty().ifBlank{hints.getValue("costOut")}}"
            )
            configured.cachePrice?.let {
                append("    ·    ${t("cachedTokens")}  " + caps?.cachePrice)
            }
        }
        card(title, summary)
    }
    Row(
        hit(Modifier.fillMaxWidth()) { advanced = !advanced }.padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph("settings", 16, quiet)
        Text(t("advanced"), Modifier.weight(1f))
        Glyph(if (advanced) "down" else "expand", 15, quiet)
    }
    if (advanced) {
        Text(t("autoInfo") + " " + t("localEstimate"), color = quiet, fontSize = 12.sp)
        val keys =
            listOf("context", "output", "temperature", "timeout", "retry", "costIn", "costOut")
        keys.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { k ->
                    val hint = hints[k]
                    Column(Modifier.weight(1f)) {
                        OutlinedTextField(
                            values[k].orEmpty(),
                            { values[k] = it },
                            Modifier.fillMaxWidth(),
                            enabled = !desk.busy,
                            label = { Text(t(k)) },
                            singleLine = true,
                        )
                        if (hint != null && (draft.smart || k == "temperature"))
                            Text(
                                (if (values[k].isNullOrBlank()) "● " else "") +
                                    t("auto") +
                                    " · " +
                                    hint,
                                Modifier.padding(4.dp),
                                color = quiet,
                                fontSize = 12.sp,
                            )
                    }
                }
            }
        }
        TextButton(
            {
                keys.forEach { values[it] = Profile.defaults.getValue(it) }
                values["smart"] = "true"
            },
            enabled = !desk.busy,
        ) {
            Text(t("resetAuto"))
        }
    }
    if (status.isNotEmpty()) Text(status, color = quiet, fontSize = 13.sp)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        Button({ commit() }, enabled = !desk.busy) { Text(t("save")) }
        TextButton({ commit(test = true) }, enabled = !desk.busy) { Text(t("test")) }
        TextButton(
            {
                desk.work {
                    Keys.access(current, "")
                    status = "✓ " + t("forget")
                }
            },
            enabled = !desk.busy,
        ) {
            Text(t("forget"))
        }
    }
}
