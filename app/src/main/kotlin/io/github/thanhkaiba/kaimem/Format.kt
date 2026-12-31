package io.github.thanhkaiba.kaimem

import android.content.res.Resources
import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Dates and times as a Vietnamese speaker would say them. Written out here instead of relying on
 * the device's locale data, so the wording is the same on every phone.
 */
object Format {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    fun time(time: LocalTime): String = time.format(TIME)

    fun weekday(day: DayOfWeek, res: Resources): String = res.getStringArray(R.array.weekdays)[day.value - 1]

    /** "Thứ Năm, 31 tháng 12" */
    fun longDate(date: LocalDate, res: Resources): String =
        res.getString(R.string.date_long, weekday(date.dayOfWeek, res), date.dayOfMonth, date.monthValue)

    /** "Hôm nay", "Ngày mai", "Hôm qua", or "Thứ Sáu 15/1" (with the year when it is not this year). */
    fun day(date: LocalDate, today: LocalDate, res: Resources): String = when (date) {
        today -> res.getString(R.string.day_today)
        today.plusDays(1) -> res.getString(R.string.day_tomorrow)
        today.minusDays(1) -> res.getString(R.string.day_yesterday)
        else -> {
            val base = "${weekday(date.dayOfWeek, res)} ${date.dayOfMonth}/${date.monthValue}"
            if (date.year == today.year) base else "$base/${date.year}"
        }
    }

    /** "17:00 hôm nay", "Ngày mai", or null when the task has no date. */
    fun due(task: Task, today: LocalDate, res: Resources): String? = due(task.dueDate, task.dueTime, today, res)

    fun due(date: LocalDate?, time: LocalTime?, today: LocalDate, res: Resources): String? {
        if (date == null) return null
        val day = day(date, today, res)
        // After a time the day reads as part of the phrase: "17:00 hôm nay", but "17:00 Thứ Sáu 15/1".
        val relative = date in today.minusDays(1)..today.plusDays(1)
        val phrase = if (relative) day.replaceFirstChar { it.lowercase() } else day
        return if (time == null) day else res.getString(R.string.due_time_day, time(time), phrase)
    }

    /** "04:59" for a countdown. */
    fun countdown(millis: Long): String {
        val seconds = (maxOf(millis, 0) + 999) / 1000
        return "%02d:%02d".format(seconds / 60, seconds % 60)
    }
}
