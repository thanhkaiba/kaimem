package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.logic.ReminderKind
import io.github.thanhkaiba.kaimem.core.logic.Reminders
import io.github.thanhkaiba.kaimem.core.logic.Snooze
import io.github.thanhkaiba.kaimem.core.logic.SnoozeChoice
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SnoozeAndRemindersTest {
    private val morning = LocalTime.of(7, 30)
    private val evening = LocalTime.of(21, 0)

    @Test
    fun `this evening is offered only while the evening is far enough away`() {
        assertTrue(SnoozeChoice.THIS_EVENING in Snooze.choices(at(10)))
        assertFalse(SnoozeChoice.THIS_EVENING in Snooze.choices(at(18)))
        assertFalse(SnoozeChoice.THIS_EVENING in Snooze.choices(at(22)))
    }

    @Test
    fun `snooze times`() {
        val now = at(10, 15)
        assertEquals(at(11, 15), Snooze.until(SnoozeChoice.ONE_HOUR, now, morning))
        assertEquals(at(19, 0), Snooze.until(SnoozeChoice.THIS_EVENING, now, morning))
        assertEquals(at(7, 30, TODAY.plusDays(1)), Snooze.until(SnoozeChoice.TOMORROW, now, morning))
        assertFalse(Snooze.reminds(SnoozeChoice.TOMORROW))
        assertTrue(Snooze.reminds(SnoozeChoice.ONE_HOUR))
    }

    @Test
    fun `next reminder is the earliest of task and daily reminders`() {
        val tasks = listOf(task("call", dueDate = TODAY, dueTime = LocalTime.of(17, 0)))
        val next = Reminders.next(tasks, morning, evening, at(10))
        assertEquals(ReminderKind.TASK_DUE, next?.kind)
        assertEquals("call", next?.taskId)
        assertEquals(at(17), next?.at)

        val later = Reminders.next(tasks, morning, evening, at(17))
        assertEquals(ReminderKind.EVENING_PAGE, later?.kind)
        assertEquals(at(21), later?.at)

        val overnight = Reminders.next(tasks, morning, evening, at(21))
        assertEquals(ReminderKind.MORNING_PLAN, overnight?.kind)
        assertEquals(at(7, 30, TODAY.plusDays(1)), overnight?.at)
    }

    @Test
    fun `no morning plan when there is nothing open, the evening page stays`() {
        val done = listOf(task("a", status = TaskStatus.DONE, closedAt = at(15).toInstant().toEpochMilli()))
        val next = Reminders.next(done, morning, evening, at(22))
        assertEquals(ReminderKind.EVENING_PAGE, next?.kind)
        assertEquals(at(21, 0, TODAY.plusDays(1)), next?.at)
    }

    @Test
    fun `a task put off past its own time is announced once, when the snooze ends`() {
        val back = at(17, 40).toInstant().toEpochMilli()
        val snoozed = listOf(task("a", dueDate = TODAY, dueTime = LocalTime.of(17, 0), snoozedUntil = back, remindAt = back))
        val due = Reminders.due(snoozed, morning, evening, after = at(16, 40), upTo = at(18))
        assertEquals(listOf(ReminderKind.TASK_BACK), due.map { it.kind })

        // A snooze that ends before the task's time leaves that time alone.
        val early = at(12).toInstant().toEpochMilli()
        val earlier = listOf(task("a", dueDate = TODAY, dueTime = LocalTime.of(17, 0), snoozedUntil = early))
        assertEquals(listOf(ReminderKind.TASK_DUE), Reminders.due(earlier, morning, evening, after = at(16, 40), upTo = at(18)).map { it.kind })
    }

    @Test
    fun `nothing is sent before the first task or after a week of no use`() {
        assertNull(Reminders.next(emptyList(), morning, evening, at(10)))
        val longAgo = listOf(task("a", status = TaskStatus.DONE, closedAt = at(15, day = TODAY.minusDays(9)).toInstant().toEpochMilli()))
        assertNull(Reminders.next(longAgo, morning, evening, at(10)))
    }

    @Test
    fun `due returns what came up since the last look, once`() {
        val tasks = listOf(
            task("call", dueDate = TODAY, dueTime = LocalTime.of(17, 0)),
            task("back", remindAt = at(17, 20).millis()),
            task("closed", dueDate = TODAY, dueTime = LocalTime.of(17, 10), status = TaskStatus.DONE),
        )
        val due = Reminders.due(tasks, morning, evening, after = at(16, 55), upTo = at(17, 30))
        assertEquals(listOf("call", "back"), due.map { it.taskId })
        assertEquals(listOf(ReminderKind.TASK_DUE, ReminderKind.TASK_BACK), due.map { it.kind })
        // Looking again from where the last look ended finds nothing new.
        assertTrue(Reminders.due(tasks, morning, evening, after = at(17, 30), upTo = at(17, 45)).isEmpty())
    }

    @Test
    fun `reminders missed while the phone was off are not all replayed`() {
        val tasks = listOf(task("old", dueDate = TODAY.minusDays(2), dueTime = LocalTime.of(9, 0)), task("open"))
        // Three days off: only the daily reminder that has just passed is shown.
        val due = Reminders.due(tasks, morning, evening, after = at(8, 0, TODAY.minusDays(3)), upTo = at(8, 0))
        assertEquals(listOf(ReminderKind.MORNING_PLAN), due.map { it.kind })
        assertNull(due.single().taskId)
    }
}
