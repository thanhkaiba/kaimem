package io.github.thanhkaiba.kaimem.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Serializable
enum class TaskStatus { OPEN, DONE, DROPPED }

/** Where a task was first written down. */
@Serializable
enum class TaskSource { PAGE, QUICK }

/**
 * One thing to do.
 *
 * Due date and time are "wall clock" values with no zone: a task due at 17:00 is due at 17:00
 * wherever the phone is. Snooze and reminder instants are epoch milliseconds.
 */
@Serializable
data class Task(
    val id: String,
    val title: String,
    /** A concrete action of about two minutes that gets the task started. */
    val firstStep: String? = null,
    @Serializable(LocalDateIso::class) val dueDate: LocalDate? = null,
    @Serializable(LocalTimeIso::class) val dueTime: LocalTime? = null,
    val status: TaskStatus = TaskStatus.OPEN,
    val source: TaskSource = TaskSource.QUICK,
    val pageId: String? = null,
    val createdAt: Long,
    val closedAt: Long? = null,
    /** Hidden from the "now" card until this instant. */
    val snoozedUntil: Long? = null,
    /** Notify at this instant that the task is back (set by short snoozes). */
    val remindAt: Long? = null,
    /** How many times "later" was chosen since the app last asked why. */
    val postponeCount: Int = 0,
    /** The day this task was picked as one of the day's few tasks. */
    @Serializable(LocalDateIso::class) val plannedFor: LocalDate? = null,
    /**
     * A reminder time proposed for a task that names none, still waiting for the person's answer.
     * It reminds about nothing until it is accepted and becomes the task's due time.
     */
    @Serializable(LocalDateTimeIso::class) val suggestedAt: LocalDateTime? = null,
) {
    val isOpen: Boolean get() = status == TaskStatus.OPEN

    /** The exact moment the task is due, when it has both a date and a time. */
    val dueAt: LocalDateTime? get() = if (dueDate != null && dueTime != null) LocalDateTime.of(dueDate, dueTime) else null
}

/**
 * A notebook page that was photographed and read. The photo itself is not kept once the reading
 * is saved; [fileName] is the name it had.
 */
@Serializable
data class Page(
    val id: String,
    val fileName: String,
    val capturedAt: Long,
)

@Serializable
data class AppData(
    val version: Int = 1,
    val tasks: List<Task> = emptyList(),
    val pages: List<Page> = emptyList(),
)

/** A task that has been read or typed but not saved yet. */
data class DraftTask(
    val title: String,
    val firstStep: String? = null,
    val dueDate: LocalDate? = null,
    val dueTime: LocalTime? = null,
    /** The reader had to guess at least one word. */
    val uncertain: Boolean = false,
    /**
     * A reminder time the reader proposes for a task whose text names none. It is only an offer:
     * it becomes the task's time when the person accepts it, and is dropped otherwise.
     */
    val suggestedAt: LocalDateTime? = null,
)

object LocalDateIso : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

object LocalDateTimeIso : KSerializer<LocalDateTime> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDateTime", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDateTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDateTime = LocalDateTime.parse(decoder.decodeString())
}

object LocalTimeIso : KSerializer<LocalTime> {
    override val descriptor = PrimitiveSerialDescriptor("LocalTime", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalTime = LocalTime.parse(decoder.decodeString())
}
