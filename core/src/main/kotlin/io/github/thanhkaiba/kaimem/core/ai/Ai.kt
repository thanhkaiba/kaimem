package io.github.thanhkaiba.kaimem.core.ai

import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/** One checkbox line found on a photographed page. */
data class PageLine(
    val title: String,
    /** The box is ticked, crossed or struck through. */
    val checked: Boolean,
    val dueDate: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val firstStep: String? = null,
    /** At least one word was a guess. */
    val uncertain: Boolean = false,
    /** The id of the already tracked task this line is, when the reader recognised it. */
    val existingId: String? = null,
    /** When the reader would remind about a line that names no time; see [DraftTask.suggestedAt]. */
    val suggestedAt: LocalDateTime? = null,
)

data class PageReading(
    val lines: List<PageLine>,
    /** A short remark for the person when the page could not be used (not a page, no boxes). */
    val note: String? = null,
)

/** What the person says is in the way of a task they keep putting off. */
enum class StuckReason { TOO_BIG, UNCLEAR, DREAD }

data class Unstuck(val title: String, val firstStep: String)

/** The three things the app asks a model to do. */
interface Ai {
    /**
     * Reads the checkbox lines on a notebook page. [tracked] are tasks the app already knows
     * (open ones and recently closed ones) so the reader can say which lines are not new.
     */
    suspend fun readPage(jpeg: ByteArray, tracked: List<Task>, now: ZonedDateTime): PageReading

    /** Turns a typed or spoken note into one or more tasks. */
    suspend fun parseNote(text: String, now: ZonedDateTime): List<DraftTask>

    /** Proposes a clearer wording and a smaller first step for a task that keeps being put off. */
    suspend fun unstick(task: Task, reason: StuckReason): Unstuck
}

/** How hard the model should work on a request. */
enum class Effort(val wire: String) { LOW("low"), MEDIUM("medium") }

/** One question for the model: what it is told, what it is shown, and the shape of the answer. */
class AiRequest(
    val system: String,
    val text: String,
    /** A photograph to look at, as JPEG bytes. */
    val jpeg: ByteArray?,
    val schema: Map<String, Any>,
    val effort: Effort,
)

/** A way of reaching the model: the Claude API with a key, or Claude Code with a subscription. */
interface AiEngine : AutoCloseable {
    /** Sends one request and returns the JSON text of the reply. */
    suspend fun ask(request: AiRequest): String

    override fun close() {}
}

class AiException(
    val kind: Kind,
    message: String,
    cause: Throwable? = null,
    /** What the service itself said, when that helps the person (when a limit resets, say). */
    val detail: String? = null,
) : Exception(message, cause) {
    enum class Kind {
        /** No API key or token has been entered. */
        NO_KEY,
        /** The key or token was rejected. */
        BAD_KEY,
        /** The API account has run out of credit. */
        NO_CREDIT,
        /** The subscription's usage limit is reached for now. */
        LIMIT,
        /** A token for Claude Code is saved, but Claude Code is not on the phone yet. */
        NOT_INSTALLED,
        /** The request did not reach the service or timed out. */
        NETWORK,
        /** Too many requests, or the service is overloaded; trying again later can work. */
        BUSY,
        /** The model declined the request. */
        REFUSED,
        /** The reply could not be used. */
        BAD_REPLY,
        /** Any other error from the service. */
        SERVICE,
    }
}
