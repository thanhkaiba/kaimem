package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.logic.NowPicker
import io.github.thanhkaiba.kaimem.core.logic.NowReason
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NowPickerTest {
    private val now = at(10)

    @Test
    fun `nothing to do gives no pick`() {
        assertNull(NowPicker.pick(emptyList(), now))
        assertNull(NowPicker.pick(listOf(task("a", status = TaskStatus.DONE)), now))
    }

    @Test
    fun `order is due now, due today, planned, carried over, anytime`() {
        val tasks = listOf(
            task("anytime"),
            task("carried", dueDate = TODAY.minusDays(2)),
            task("planned", plannedFor = TODAY),
            task("today", dueDate = TODAY),
            task("timed", dueDate = TODAY, dueTime = LocalTime.of(9, 30)),
        )
        val ranked = NowPicker.rank(tasks, now)
        assertEquals(listOf("timed", "today", "planned", "carried", "anytime"), ranked.map { it.task.id })
        assertEquals(
            listOf(NowReason.DUE_NOW, NowReason.DUE_TODAY, NowReason.PLANNED_TODAY, NowReason.CARRIED_OVER, NowReason.ANYTIME),
            ranked.map { it.reason },
        )
    }

    @Test
    fun `a task with a set time is not offered before its time`() {
        val call = task("call", dueDate = TODAY, dueTime = LocalTime.of(17, 0))
        assertNull(NowPicker.pick(listOf(call), now))
        assertEquals("call", NowPicker.nextTimed(listOf(call), now)?.id)
        // Half an hour before, it is.
        assertEquals(NowReason.DUE_NOW, NowPicker.pick(listOf(call), at(16, 30))?.reason)
        assertNull(NowPicker.nextTimed(listOf(call), at(16, 30)))
    }

    @Test
    fun `a timed task on a later day waits, a dated one can be started early`() {
        val meeting = task("meeting", dueDate = TODAY.plusDays(5), dueTime = LocalTime.of(9, 0))
        val report = task("report", dueDate = TODAY.plusDays(5))
        val ranked = NowPicker.rank(listOf(meeting, report), now)
        assertEquals(listOf("report"), ranked.map { it.task.id })
        assertEquals(NowReason.ANYTIME, ranked.single().reason)
    }

    @Test
    fun `a timed task missed on an earlier day is carried over`() {
        val missed = task("missed", dueDate = TODAY.minusDays(1), dueTime = LocalTime.of(15, 0))
        assertEquals(NowReason.CARRIED_OVER, NowPicker.pick(listOf(missed), now)?.reason)
    }

    @Test
    fun `a snoozed task is hidden until the snooze ends`() {
        val snoozed = task("a", snoozedUntil = at(11).millis())
        val other = task("b", createdAt = 5)
        assertEquals("b", NowPicker.pick(listOf(snoozed, other), now)?.task?.id)
        assertEquals("a", NowPicker.pick(listOf(snoozed, other), at(11))?.task?.id)
    }

    @Test
    fun `within anytime the nearer deadline comes first, then the older task`() {
        val tasks = listOf(
            task("new", createdAt = 20),
            task("old", createdAt = 10),
            task("far", dueDate = TODAY.plusDays(9), createdAt = 30),
            task("near", dueDate = TODAY.plusDays(2), createdAt = 40),
        )
        assertEquals(listOf("near", "far", "old", "new"), NowPicker.rank(tasks, now).map { it.task.id })
    }

    @Test
    fun `the pick can next change when a timed task comes up, a snooze ends, or the day turns`() {
        val now = at(10)
        assertNull(NowPicker.nextChange(emptyList(), now))
        assertNull(NowPicker.nextChange(listOf(task("done", status = TaskStatus.DONE)), now))

        val anytime = task("a")
        assertEquals(at(0, 0, TODAY.plusDays(1)), NowPicker.nextChange(listOf(anytime), now))

        val call = task("call", dueDate = TODAY, dueTime = LocalTime.of(17, 0))
        assertEquals(at(16, 30), NowPicker.nextChange(listOf(anytime, call), now))

        val snoozed = task("s", snoozedUntil = at(11).toInstant().toEpochMilli())
        assertEquals(at(11), NowPicker.nextChange(listOf(anytime, call, snoozed), now))
        // Moments already behind are not returned.
        assertEquals(at(0, 0, TODAY.plusDays(1)), NowPicker.nextChange(listOf(anytime, call, snoozed), at(16, 30)))
    }
}
