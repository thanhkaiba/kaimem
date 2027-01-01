package io.github.thanhkaiba.kaimem

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.thanhkaiba.kaimem.core.ai.AiException
import io.github.thanhkaiba.kaimem.core.ai.StuckReason
import io.github.thanhkaiba.kaimem.core.logic.NowPicker
import io.github.thanhkaiba.kaimem.core.logic.ScanMerge
import io.github.thanhkaiba.kaimem.core.logic.Snooze
import io.github.thanhkaiba.kaimem.core.logic.SnoozeChoice
import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Task
import io.github.thanhkaiba.kaimem.core.model.TaskSource
import io.github.thanhkaiba.kaimem.data.FocusSession
import io.github.thanhkaiba.kaimem.data.Images
import io.github.thanhkaiba.kaimem.data.InstallState
import io.github.thanhkaiba.kaimem.data.SettingsState
import io.github.thanhkaiba.kaimem.remind.Notifications
import io.github.thanhkaiba.kaimem.ui.CompletedRow
import io.github.thanhkaiba.kaimem.ui.DayStep
import io.github.thanhkaiba.kaimem.ui.DraftRow
import io.github.thanhkaiba.kaimem.ui.Message
import io.github.thanhkaiba.kaimem.ui.NowUi
import io.github.thanhkaiba.kaimem.ui.ScanState
import io.github.thanhkaiba.kaimem.ui.Sheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.UUID

/** Connects the screens to the data. One view model: the app is small and its screens share state. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as KaiMemApp
    private val repo = app.repo
    private val settings = app.settings

    /** The time, refreshed often enough for a snoozed task to come back within moments of its time. */
    val now: StateFlow<ZonedDateTime> = flow {
        while (true) {
            emit(repo.now())
            delay(15_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repo.now())

    val tasks: StateFlow<List<Task>> = repo.data.map { it.tasks }
        .stateIn(viewModelScope, SharingStarted.Eagerly, repo.data.value.tasks)

    val settingsState: StateFlow<SettingsState> = settings.state

    private val notifications = MutableStateFlow(Notifications.enabled(app))
    val notificationsOn: StateFlow<Boolean> = notifications

    val nowUi: StateFlow<NowUi> = combine(tasks, now, settings.state, notifications) { tasks, now, settings, notificationsOn ->
        nowUi(tasks, now, settings, notificationsOn)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, nowUi(tasks.value, repo.now(), settings.state.value, notifications.value))

    private val sheetState = MutableStateFlow<Sheet>(Sheet.None)
    val sheet: StateFlow<Sheet> = sheetState

    private val scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scan: StateFlow<ScanState> = scanState

    private val messageChannel = Channel<Message>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    /** Where a notification, the widget or a shortcut asked the app to go. */
    private val openRequest = MutableStateFlow<String?>(null)
    val open: StateFlow<String?> = openRequest

    private var scanJob: Job? = null
    private var scanInput: ScanInput? = null

    private class ScanInput(val pageId: String, val file: File, val jpeg: ByteArray)

    private fun nowUi(tasks: List<Task>, now: ZonedDateTime, settings: SettingsState, notificationsOn: Boolean): NowUi {
        val ranked = NowPicker.rank(tasks, now)
        return NowUi(
            now = now,
            pick = ranked.firstOrNull(),
            others = (ranked.size - 1).coerceAtLeast(0),
            nextTimed = NowPicker.nextTimed(tasks, now),
            openCount = tasks.count { it.isOpen },
            aiReady = settings.aiReady,
            notificationsOn = notificationsOn,
            dayStep = dayStep(tasks, now),
        )
    }

    /**
     * The morning and evening screens are also opened by their notifications, but a notification
     * can be off or swiped away, so the home screen offers the one that fits the hour.
     */
    private fun dayStep(tasks: List<Task>, now: ZonedDateTime): DayStep? {
        val today = now.toLocalDate()
        val open = tasks.filter { it.isOpen }
        return when {
            open.isEmpty() -> null
            now.hour in 5..11 && open.none { it.plannedFor == today } -> DayStep.MORNING
            now.hour >= 17 -> DayStep.EVENING
            else -> null
        }
    }

    private fun text(id: Int, vararg args: Any): String = app.getString(id, *args)

    private fun say(text: String, actionLabel: String? = null, action: (suspend () -> Unit)? = null) {
        messageChannel.trySend(Message(text, action, actionLabel))
    }

    // Navigation requests

    fun requestOpen(what: String?) {
        if (what != null) openRequest.value = what
    }

    fun openHandled() {
        openRequest.value = null
    }

    /** Called whenever the app comes to the front. */
    fun onForeground() {
        notifications.value = Notifications.enabled(app)
        app.reminders.markSeen()
    }

    // Sheets

    fun showQuickAdd() {
        sheetState.value = Sheet.QuickAdd
    }

    fun showEdit(task: Task) {
        sheetState.value = Sheet.Edit(task)
    }

    fun dismissSheet() {
        sheetState.value = Sheet.None
    }

    // Tasks

    fun done(task: Task) = viewModelScope.launch {
        repo.markDone(task.id)
        Notifications.cancelTask(app, task.id)
        if (settings.state.value.focus?.taskId == task.id) endFocus()
        say(text(R.string.msg_done, task.title)) { repo.reopen(task.id) }
    }

    fun reopen(task: Task) = viewModelScope.launch { repo.reopen(task.id) }

    fun drop(task: Task) = viewModelScope.launch {
        sheetState.value = Sheet.None
        repo.drop(task.id)
        Notifications.cancelTask(app, task.id)
        say(text(R.string.msg_dropped)) { repo.reopen(task.id) }
    }

    /**
     * "Later". The first times it simply asks until when. Once a task has been put off
     * repeatedly, it asks what is in the way instead: another snooze would not help.
     */
    fun later(task: Task) {
        val current = repo.task(task.id) ?: task
        sheetState.value = if (current.postponeCount + 1 >= Snooze.ASK_WHY_AFTER) {
            Sheet.StuckAsk(current)
        } else {
            Sheet.Snooze(current, countsAsPostpone = true)
        }
    }

    fun snooze(task: Task, choice: SnoozeChoice, countsAsPostpone: Boolean) = viewModelScope.launch {
        sheetState.value = Sheet.None
        val now = repo.now()
        val until = Snooze.until(choice, now, settings.state.value.morning)
        repo.snooze(task.id, until, Snooze.reminds(choice), countsAsPostpone)
        Notifications.cancelTask(app, task.id)
        val whenText = Format.due(until.toLocalDate(), until.toLocalTime(), now.toLocalDate(), app.resources).orEmpty()
        say(text(R.string.msg_snoozed, whenText))
    }

    fun notNow(task: Task) = viewModelScope.launch {
        repo.clearPostpones(task.id)
        sheetState.value = Sheet.Snooze(task, countsAsPostpone = true)
    }

    /** Asks the model for a smaller way in; without a key or a connection, a general one is offered. */
    fun stuckReason(task: Task, reason: StuckReason) = viewModelScope.launch {
        val thinking = Sheet.StuckThinking(task, reason)
        sheetState.value = thinking
        val suggestion = try {
            withContext(Dispatchers.Default) { app.ai() }?.unstick(task, reason)
        } catch (e: AiException) {
            null
        }
        // The person may have closed the sheet while waiting.
        if (sheetState.value != thinking) return@launch
        sheetState.value = if (suggestion != null) {
            Sheet.StuckProposal(task, suggestion.title, suggestion.firstStep, fromAi = true)
        } else {
            val step = when (reason) {
                StuckReason.TOO_BIG -> R.string.fallback_too_big
                StuckReason.UNCLEAR -> R.string.fallback_unclear
                StuckReason.DREAD -> R.string.fallback_dread
            }
            Sheet.StuckProposal(task, task.title, text(step), fromAi = false)
        }
    }

    fun acceptProposal(proposal: Sheet.StuckProposal) = viewModelScope.launch {
        sheetState.value = Sheet.None
        repo.rewrite(proposal.task.id, proposal.title, proposal.firstStep)
    }

    fun keepAsIs(task: Task) = viewModelScope.launch {
        sheetState.value = Sheet.None
        repo.clearPostpones(task.id)
    }

    fun saveEdit(task: Task, title: String, firstStep: String, date: LocalDate?, time: LocalTime?) = viewModelScope.launch {
        sheetState.value = Sheet.None
        repo.edit(task.id, title, firstStep, date, time)
    }

    fun moveToTomorrow(task: Task) = viewModelScope.launch {
        repo.moveToTomorrow(task.id)
        say(text(R.string.msg_tomorrow))
    }

    fun planDay(ids: Set<String>) = viewModelScope.launch {
        repo.planDay(repo.now().toLocalDate(), ids)
    }

    /**
     * Saves a typed or spoken note word for word at once, so writing it down never waits on the
     * network. The model then tidies it (title, date, first step) in the background.
     */
    fun quickAdd(note: String) = viewModelScope.launch {
        sheetState.value = Sheet.None
        val raw = repo.add(DraftTask(note), TaskSource.QUICK)
        say(text(R.string.msg_noted))
        // Outlives the screen: the note should still be tidied if the person leaves right away.
        app.scope.launch {
            try {
                val ai = app.ai() ?: return@launch
                val tasks = repo.applyNoteParse(raw.id, raw.title, ai.parseNote(note, repo.now()))
                // A time read out of the note becomes a reminder, so the person is shown what
                // was understood and can correct it; a note without one gets a proposal.
                val timed = tasks.firstOrNull { it.dueAt != null }
                if (timed != null) sayReminderSet(timed, offerEdit = true) else offerSuggestedTime(tasks)
            } catch (e: AiException) {
                // The note is saved either way, but as written it has no time and will not remind.
                say(
                    if (e.kind in TOLD_AFTER_A_NOTE) {
                        aiMessage(e)
                    } else {
                        text(R.string.msg_note_unread)
                    },
                )
            }
        }
    }

    /**
     * A note that names no time comes back with a proposed reminder time. It is offered once
     * here, right after the note is saved; if the moment passes, it stays on the task and is
     * offered again on the home card and when the task is edited.
     */
    private fun offerSuggestedTime(tasks: List<Task>) {
        val now = repo.now()
        val task = tasks.firstOrNull { Suggestions.pending(it, now) != null } ?: return
        val at = Suggestions.pending(task, now) ?: return
        val whenText = Format.due(at.toLocalDate(), at.toLocalTime(), now.toLocalDate(), app.resources).orEmpty()
        say(text(R.string.msg_suggest, whenText), text(R.string.scan_suggest_accept)) { acceptSuggestionNow(task) }
    }

    fun acceptSuggestion(task: Task) = viewModelScope.launch { acceptSuggestionNow(task) }

    private suspend fun acceptSuggestionNow(task: Task) {
        repo.acceptSuggestion(task.id)
        repo.task(task.id)?.let { sayReminderSet(it, offerEdit = false) }
    }

    private fun sayReminderSet(task: Task, offerEdit: Boolean) {
        val set = task.dueAt ?: return
        val whenText = Format.due(set.toLocalDate(), set.toLocalTime(), repo.now().toLocalDate(), app.resources).orEmpty()
        if (offerEdit) {
            say(text(R.string.msg_reminder_set, whenText), text(R.string.action_change)) { showEdit(repo.task(task.id) ?: task) }
        } else {
            say(text(R.string.msg_reminder_set, whenText))
        }
    }

    fun dismissSuggestion(task: Task) = viewModelScope.launch { repo.dismissSuggestion(task.id) }

    // Five-minute start

    fun startFocus(task: Task) {
        settings.setFocus(FocusSession(task.id, System.currentTimeMillis() + FOCUS_MILLIS))
    }

    fun extendFocus() {
        val current = settings.state.value.focus ?: return
        Notifications.cancelFocus(app)
        settings.setFocus(FocusSession(current.taskId, System.currentTimeMillis() + FOCUS_MILLIS))
    }

    /** Ends the session and asks when to continue. Having started, this does not count as putting off. */
    fun stopFocus(task: Task?) {
        endFocus()
        if (task != null && task.isOpen) sheetState.value = Sheet.Snooze(task, countsAsPostpone = false)
    }

    private fun endFocus() {
        Notifications.cancelFocus(app)
        settings.setFocus(null)
    }

    fun setFocusVisible(visible: Boolean) {
        app.reminders.focusVisible = visible
    }

    // Page scan

    fun startScan(source: Uri) {
        scanJob?.cancel()
        discardScanImage()
        scanState.value = ScanState.Reading(null)
        scanJob = viewModelScope.launch {
            val pageId = UUID.randomUUID().toString()
            val file = Images.pageFile(app, pageId)
            val jpeg = try {
                withContext(Dispatchers.IO) { Images.prepare(app, source, file) }
            } catch (e: IOException) {
                scanState.value = ScanState.Failed(null, text(R.string.scan_error_image), needsKey = false, canRetry = false)
                return@launch
            } catch (e: SecurityException) {
                // The permission to read a picked photo can be gone by the time it is opened.
                scanState.value = ScanState.Failed(null, text(R.string.scan_error_image), needsKey = false, canRetry = false)
                return@launch
            } catch (e: CancellationException) {
                // Cancelled while the photo was being written: it belongs to no reading.
                file.delete()
                throw e
            }
            scanInput = ScanInput(pageId, file, jpeg)
            read()
        }
    }

    fun retryScan() {
        if (scanInput == null) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val input = scanInput ?: return
        scanState.value = ScanState.Reading(input.file)
        val now = repo.now()
        val tracked = ScanMerge.trackedForReading(repo.data.value.tasks, now.toInstant().toEpochMilli())
        try {
            val ai = withContext(Dispatchers.Default) { app.ai() }
                ?: throw AiException(AiException.Kind.NO_KEY, "No API key")
            val proposal = ScanMerge.propose(ai.readPage(input.jpeg, tracked, now), tracked)
            scanState.value = ScanState.Review(
                pageId = input.pageId,
                image = input.file,
                drafts = proposal.newTasks.mapIndexed { i, draft -> DraftRow(i, draft) } +
                    proposal.doneBefore.mapIndexed { i, draft ->
                        DraftRow(proposal.newTasks.size + i, draft, included = false, doneBefore = true)
                    },
                completed = proposal.completed.map { CompletedRow(it) },
                alreadyTracked = proposal.alreadyTracked,
                tickedUntracked = proposal.tickedUntracked,
                note = proposal.note,
            )
        } catch (e: AiException) {
            scanState.value = ScanState.Failed(
                image = input.file,
                message = aiMessage(e),
                needsKey = e.kind in setOf(AiException.Kind.NO_KEY, AiException.Kind.BAD_KEY, AiException.Kind.NOT_INSTALLED),
                canRetry = e.kind in setOf(AiException.Kind.NETWORK, AiException.Kind.BUSY, AiException.Kind.BAD_REPLY, AiException.Kind.SERVICE),
            )
        }
    }

    fun toggleDraft(key: Int) = updateReview { review ->
        review.copy(drafts = review.drafts.map { if (it.key == key) it.copy(included = !it.included) else it })
    }

    fun changeDraft(key: Int, draft: DraftTask) = updateReview { review ->
        review.copy(drafts = review.drafts.map { if (it.key == key) it.copy(draft = draft) else it })
    }

    fun toggleCompleted(taskId: String) = updateReview { review ->
        review.copy(completed = review.completed.map { if (it.task.id == taskId) it.copy(included = !it.included) else it })
    }

    private fun updateReview(transform: (ScanState.Review) -> ScanState.Review) {
        scanState.update { if (it is ScanState.Review) transform(it) else it }
    }

    fun confirmScan() {
        val review = scanState.value as? ScanState.Review ?: return
        scanInput = null
        scanState.value = ScanState.Idle
        viewModelScope.launch {
            // A proposed time the person neither took nor dismissed stays on the task, and is
            // offered again on the home card and when the task is edited.
            val drafts = review.drafts.filter { it.included && it.draft.title.isNotBlank() }.map { it.draft }
            val doneIds = review.completed.filter { it.included }.map { it.task.id }
            repo.addPage(review.pageId, review.image.name)
            repo.addAll(drafts, TaskSource.PAGE, review.pageId)
            repo.markDone(doneIds)
            doneIds.forEach { Notifications.cancelTask(app, it) }
            // The photo was only needed for the reading; the notebook itself is the record.
            withContext(Dispatchers.IO) { review.image.delete() }
            say(
                when {
                    drafts.isNotEmpty() && doneIds.isNotEmpty() -> text(R.string.msg_scan_both, drafts.size, doneIds.size)
                    drafts.isNotEmpty() -> text(R.string.msg_scan_new, drafts.size)
                    else -> text(R.string.msg_scan_done, doneIds.size)
                },
            )
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        discardScanImage()
        scanState.value = ScanState.Idle
    }

    /** A page that was never confirmed is not kept. */
    private fun discardScanImage() {
        scanInput?.file?.delete()
        scanInput = null
    }

    /** What went wrong, in the person's words; what Claude Code itself said is added where it helps. */
    private fun aiMessage(e: AiException): String {
        val message = text(
            when (e.kind) {
                AiException.Kind.NO_KEY -> R.string.ai_no_key
                AiException.Kind.BAD_KEY -> R.string.ai_bad_key
                AiException.Kind.NO_CREDIT -> R.string.ai_no_credit
                AiException.Kind.LIMIT -> R.string.ai_limit
                AiException.Kind.NOT_INSTALLED -> R.string.ai_not_installed
                AiException.Kind.NETWORK -> R.string.ai_network
                AiException.Kind.BUSY -> R.string.ai_busy
                AiException.Kind.REFUSED -> R.string.ai_refused
                AiException.Kind.BAD_REPLY -> R.string.ai_bad_reply
                AiException.Kind.SERVICE -> R.string.ai_service
            },
        )
        val detail = e.detail?.takeIf { e.kind == AiException.Kind.LIMIT || e.kind == AiException.Kind.SERVICE }
        return if (detail == null) message else message + "\n" + text(R.string.ai_detail, detail)
    }

    // Settings

    /** Encrypting with the keystore can take a moment, so it is kept off the main thread. */
    fun saveApiKey(key: String) = viewModelScope.launch(Dispatchers.Default) {
        settings.setApiKey(key)
        say(text(R.string.msg_key_saved))
    }

    fun removeApiKey() = viewModelScope.launch(Dispatchers.Default) { settings.setApiKey(null) }

    /** Where the download of Claude Code stands, for the settings screen. */
    val install: StateFlow<InstallState> get() = app.installer.state

    fun installClaudeCode() = app.installer.start()

    fun setMorning(time: LocalTime) = settings.setMorning(time)

    fun setEvening(time: LocalTime) = settings.setEvening(time)

    companion object {
        /** After a note these are worth saying; for anything else the note is simply kept as written. */
        private val TOLD_AFTER_A_NOTE = setOf(
            AiException.Kind.BAD_KEY,
            AiException.Kind.NO_CREDIT,
            AiException.Kind.LIMIT,
            AiException.Kind.NOT_INSTALLED,
        )

        const val FOCUS_MILLIS = 5 * 60 * 1000L
    }
}
