package rev

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

class Control(val desk: Desk) {
    val ui = desk.ui
    val steps = mutableStateListOf<Step>()
    var goal by mutableStateOf("")
    var input by mutableStateOf("")
    val visibleIndices by derivedStateOf {
        sessionIndices(steps, session, sessions.map { it.id }.toSet())
    }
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
    var usage by mutableStateOf(Usage())
    var promptSize by mutableIntStateOf(0)
    var promptLimit by mutableIntStateOf(0)

    fun rememberProfile(p: Profile) {
        p.store(ui.prefs)
        ui.prefs["profiles"] =
            (ui.prefs.getProperty("profiles", "default").split(",") + p.id)
                .distinct()
                .joinToString(",")
        ui.prefs["selected"] = p.id
        if (profile != p) {
            promptSize = 0
            promptLimit = 0
        }
        profile = p
        ui.save()
    }

    fun selectProfile(p: Profile) {
        if (desk.busy) return
        rememberProfile(p)
        discover()
    }

    // Startup only makes a keyless local metadata request. Authenticated discovery
    // is reserved for an explicit save, refresh, provider selection or analysis.
    fun discover(startup: Boolean = false) {
        val selected = profile
        if (!selected.smart || selected["model"].isBlank()) return
        if (
            startup &&
                runCatching { java.net.URI(selected.endpoint).host }.getOrNull() !in
                    listOf("localhost", "127.0.0.1", "[::1]")
        )
            return
        desk.scope.launch {
            val refreshed =
                runCatching {
                        Catalog.refresh(selected, if (startup) "" else Keys.access(selected))
                    }
                    .getOrNull() ?: return@launch
            if (profile == selected && !running && !desk.closing) rememberProfile(refreshed)
        }
    }

    fun chooseSession(s: Session) {
        if (desk.busy || running) return
        desk.work {
            if (!desk.history.live) desk.select(requireNotNull(desk.current))
            resume(s)
            val last =
                visibleIndices.lastOrNull {
                    steps[it].session == s.id && steps[it].d.at.isNotEmpty()
                }
            if (last != null) runCatching { desk.bridge.focus(steps[last].offsetAddress) }
            desk.guide.restore(desk.history.index, false)
            Host.edt {
                ui.showAgent()
                ui.goto("browser")
                ui.save()
            }
        }
    }

    fun resume(s: Session) {
        usage = if (s.id.isBlank()) Usage() else store.usage(branch, s.id)
        promptSize = 0
        promptLimit = 0
        desk.guide.clear()
        session = s.id
        if (s.id.isNotEmpty()) ui.prefs["session.$branch"] = s.id
        goal = s.goal
        state = s.state
        input = ""
        memory = Memory()
    }

    fun load() {
        reset()
        steps.addAll(store.history(branch))
        sessions = store.sessions(branch)
        (sessions.find { it.id == ui.prefs["session.$branch"] } ?: sessions.firstOrNull())?.let(
            ::resume
        )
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
            ui.prefs["session.$branch"] = session
            store.session(branch, session, goal, state)
            sessions = store.sessions(branch)
        }
    }

    fun record(s: Step) {
        store.append(branch, steps.size + 1, s)
        steps.add(s)
    }

    fun reset() {
        usage = Usage()
        promptSize = 0
        promptLimit = 0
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
        if (state == "finish" || state == "stopped") {
            session = ""
            memory = Memory()
            desk.guide.clear()
        }
        engine = Agent()
        desk.work {
            job = currentCoroutineContext()[Job]
            running = true
            try {
                profile.validateEndpoint()
                val key = Keys.access(profile)
                val resolved = Catalog.refresh(profile, key)
                resolved.validate()
                rememberProfile(resolved)
                if (desk.guide.follow)
                    Host.edt {
                        ui.showAgent()
                        ui.goto("browser")
                    }
                OpenModel(
                        resolved,
                        key,
                        ui.aiZh,
                        ui.zh,
                        onUsage = { usage = store.charge(branch, session, it) },
                    ) {
                        ui.status = it
                    }
                    .use { run(it, single) }
            } finally {
                if (job?.isCancelled == true) {
                    ui.status = ""
                    if (desk.guide.frame?.phase == "inspecting")
                        desk.guide.restore(desk.history.index, false)
                }
                job = null
                running = false
                if (state == "working") state = if (engine.stopped) "stopped" else "paused"
                persist()
            }
        }
    }

    fun context(limit: Int) =
        memory.prompt(goal, desk.info, ui.location, steps, limit, visibleIndices.toSet())

    suspend fun run(model: Model, single: Boolean = false) {
        if (session.isBlank()) {
            session = uid()
            usage = Usage()
        }
        promptLimit = model.budget(profile)
        state = "working"
        persist()
        var revision = desk.bridge.p.modificationNumber
        engine.run(
            model,
            {
                desk.history.manual()
                revision = desk.bridge.p.modificationNumber
                context(promptLimit).also { promptSize = Tokens.count(it) }
            },
            single,
        ) { raw ->
            val refs = (raw.args["evidence"] as? JsonArray).orEmpty().map { it.jsonPrimitive.int }
            val valid = refs.filter { it - 1 in visibleIndices }
            val safeArgs = raw.args.toMutableMap()
            for (key in listOf("spot", "symbol", "span")) safeArgs.remove(key)
            safeArgs["evidence"] = JsonArray(valid.map(::JsonPrimitive))
            if (
                raw.args.str("reviewOf").toIntOrNull() != steps.size ||
                    steps.size !in valid ||
                    steps.lastOrNull()?.session != session ||
                    steps.lastOrNull()?.failure != false ||
                    steps.lastOrNull()?.result.isNullOrBlank()
            ) {
                safeArgs.remove("reviewOf")
                safeArgs.remove("quote")
                safeArgs.remove("finding")
            }
            val d = raw.copy(args = JsonObject(safeArgs))
            if (d.op in writes)
                require(
                    valid.size == refs.size &&
                        valid.any { n ->
                            val step = steps[n - 1]
                            step.result.isNotBlank() &&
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
            desk.guide.introduce(d)
            currentCoroutineContext().ensureActive()
            val result =
                try {
                    if (d.op in writes)
                        store.exec(
                            "INSERT OR REPLACE INTO pending VALUES(?,?)",
                            branch,
                            d.args.toString(),
                        )
                    when (d.op) {
                        in writes -> desk.bridge.write(d, revision).also { desk.saveProgram() }
                        "finish" -> d.assessment
                        "navigate" -> desk.bridge.read("listing", d.at)
                        "recall" ->
                            memory.recall(
                                steps,
                                d.query,
                                d.offset,
                                d.args.str("source").toIntOrNull(),
                                maxOf(128, promptLimit / 4),
                                visibleIndices.toSet(),
                            )
                        "data" ->
                            desk.bridge.data(d.at, d.args.str("length").ifBlank { "16" }.toInt())
                        else -> desk.bridge.read(d.op, d.at, d.query, d.offset)
                    }
                } catch (e: Exception) {
                    "Error: " + e.message
                }
            val cost = profile.estimate(d.input, d.output, d.cached)
            val h = desk.history
            val hash =
                if (d.op in writes || h.revision != desk.bridge.p.modificationNumber) h.capture()
                else steps.last().snapshot
            val step =
                Step(
                    desk.bridge.annotate(d, result),
                    result,
                    snapshot = hash,
                    session = session,
                    cost = cost,
                )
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
            desk.guide.completed(steps.lastIndex)
            result
        }
    }
}
