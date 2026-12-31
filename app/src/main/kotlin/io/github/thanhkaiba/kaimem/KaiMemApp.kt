package io.github.thanhkaiba.kaimem

import android.app.Application
import io.github.thanhkaiba.kaimem.core.ai.Ai
import io.github.thanhkaiba.kaimem.core.ai.ClaudeAi
import io.github.thanhkaiba.kaimem.core.store.TaskRepo
import io.github.thanhkaiba.kaimem.core.store.TaskStore
import io.github.thanhkaiba.kaimem.data.AppSettings
import io.github.thanhkaiba.kaimem.data.Images
import io.github.thanhkaiba.kaimem.remind.Notifications
import io.github.thanhkaiba.kaimem.remind.ReminderScheduler
import io.github.thanhkaiba.kaimem.widget.NowWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.io.File

/** Holds the few long-lived objects the app shares. */
class KaiMemApp : Application() {
    lateinit var settings: AppSettings
        private set
    lateinit var repo: TaskRepo
        private set
    lateinit var reminders: ReminderScheduler
        private set

    /** For work that must finish even when no screen is showing. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var client: ClaudeAi? = null
    private var clientKey: String? = null

    override fun onCreate() {
        super.onCreate()
        settings = AppSettings(this)
        repo = TaskRepo(TaskStore.open(File(filesDir, "kaimem.json")))
        reminders = ReminderScheduler(this, repo, settings)
        Notifications.createChannels(this)
        if (settings.lastReminderCheck == 0L) reminders.markSeen()
        scope.launch {
            // Finds out now, not at the first reading, whether the stored key still decrypts.
            settings.apiKey()
            Images.clearLeftovers(this@KaiMemApp)
        }

        // Any change to tasks or settings can move the next reminder and the widget's task.
        scope.launch {
            combine(repo.data, settings.state) { _, _ -> }.collect {
                reminders.scheduleNext()
                NowWidget.refresh(this@KaiMemApp)
            }
        }
    }

    /**
     * The model client for the stored API key, or null when no key is stored. Building the
     * client takes a moment, so call this off the main thread.
     */
    @Synchronized
    fun ai(): Ai? {
        val key = settings.apiKey()
        if (key == null) {
            client?.close()
            client = null
            clientKey = null
            return null
        }
        if (key != clientKey) {
            client?.close()
            client = ClaudeAi(key)
            clientKey = key
        }
        return client
    }
}
