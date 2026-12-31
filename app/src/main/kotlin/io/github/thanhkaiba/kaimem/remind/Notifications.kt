package io.github.thanhkaiba.kaimem.remind

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.thanhkaiba.kaimem.MainActivity
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.logic.ReminderKind
import io.github.thanhkaiba.kaimem.core.model.Task

/** Builds and shows the app's few notifications. */
object Notifications {
    private const val CHANNEL_TASKS = "tasks"
    private const val CHANNEL_DAILY = "daily"
    private const val ID_MORNING = 1001
    private const val ID_EVENING = 1002
    private const val ID_FOCUS = 1003

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_TASKS, context.getString(R.string.channel_tasks), NotificationManager.IMPORTANCE_HIGH),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DAILY, context.getString(R.string.channel_daily), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun enabled(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** A task's time has come, or a short snooze has ended. */
    fun showTask(context: Context, task: Task, kind: ReminderKind) {
        val id = idFor(task.id)
        val title = if (kind == ReminderKind.TASK_BACK) context.getString(R.string.notify_back_title) else context.getString(R.string.notify_due_title)
        val builder = base(context, CHANNEL_TASKS, MainActivity.OPEN_NOW, id)
            .setContentTitle(task.title)
            .setSubText(title)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, context.getString(R.string.action_done), action(context, ReminderReceiver.ACTION_DONE, task.id, id))
            .addAction(0, context.getString(R.string.notify_later_hour), action(context, ReminderReceiver.ACTION_LATER, task.id, id))
        task.firstStep?.let {
            val text = context.getString(R.string.notify_first_step, it)
            builder.setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        }
        show(context, id, builder)
    }

    fun showMorning(context: Context, count: Int) = show(
        context,
        ID_MORNING,
        base(context, CHANNEL_DAILY, MainActivity.OPEN_MORNING, ID_MORNING)
            .setContentTitle(context.getString(R.string.notify_morning_title))
            .setContentText(context.getString(R.string.notify_morning_text, count)),
    )

    fun showEvening(context: Context) = show(
        context,
        ID_EVENING,
        base(context, CHANNEL_DAILY, MainActivity.OPEN_EVENING, ID_EVENING)
            .setContentTitle(context.getString(R.string.notify_evening_title))
            .setContentText(context.getString(R.string.notify_evening_text)),
    )

    fun showFocusEnd(context: Context, task: Task?) = show(
        context,
        ID_FOCUS,
        base(context, CHANNEL_TASKS, MainActivity.OPEN_FOCUS, ID_FOCUS)
            .setContentTitle(context.getString(R.string.notify_focus_title))
            .setContentText(task?.title ?: context.getString(R.string.notify_focus_text)),
    )

    fun cancelTask(context: Context, taskId: String) = NotificationManagerCompat.from(context).cancel(idFor(taskId))

    fun cancelFocus(context: Context) = NotificationManagerCompat.from(context).cancel(ID_FOCUS)

    private fun idFor(taskId: String) = 2000 + (taskId.hashCode() and 0x0FFFFFFF)

    private fun base(context: Context, channel: String, open: String, requestCode: Int): NotificationCompat.Builder {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN, open)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_tick)
            .setColor(ContextCompat.getColor(context, R.color.accent))
            .setContentIntent(pending)
            .setAutoCancel(true)
    }

    private fun action(context: Context, action: String, taskId: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(action)
            .putExtra(ReminderReceiver.EXTRA_TASK, taskId)
        // The action is part of the request code so "done" and "later" stay two distinct intents.
        return PendingIntent.getBroadcast(
            context,
            requestCode xor action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun show(context: Context, id: Int, builder: NotificationCompat.Builder) {
        if (!enabled(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            // The permission was withdrawn between the check and the call; there is nothing to show.
        }
    }
}
