package io.github.thanhkaiba.kaimem.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.thanhkaiba.kaimem.core.logic.ReminderKind
import io.github.thanhkaiba.kaimem.core.logic.Reminders
import io.github.thanhkaiba.kaimem.core.model.Task
import io.github.thanhkaiba.kaimem.core.store.TaskRepo
import io.github.thanhkaiba.kaimem.data.AppSettings
import java.time.Instant
import io.github.thanhkaiba.kaimem.core.logic.NowPicker
import io.github.thanhkaiba.kaimem.widget.NowWidget
import java.time.ZonedDateTime

/**
 * Keeps one alarm set for the next reminder.
 *
 * When the alarm fires, [deliverDue] shows what came due since the last look and [scheduleNext]
 * sets the alarm again. Any change to tasks or settings calls [scheduleNext] too, so there is
 * never a list of alarms to keep in step with the data.
 */
class ReminderScheduler(
    private val context: Context,
    private val repo: TaskRepo,
    private val settings: AppSettings,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Set while the focus screen is in front of the person, so its own end is not also sent as a notification. */
    @Volatile
    var focusVisible: Boolean = false

    fun scheduleNext() {
        val now = repo.now()
        val nowMillis = now.toInstant().toEpochMilli()
        // Counted from the last delivery, not from now: a reminder whose time has just passed but
        // whose alarm has not arrived yet must stay scheduled (the alarm then fires at once).
        val from = settings.lastReminderCheck.takeIf { it in 1..nowMillis } ?: nowMillis
        val state = settings.state.value
        val after = Instant.ofEpochMilli(from).atZone(now.zone)
        val next = Reminders.next(repo.data.value.tasks, state.morning, state.evening, after)?.at?.toInstant()?.toEpochMilli()
        val focusEnd = state.focus?.endsAt?.takeIf { it > from }
        val at = listOfNotNull(next, focusEnd).minOrNull()
        scheduleWidgetRefresh(now)
        val pending = alarmIntent(ReminderReceiver.ACTION_ALARM)
        if (at == null) {
            alarms.cancel(pending)
            return
        }
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            // Without the exact-alarm permission the system may deliver this a few minutes late.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    /**
     * Sets a second alarm for the next moment the widget's task can change on its own (a timed
     * task coming up, a snooze ending, midnight). It does not wake the phone: a widget only has
     * to be right when someone is looking at it.
     */
    private fun scheduleWidgetRefresh(now: ZonedDateTime) {
        val pending = alarmIntent(ReminderReceiver.ACTION_REFRESH)
        val at = if (NowWidget.placed(context)) NowPicker.nextChange(repo.data.value.tasks, now) else null
        if (at == null) {
            alarms.cancel(pending)
        } else {
            alarms.setWindow(AlarmManager.RTC, at.toInstant().toEpochMilli(), REFRESH_WINDOW_MILLIS, pending)
        }
    }

    /** Shows every reminder that came due since the last call. */
    fun deliverDue() {
        val now = repo.now()
        val nowMillis = now.toInstant().toEpochMilli()
        val last = settings.lastReminderCheck.takeIf { it in 1..nowMillis } ?: nowMillis
        val after = Instant.ofEpochMilli(last).atZone(now.zone)
        settings.lastReminderCheck = nowMillis

        val state = settings.state.value
        val tasks = repo.data.value.tasks
        val byId = tasks.associateBy(Task::id)
        for (reminder in Reminders.due(tasks, state.morning, state.evening, after, now)) {
            when (reminder.kind) {
                ReminderKind.TASK_DUE, ReminderKind.TASK_BACK ->
                    byId[reminder.taskId]?.let { Notifications.showTask(context, it, reminder.kind) }
                ReminderKind.MORNING_PLAN -> Notifications.showMorning(context)
                ReminderKind.EVENING_PAGE -> Notifications.showEvening(context)
            }
        }
        val focus = state.focus
        if (focus != null && focus.endsAt in (last + 1)..nowMillis && !focusVisible) {
            Notifications.showFocusEnd(context, byId[focus.taskId])
        }
    }

    /** The person is looking at the app, so nothing older than now needs a notification. */
    fun markSeen() {
        settings.lastReminderCheck = repo.now().toInstant().toEpochMilli()
    }

    private fun alarmIntent(action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, ReminderReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        /** How late the widget's quiet refresh may run; a wider window lets the system batch it. */
        const val REFRESH_WINDOW_MILLIS = 60_000L
    }
}
