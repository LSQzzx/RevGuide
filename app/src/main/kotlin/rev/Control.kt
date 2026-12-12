package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

class Control(val desk: Desk) {
    val ui = desk.ui
    val steps = mutableStateListOf<Step>()
    var goal by mutableStateOf("")
    var input by mutableStateOf("")
    var running by mutableStateOf(false)
    var engine = Agent()
    @Volatile var job: Job? = null

    fun interrupt(stop: Boolean) {
        if (stop) engine.stopped = true else engine.paused = true
        job?.cancel()
    }

    var state by mutableStateOf("ready")
    var profile by mutableStateOf(Profile.from(ui.prefs))
    var session by mutableStateOf("")
    var sessions by mutableStateOf(listOf<Session>())
    val branch
        get() = requireNotNull(desk.current).id

    val store = desk.store
    var memory = Memory()

    fun resume(s: Session) {
        session = s.id
        goal = s.goal
        state = s.state
        input = ""
        memory = Memory()
    }

    fun load() {
        reset()
        steps.addAll(store.history(branch))
        sessions = store.sessions(branch)
        sessions.firstOrNull()?.let(::resume)
        if (
            store
                .query("SELECT detail FROM pending WHERE branch=?", branch) { it.getString(1) }
                .isNotEmpty()
        ) {
            ui.status = ui.t("recovered")
            state = "paused"
        }
    }

    fun persist() {
        if (session.isNotEmpty()) {
            store.session(branch, session, goal, state)
            sessions = store.sessions(branch)
        }
    }

    fun record(s: Step) {
        store.append(branch, steps.size + 1, s)
        steps.add(s)
    }

    fun reset() {
        sessions = emptyList()
        session = ""
        memory = Memory()
        steps.clear()
        goal = ""
        input = ""
        state = "ready"
    }

    fun start(single: Boolean = false) {
        if (
            desk.history.replay ||
                !desk.history.live ||
                desk.busy ||
                running ||
                desk.current == null
        )
            return
        if (profile["model"].isBlank()) {
            ui.goto("settings")
            return
        }
        if (input.isNotBlank()) {
            if (state in listOf("finish", "stopped")) {
                session = ""
                goal = ""
            }
            goal = (goal + "\n" + input).trim()
            input = ""
        }
        if (goal.isBlank()) {
            ui.status = ui.t("direct")
            return
        }
        if (state == "finish" || state == "stopped") session = ""
        engine = Agent()
        desk.work {
            job = currentCoroutineContext()[Job]
            running = true
            try {
                profile.validate()
                Host.edt { ui.goto("browser") }
                OpenModel(profile, Keys.access(profile), ui.aiZh).use { run(it, single) }
            } finally {
                job = null
                running = false
                if (state == "working") state = if (engine.stopped) "stopped" else "paused"
                persist()
            }
        }
    }

    fun context() =
        memory.prompt(
            goal,
            desk.info,
            ui.location,
            steps,
            (profile.context - profile.output - 1024).coerceAtLeast(512),
        )

    suspend fun run(model: Model, single: Boolean = false) {
        if (session.isBlank()) session = uid()
        state = "working"
        persist()
        var revision = desk.bridge.p.modificationNumber
        engine.run(
            model,
            {
                desk.history.manual()
                revision = desk.bridge.p.modificationNumber
                context()
            },
            single,
        ) { raw ->
            val refs = (raw.args["evidence"] as? JsonArray).orEmpty().map { it.jsonPrimitive.int }
            val valid = refs.filter { it in 1..steps.size }
            val d =
                raw.copy(
                    args =
                        JsonObject(raw.args + ("evidence" to JsonArray(valid.map(::JsonPrimitive))))
                )
            if (d.op in writes)
                require(
                    valid.size == refs.size &&
                        valid.any { n ->
                            val step = steps[n - 1]
                            !step.result.startsWith("Error:") &&
                                step.d.op in
                                    listOf(
                                        "decompile",
                                        "calls",
                                        "references",
                                        "data",
                                        "listing",
                                        "navigate",
                                    )
                        }
                ) {
                    "A write requires a verified code reference"
                }
            val result =
                try {
                    if (d.op in writes)
                        store.exec(
                            "INSERT OR REPLACE INTO pending VALUES(?,?)",
                            branch,
                            d.args.toString(),
                        )
                    if (
                        d.at.isNotBlank() &&
                            d.op !in listOf("finish", "recall", "program", "strings", "functions")
                    ) {
                        desk.bridge.focus(d.at)
                    }
                    when (d.op) {
                        in writes -> desk.bridge.write(d, revision).also { desk.saveProgram() }
                        "finish" -> d.assessment
                        "navigate" -> desk.bridge.read("listing", d.at)
                        "recall" -> memory.recall(steps, d.query, d.offset)
                        else -> desk.bridge.read(d.op, d.at, d.query, d.offset)
                    }
                } catch (e: Exception) {
                    "Error: " + e.message
                }
            val cost =
                (d.input * (profile["costIn"].toDoubleOrNull() ?: 0.0) +
                    d.output * (profile["costOut"].toDoubleOrNull() ?: 0.0)) / 1e6
            val h = desk.history
            val hash =
                if (d.op in writes || h.revision != desk.bridge.p.modificationNumber) h.capture()
                else steps.last().snapshot
            val step = Step(d, result, snapshot = hash, session = session, cost = cost)
            record(step)
            memory.observe(step)
            if (memory.repeats >= 4) {
                engine.paused = true
                ui.status = ui.t("repeated")
            }
            if (d.op in writes && result.startsWith("Error:")) {
                engine.paused = true
                ui.status = result
            }
            if (d.op == "finish") {
                state = "finish"
                persist()
            }
            result
        }
    }
}

@Composable
fun Shell.providerSettings() {
    val ctrl = desk.ctrl
    var current by remember { mutableStateOf(ctrl.profile) }
    val values = remember(current) { current.fields.toList().toMutableStateMap() }
    var key by remember(current) { mutableStateOf("") }
    Text(t("providerHelp"), color = muted, fontSize = 13.sp)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        val profiles = prefs.getProperty("profiles", "default").split(",")
        profiles.forEach { id ->
            val p = Profile.from(prefs, id)
            TextButton({
                current = p
                ctrl.profile = p
                prefs["selected"] = id
                save()
            }) {
                Text((if (current.id == id) "● " else "") + p["provider"])
            }
        }
        TextButton({ current = Profile(uid(), Profile.defaults) }) { Text("＋ " + t("new")) }
    }
    Profile.defaults.keys.toList().chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { k ->
                OutlinedTextField(
                    values[k].orEmpty(),
                    { values[k] = it },
                    Modifier.weight(1f),
                    label = { Text(t(k)) },
                    singleLine = true,
                )
            }
        }
    }
    OutlinedTextField(
        key,
        { key = it },
        Modifier.fillMaxWidth(),
        label = { Text(t("key")) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
    )
    Row {
        Button({
            desk.work {
                val p = Profile(current.id, values.toMap())
                p.validate()
                if (key.isNotEmpty()) Keys.access(p, key)
                key = ""
                p.fields.forEach { (k, v) -> prefs["profile.${p.id}.$k"] = v }
                prefs["profiles"] =
                    (prefs.getProperty("profiles", "default").split(",") + p.id)
                        .distinct()
                        .joinToString(",")
                prefs["selected"] = p.id
                ctrl.profile = p
                current = p
                save()
                status = "✓ " + t("save")
            }
        }) {
            Text(t("save"))
        }
        TextButton({
            desk.work {
                val p = Profile(current.id, values.toMap())
                p.validate()
                status = t("working")
                OpenModel(p, key.ifEmpty { Keys.access(p) }, aiZh).use {
                    it.decide("Connection test. Call finish immediately.")
                }
                status = "✓ " + t("test")
            }
        }) {
            Text(t("test"))
        }
        TextButton({
            desk.work {
                Keys.access(current, "")
                status = "✓ " + t("forget")
            }
        }) {
            Text(t("forget"))
        }
    }
}

@Composable
fun Shell.controls() {
    val ctrl = desk.ctrl
    val steps = ctrl.steps.take(desk.history.index + 1)
    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("agent"), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text(
            "● " + t(ctrl.state) + "    " + ctrl.profile["model"],
            color = if (ctrl.running) green else accent,
            fontSize = 13.sp,
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (ctrl.goal.isNotEmpty()) Text(ctrl.goal.takeLast(180), fontSize = 13.sp)
            if (status.isNotEmpty()) Text(status, color = gold, fontSize = 13.sp)
            if (sample.isBlank()) card(t("ready"), t("open"))
            else if (steps.size <= 1) card(t("goal"), t("providerHelp"))
            steps.takeLast(4).forEachIndexed { i, s ->
                val failed = s.result.startsWith("Error:")
                Text(
                    (if (failed) "!  " else "✓  ") + t(s.d.op) + "  " + s.d.at,
                    Modifier.clickable {
                        if (s.d.at.isNotBlank())
                            desk.work {
                                desk.bridge.focus(s.d.at)
                                Host.edt { goto("browser") }
                            }
                    },
                    color =
                        if (failed) Color(0xffef9186)
                        else if (i == minOf(4, steps.size) - 1) gold else green,
                    fontSize = 14.sp,
                )
            }
            steps.lastOrNull()?.let { s ->
                val d = s.d
                if (d.objective.isNotBlank()) card(t("goal"), d.objective)
                if (d.observation.isNotBlank()) card(t("observation"), d.observation)
                if (d.assessment.isNotBlank()) card(t("decision"), d.assessment)
                if (d.next.isNotBlank()) card(t("next"), d.next)
                if (s.refs.isNotEmpty())
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        s.refs.forEach { n -> TextButton({ jump(n - 1) }) { Text("#$n ↗") } }
                    }
                card(t(d.op), s.result.take(1800))
            }
        }
        OutlinedTextField(
            ctrl.input,
            { ctrl.input = it },
            Modifier.fillMaxWidth(),
            placeholder = { Text(t("direct")) },
            maxLines = 4,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (desk.history.replay || !desk.history.live) {
                TextButton({ desk.work { desk.select(desk.current!!) } }) { Text(t("back")) }
            } else if (ctrl.running) {
                TextButton({ ctrl.interrupt(false) }) { Text(t("pause")) }
                TextButton({ ctrl.interrupt(true) }) { Text(t("stop")) }
            } else {
                Button({ ctrl.start() }, enabled = !desk.busy && sample.isNotEmpty()) {
                    Text(t("run"))
                }
                TextButton({ ctrl.start(true) }, enabled = !desk.busy && sample.isNotEmpty()) {
                    Text(t("step"))
                }
            }
            TextButton({ goto("settings") }) { Text(t("settings")) }
        }
    }
}
