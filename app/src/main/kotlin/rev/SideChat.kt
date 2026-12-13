package rev

import androidx.compose.runtime.*
import kotlinx.coroutines.*

class QuestionThread(val key: ThreadKey, val index: Int, val step: Step) {
    var draft by mutableStateOf("")
    var history by mutableStateOf(listOf<Exchange>())
    var loaded by mutableStateOf(false)
    var sending by mutableStateOf("")
    var error by mutableStateOf("")
    var job: Job? = null
}

/** The pin is independent of the changing live cursor, including during playback. */
class SideChat(private val desk: Desk) {
    private val ctrl
        get() = desk.ctrl

    private val threads = java.util.concurrent.ConcurrentHashMap<ThreadKey, QuestionThread>()
    var pinned by mutableStateOf<QuestionThread?>(null)
        private set

    fun back() {
        pinned = null
    }

    fun reset() {
        pinned = null
        threads.values.forEach { it.job?.cancel() }
        threads.clear()
    }

    fun open(index: Int) {
        if (desk.closing || desk.current == null || index !in ctrl.visibleIndices) return
        val step = ctrl.steps.getOrNull(index) ?: return
        val key = ThreadKey(ctrl.branch, ctrl.session, ctrl.storedNumber(index))
        desk.ui.showAgent()
        val thread = threads.getOrPut(key) { QuestionThread(key, index, step) }
        pinned = thread
        if (!thread.loaded)
            desk.scope.launch {
                try {
                    thread.history = desk.store.thread(key)
                    thread.loaded = true
                } catch (e: Exception) {
                    thread.error = desk.ui.t("threadFailed")
                }
            }
    }

    fun send() {
        val thread = pinned ?: return
        val question = thread.draft.trim()
        if (!thread.loaded || question.isEmpty() || thread.sending.isNotEmpty() || desk.closing)
            return
        val ui = desk.ui
        val profile = ctrl.profile
        if (profile["model"].isBlank()) {
            ui.goto("settings")
            return
        }
        val key = thread.key
        val lang = ui.aiZh
        val architecture = desk.info.lineSequence().drop(2).firstOrNull().orEmpty()
        thread.sending = question
        thread.draft = ""
        thread.error = ""
        thread.job =
            desk.scope.launch {
                try {
                    profile.validateEndpoint()
                    val secret = withContext(Dispatchers.IO) { Keys.access(profile) }
                    val model =
                        OpenModel(
                            profile,
                            secret,
                            lang,
                            ui.zh,
                            onUsage = { u ->
                                val total = desk.store.charge(key.branch, key.session, u)
                                if (desk.current?.id == key.branch && ctrl.session == key.session)
                                    ctrl.usage = total
                            },
                        )
                    val answer =
                        model.use {
                            it.answer(
                                StepQuestion(
                                    thread.step,
                                    thread.index + 1,
                                    question,
                                    thread.history,
                                    architecture,
                                )
                            )
                        }
                    currentCoroutineContext().ensureActive()
                    val turn = Exchange(question, answer)
                    desk.store.addExchange(key, turn)
                    thread.history = thread.history + turn
                } catch (e: CancellationException) {
                    thread.draft = question
                    throw e
                } catch (e: Exception) {
                    thread.draft = question
                    thread.error =
                        ui.t("questionFailed") +
                            " · " +
                            (e.message?.take(150) ?: e.javaClass.simpleName)
                } finally {
                    thread.sending = ""
                    thread.job = null
                }
            }
    }
}
