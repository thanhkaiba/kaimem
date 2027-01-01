package io.github.thanhkaiba.kaimem

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import io.github.thanhkaiba.kaimem.core.logic.NowPicker
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.TaskSource
import io.github.thanhkaiba.kaimem.widget.NowWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZonedDateTime
import kotlin.concurrent.thread

/** The alarms the app leaves with the system: one for the next reminder, a quiet one for the widget. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderSchedulerTest {
    private val app = RuntimeEnvironment.getApplication() as KaiMemApp
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

    private fun add(title: String, at: ZonedDateTime) {
        thread {
            runBlocking { app.repo.add(DraftTask(title, dueDate = at.toLocalDate(), dueTime = at.toLocalTime().withNano(0)), TaskSource.QUICK) }
        }.join()
    }

    private fun alarmTimes(type: Int) = alarms.scheduledAlarms.filter { it.type == type }.map { it.triggerAtMs }

    @Before
    fun dailyRemindersFarAway() {
        // Both daily reminders next come round most of a day from now, whatever the hour.
        val now = app.repo.now().toLocalTime()
        app.settings.setMorning(now.minusHours(2))
        app.settings.setEvening(now.minusHours(1))
    }

    @Test
    fun `the alarm is set for the next task time`() {
        val due = app.repo.now().plusHours(2).withNano(0)
        add("Gọi anh Nam", due)
        app.reminders.scheduleNext()
        assertEquals(listOf(due.toInstant().toEpochMilli()), alarmTimes(AlarmManager.RTC_WAKEUP))
        // No widget on the home screen, so nothing is set for one.
        assertTrue(alarmTimes(AlarmManager.RTC).isEmpty())
    }

    @Test
    fun `a time that passed since the last delivery stays scheduled until it is delivered`() {
        val due = app.repo.now().minusMinutes(1).withNano(0)
        app.settings.lastReminderCheck = app.repo.now().minusMinutes(5).toInstant().toEpochMilli()
        add("Gọi anh Nam", due)
        app.reminders.scheduleNext()
        assertEquals(listOf(due.toInstant().toEpochMilli()), alarmTimes(AlarmManager.RTC_WAKEUP))

        // Delivered, it is not scheduled again.
        app.reminders.deliverDue()
        app.reminders.scheduleNext()
        assertTrue(alarmTimes(AlarmManager.RTC_WAKEUP).none { it == due.toInstant().toEpochMilli() })
    }

    @Test
    fun `with a widget placed, a quiet alarm is set for the moment its task can change`() {
        add("Gọi anh Nam", app.repo.now().plusHours(2))
        shadowOf(AppWidgetManager.getInstance(app)).createWidget(NowWidget::class.java, R.layout.widget_now)
        app.reminders.scheduleNext()
        val expected = NowPicker.nextChange(app.repo.data.value.tasks, app.repo.now())!!.toInstant().toEpochMilli()
        assertEquals(listOf(expected), alarmTimes(AlarmManager.RTC))
    }
}
