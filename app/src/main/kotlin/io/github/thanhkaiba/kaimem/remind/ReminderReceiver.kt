package io.github.thanhkaiba.kaimem.remind

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.thanhkaiba.kaimem.KaiMemApp
import io.github.thanhkaiba.kaimem.core.logic.Snooze
import io.github.thanhkaiba.kaimem.core.logic.SnoozeChoice
import io.github.thanhkaiba.kaimem.widget.NowWidget
import kotlinx.coroutines.launch

/** Receives the reminder alarm, restarts and clock changes, and the buttons on task notifications. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as KaiMemApp
        val taskId = intent.getStringExtra(EXTRA_TASK)
        when (intent.action) {
            ACTION_DONE -> if (taskId != null) {
                Notifications.cancelTask(context, taskId)
                finishLater(app) { app.repo.markDone(taskId) }
            }
            ACTION_LATER -> if (taskId != null) {
                Notifications.cancelTask(context, taskId)
                finishLater(app) {
                    val now = app.repo.now()
                    val until = Snooze.until(SnoozeChoice.ONE_HOUR, now, app.settings.state.value.morning)
                    app.repo.snooze(taskId, until, remind = true, countsAsPostpone = true)
                }
            }
            // The alarm itself, or anything after which the alarm has to be set again
            // (restart, app update, the clock or time zone changed).
            else -> {
                app.reminders.deliverDue()
                app.reminders.scheduleNext()
                // A task coming due changes which task is "now".
                NowWidget.refresh(context)
            }
        }
    }

    /** Keeps the receiver alive until [block] has saved its change. */
    private fun finishLater(app: KaiMemApp, block: suspend () -> Unit) {
        val pending = goAsync()
        app.scope.launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ALARM = "io.github.thanhkaiba.kaimem.ALARM"

        /** The quiet alarm for the widget; handled like the reminder alarm, which also redraws it. */
        const val ACTION_REFRESH = "io.github.thanhkaiba.kaimem.REFRESH"
        const val ACTION_DONE = "io.github.thanhkaiba.kaimem.DONE"
        const val ACTION_LATER = "io.github.thanhkaiba.kaimem.LATER"
        const val EXTRA_TASK = "task"
    }
}
