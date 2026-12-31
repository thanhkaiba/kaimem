package io.github.thanhkaiba.kaimem.core.logic

import java.time.LocalTime
import java.time.ZonedDateTime

enum class SnoozeChoice { ONE_HOUR, THIS_EVENING, TOMORROW }

object Snooze {
    /** After this many "later" in a row the app asks what is in the way instead of snoozing again. */
    const val ASK_WHY_AFTER = 3

    val EVENING: LocalTime = LocalTime.of(19, 0)

    /** "This evening" is only offered while the evening is still some way off. */
    fun choices(now: ZonedDateTime): List<SnoozeChoice> =
        if (now.toLocalTime().isBefore(EVENING.minusMinutes(90))) {
            listOf(SnoozeChoice.ONE_HOUR, SnoozeChoice.THIS_EVENING, SnoozeChoice.TOMORROW)
        } else {
            listOf(SnoozeChoice.ONE_HOUR, SnoozeChoice.TOMORROW)
        }

    /** When the task comes back. [morning] is the time the day's plan is offered. */
    fun until(choice: SnoozeChoice, now: ZonedDateTime, morning: LocalTime): ZonedDateTime = when (choice) {
        SnoozeChoice.ONE_HOUR -> now.plusHours(1)
        SnoozeChoice.THIS_EVENING -> now.with(EVENING)
        SnoozeChoice.TOMORROW -> now.plusDays(1).with(morning)
    }

    /**
     * A short snooze ends with a notification. A snooze to tomorrow does not: the morning plan
     * brings the task back, and one more notification would only add noise.
     */
    fun reminds(choice: SnoozeChoice): Boolean = choice != SnoozeChoice.TOMORROW
}
