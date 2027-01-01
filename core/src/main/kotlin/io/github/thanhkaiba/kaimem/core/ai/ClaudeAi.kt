package io.github.thanhkaiba.kaimem.core.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.core.Timeout
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.ServiceUnavailableException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams
import io.github.thanhkaiba.kaimem.core.logic.Due
import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Base64

/**
 * Talks to the Claude API with the person's own API key.
 *
 * Replies are constrained to a JSON schema, so the app reads fields instead of parsing prose.
 * Requests opt in to server-side fallbacks: if the model declines a request, the service runs it
 * on another model instead of returning the refusal.
 */
class ClaudeAi(
    apiKey: String,
    baseUrl: String? = null,
    private val model: String = DEFAULT_MODEL,
) : Ai, AutoCloseable {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apiKey(apiKey)
        .apply { if (baseUrl != null) baseUrl(baseUrl) }
        // A person is waiting with the phone in their hand, so the SDK's ten-minute default is too
        // long. Replies are streamed: a slow reading keeps the connection alive as long as
        // something arrives, and only silence or the overall limit ends it.
        .timeout(Timeout.builder().connect(CONNECT_TIMEOUT).read(SILENCE_TIMEOUT).request(REQUEST_TIMEOUT).build())
        // No automatic retries: the SDK would also repeat a request that timed out, which the
        // service may still complete and charge for. What is safe to repeat is repeated in [send].
        .maxRetries(0)
        .build()

    override fun close() = client.close()

    override suspend fun readPage(jpeg: ByteArray, tracked: List<Task>, now: ZonedDateTime): PageReading {
        val aliases = tracked.take(MAX_TRACKED).withIndex().associate { (i, task) -> "t${i + 1}" to task }
        val image = BetaImageBlockParam.builder()
            .source(
                BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                    .data(Base64.getEncoder().encodeToString(jpeg))
                    .build(),
            )
            .build()
        val reply = ask(
            system = Prompts.READ_PAGE_SYSTEM,
            content = listOf(BetaContentBlockParam.ofImage(image), text(Prompts.readPageUser(aliases, now))),
            schema = Prompts.READ_PAGE_SCHEMA,
            effort = BetaOutputConfig.Effort.MEDIUM,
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
        val reply = ask(
            system = Prompts.PARSE_NOTE_SYSTEM,
            content = listOf(text(Prompts.parseNoteUser(text, now))),
            schema = Prompts.PARSE_NOTE_SCHEMA,
            effort = BetaOutputConfig.Effort.LOW,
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
        val reply = ask(
            system = Prompts.UNSTICK_SYSTEM,
            content = listOf(text(Prompts.unstickUser(task, reason))),
            schema = Prompts.UNSTICK_SCHEMA,
            effort = BetaOutputConfig.Effort.LOW,
        )
        val parsed = decode(UnstickReply.serializer(), reply)
        if (parsed.firstStep.isBlank()) throw AiException(AiException.Kind.BAD_REPLY, "The reply has no first step")
        return Unstuck(parsed.title.trim().ifEmpty { task.title }, parsed.firstStep.trim())
    }

    /** Sends one request and returns the JSON text of the reply. */
    private suspend fun ask(
        system: String,
        content: List<BetaContentBlockParam>,
        schema: Map<String, Any>,
        effort: BetaOutputConfig.Effort,
    ): String {
        val format = BetaJsonOutputFormat.builder()
            .schema(
                BetaJsonOutputFormat.Schema.builder()
                    .putAllAdditionalProperties(schema.mapValues { JsonValue.from(it.value) })
                    .build(),
            )
            .build()
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(MAX_TOKENS)
            .system(system)
            .addUserMessageOfContentBlockParams(content)
            // Thinking is always on for this model; effort is the control for how much.
            .outputConfig(BetaOutputConfig.builder().effort(effort).format(format).build())
            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            .fallbacksDefault()
            .build()

        // The service can fail to produce schema-valid output once in a while; a second request
        // usually succeeds, a third rarely adds anything.
        repeat(2) { attempt ->
            val message = send(params)
            val stop = message.stopReason().orElse(null)
            when (stop) {
                BetaStopReason.END_TURN -> {
                    val text = message.content().mapNotNull { it.text().orElse(null)?.text() }.lastOrNull()
                    return text ?: throw AiException(AiException.Kind.BAD_REPLY, "The reply has no text")
                }
                BetaStopReason.REFUSAL -> throw AiException(AiException.Kind.REFUSED, "The model declined the request")
                BetaStopReason.SCHEMA_ENFORCEMENT_FAILED -> if (attempt == 1) {
                    throw AiException(AiException.Kind.BAD_REPLY, "The reply did not match the expected shape")
                }
                else -> throw AiException(AiException.Kind.BAD_REPLY, "The reply stopped early: $stop")
            }
        }
        throw AiException(AiException.Kind.BAD_REPLY, "No usable reply")
    }

    /**
     * Sends the request and collects the streamed reply. A refusal for load (too many requests,
     * overloaded) comes back before any work is done and is tried once more; a timeout or a
     * dropped connection is not, because that request may still be completed and charged for.
     * The person decides whether to try those again.
     */
    private suspend fun send(params: MessageCreateParams): BetaMessage {
        var busy = 0
        while (true) {
            try {
                return runInterruptible(Dispatchers.IO) {
                    val accumulator = BetaMessageAccumulator.create()
                    client.beta().messages().createStreaming(params).use { response ->
                        response.stream().forEach { accumulator.accumulate(it) }
                    }
                    accumulator.message()
                }
            } catch (e: AnthropicException) {
                val failure = translate(e)
                if (failure.kind != AiException.Kind.BUSY || busy++ >= BUSY_RETRIES) throw failure
                delay(BUSY_WAIT_MILLIS)
            } catch (e: IllegalStateException) {
                // The stream ended before the reply was complete.
                throw AiException(AiException.Kind.NETWORK, "The reply was cut off", e)
            }
        }
    }

    private fun text(value: String) = BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(value).build())

    private fun translate(e: AnthropicException): AiException = when (e) {
        is UnauthorizedException, is PermissionDeniedException ->
            AiException(AiException.Kind.BAD_KEY, "The API key was rejected", e)
        is PaymentRequiredException ->
            AiException(AiException.Kind.NO_CREDIT, "The API account has no credit", e)
        is RateLimitException, is OverloadedException, is ServiceUnavailableException, is InternalServerException ->
            AiException(AiException.Kind.BUSY, "The service is busy", e)
        // The service reports an empty balance as a bad request, not as "payment required".
        is BadRequestException -> if (e.message.orEmpty().contains("credit balance", ignoreCase = true)) {
            AiException(AiException.Kind.NO_CREDIT, "The API account has no credit", e)
        } else {
            AiException(AiException.Kind.SERVICE, "The service returned an error (${e.statusCode()})", e)
        }
        is AnthropicIoException ->
            AiException(AiException.Kind.NETWORK, "Could not reach the service", e)
        is AnthropicServiceException ->
            AiException(AiException.Kind.SERVICE, "The service returned an error (${e.statusCode()})", e)
        else -> AiException(AiException.Kind.BAD_REPLY, "The reply could not be read", e)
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

        /** Room for thinking plus a page of tasks; the replies themselves are a few hundred tokens. */
        private const val MAX_TOKENS = 16_000L

        /** More tracked tasks than this would crowd the request without helping the match. */
        private const val MAX_TRACKED = 200

        private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(20)

        /** Longest stretch with nothing arriving; the service sends something every few seconds. */
        private val SILENCE_TIMEOUT: Duration = Duration.ofSeconds(60)

        /** Longest a whole reply may take before the person is told it did not work. */
        private val REQUEST_TIMEOUT: Duration = Duration.ofMinutes(3)

        private const val BUSY_RETRIES = 1
        private const val BUSY_WAIT_MILLIS = 2_000L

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
