package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.model.Task
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

val ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

/** Thursday 31 December 2026, at the given time. */
fun at(hour: Int, minute: Int = 0, day: LocalDate = LocalDate.of(2026, 12, 31)): ZonedDateTime =
    ZonedDateTime.of(day, LocalTime.of(hour, minute), ZONE)

val TODAY: LocalDate = LocalDate.of(2026, 12, 31)

fun task(
    id: String,
    title: String = "Việc $id",
    dueDate: LocalDate? = null,
    dueTime: LocalTime? = null,
    status: TaskStatus = TaskStatus.OPEN,
    createdAt: Long = 0,
    closedAt: Long? = null,
    snoozedUntil: Long? = null,
    remindAt: Long? = null,
    plannedFor: LocalDate? = null,
) = Task(
    id = id,
    title = title,
    dueDate = dueDate,
    dueTime = dueTime,
    status = status,
    createdAt = createdAt,
    closedAt = closedAt,
    snoozedUntil = snoozedUntil,
    remindAt = remindAt,
    plannedFor = plannedFor,
)

fun ZonedDateTime.millis(): Long = toInstant().toEpochMilli()
