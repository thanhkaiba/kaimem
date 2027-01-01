package io.github.thanhkaiba.kaimem.core.ai

import io.github.thanhkaiba.kaimem.core.logic.Due
import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Task
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Asks Claude the app's three questions and reads the answers. How a question travels (the
 * Claude API with a key, or Claude Code with a subscription) is the [engine]'s business.
 */
class ClaudeAi(private val engine: AiEngine) : Ai, AutoCloseable {
    /** Through the Claude API, with the person's own API key. */
    constructor(apiKey: String, baseUrl: String? = null, model: String = DEFAULT_MODEL) : this(ApiEngine(apiKey, baseUrl, model))

    override fun close() = engine.close()

    override suspend fun readPage(jpeg: ByteArray, tracked: List<Task>, now: ZonedDateTime): PageReading {
        val aliases = tracked.take(MAX_TRACKED).withIndex().associate { (i, task) -> "t${i + 1}" to task }
        val reply = engine.ask(
            AiRequest(Prompts.READ_PAGE_SYSTEM, Prompts.readPageUser(aliases, now), jpeg, Prompts.READ_PAGE_SCHEMA, Effort.MEDIUM),
        )
        val parsed = decode(PageReply.serializer(), reply)
        return PageReading(
            lines = parsed.items.map { item ->
                val dueTime = parseTime(item.dueTime)
                val dueDate = parseDate(item.dueDate) ?: Due.dateFor(dueTime, now)
                PageLine(
                    title = item.title,
                    checked = item.checked,
                    dueDate = dueDate,
                    dueTime = dueTime,
                    firstStep = item.firstStep,
                    uncertain = item.uncertain,
                    existingId = item.existingId?.let { aliases[it.trim()]?.id },
                    suggestedAt = if (item.checked) {
                        null
                    } else {
                        Suggestions.usable(dueDate, dueTime, parseDate(item.suggestedDate), parseTime(item.suggestedTime), now)
                    },
                )
            },
            note = parsed.pageNote?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    override suspend fun parseNote(text: String, now: ZonedDateTime): List<DraftTask> {
        val reply = engine.ask(
            AiRequest(Prompts.PARSE_NOTE_SYSTEM, Prompts.parseNoteUser(text, now), null, Prompts.PARSE_NOTE_SCHEMA, Effort.LOW),
        )
        return decode(NoteReply.serializer(), reply).tasks
            .filter { it.title.isNotBlank() }
            .map {
                val dueTime = parseTime(it.dueTime)
                val dueDate = parseDate(it.dueDate) ?: Due.dateFor(dueTime, now)
                DraftTask(
                    title = it.title.trim(),
                    firstStep = it.firstStep.trim().ifEmpty { null },
                    dueDate = dueDate,
                    dueTime = dueTime,
                    suggestedAt = Suggestions.usable(dueDate, dueTime, parseDate(it.suggestedDate), parseTime(it.suggestedTime), now),
                )
            }
    }

    override suspend fun unstick(task: Task, reason: StuckReason): Unstuck {
        val reply = engine.ask(
            AiRequest(Prompts.UNSTICK_SYSTEM, Prompts.unstickUser(task, reason), null, Prompts.UNSTICK_SCHEMA, Effort.LOW),
        )
        val parsed = decode(UnstickReply.serializer(), reply)
        if (parsed.firstStep.isBlank()) throw AiException(AiException.Kind.BAD_REPLY, "The reply has no first step")
        return Unstuck(parsed.title.trim().ifEmpty { task.title }, parsed.firstStep.trim())
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, text: String): T = try {
        json.decodeFromString(serializer, text)
    } catch (e: SerializationException) {
        throw AiException(AiException.Kind.BAD_REPLY, "The reply is not the expected JSON", e)
    } catch (e: IllegalArgumentException) {
        throw AiException(AiException.Kind.BAD_REPLY, "The reply is not the expected JSON", e)
    }

    @Serializable
    private data class PageReply(
        val items: List<PageItem> = emptyList(),
        @SerialName("page_note") val pageNote: String? = null,
    )

    @Serializable
    private data class PageItem(
        val title: String,
        val checked: Boolean = false,
        @SerialName("due_date") val dueDate: String? = null,
        @SerialName("due_time") val dueTime: String? = null,
        @SerialName("suggested_date") val suggestedDate: String? = null,
        @SerialName("suggested_time") val suggestedTime: String? = null,
        @SerialName("first_step") val firstStep: String? = null,
        val uncertain: Boolean = false,
        @SerialName("existing_id") val existingId: String? = null,
    )

    @Serializable
    private data class NoteReply(val tasks: List<NoteItem> = emptyList())

    @Serializable
    private data class NoteItem(
        val title: String,
        @SerialName("due_date") val dueDate: String? = null,
        @SerialName("due_time") val dueTime: String? = null,
        @SerialName("suggested_date") val suggestedDate: String? = null,
        @SerialName("suggested_time") val suggestedTime: String? = null,
        @SerialName("first_step") val firstStep: String = "",
    )

    @Serializable
    private data class UnstickReply(val title: String = "", @SerialName("first_step") val firstStep: String = "")

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-6"

        /** More tracked tasks than this would crowd the request without helping the match. */
        private const val MAX_TRACKED = 200

        private val json = Json { ignoreUnknownKeys = true }
        private val TIME = DateTimeFormatter.ofPattern("H:mm[:ss]")

        /** A date or time the model wrote in an unexpected form is dropped, not guessed at. */
        internal fun parseDate(value: String?): LocalDate? = try {
            value?.trim()?.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
        } catch (e: DateTimeParseException) {
            null
        }

        internal fun parseTime(value: String?): LocalTime? = try {
            value?.trim()?.takeIf { it.isNotEmpty() }?.let { LocalTime.parse(it, TIME) }
        } catch (e: DateTimeParseException) {
            null
        }
    }
}
