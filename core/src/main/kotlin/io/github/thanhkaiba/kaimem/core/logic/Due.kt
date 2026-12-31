package io.github.thanhkaiba.kaimem.core.logic

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

object Due {
    /**
     * The date for a time that came without one ("Gọi anh Nam 14h"): today, or tomorrow once that
     * time today has passed. Without this the time would be dropped, since a time needs a date,
     * and the person would get no reminder for a task they gave a time to.
     */
    fun dateFor(time: LocalTime?, now: ZonedDateTime): LocalDate? {
        time ?: return null
        val today = now.toLocalDate()
        return if (time.isAfter(now.toLocalTime())) today else today.plusDays(1)
    }
}
