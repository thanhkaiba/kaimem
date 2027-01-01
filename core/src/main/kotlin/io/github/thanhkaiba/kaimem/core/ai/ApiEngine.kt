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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import java.time.Duration
import java.util.Base64

/**
 * Reaches the model through the Claude API with the person's own API key, paid by use.
 *
 * Replies are constrained to a JSON schema, so the app reads fields instead of parsing prose.
 * Requests opt in to server-side fallbacks: if the model declines a request, the service runs it
 * on another model instead of returning the refusal.
 */
class ApiEngine(
    apiKey: String,
    baseUrl: String? = null,
    private val model: String = ClaudeAi.DEFAULT_MODEL,
) : AiEngine {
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

    override suspend fun ask(request: AiRequest): String {
        val content = buildList {
            if (request.jpeg != null) {
                val source = BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                    .data(Base64.getEncoder().encodeToString(request.jpeg))
                    .build()
                add(BetaContentBlockParam.ofImage(BetaImageBlockParam.builder().source(source).build()))
            }
            add(BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(request.text).build()))
        }
        val effort = when (request.effort) {
            Effort.LOW -> BetaOutputConfig.Effort.LOW
            Effort.MEDIUM -> BetaOutputConfig.Effort.MEDIUM
        }
        val format = BetaJsonOutputFormat.builder()
            .schema(
                BetaJsonOutputFormat.Schema.builder()
                    .putAllAdditionalProperties(request.schema.mapValues { JsonValue.from(it.value) })
                    .build(),
            )
            .build()
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(MAX_TOKENS)
            .system(request.system)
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

    private companion object {
        /** Room for thinking plus a page of tasks; the replies themselves are a few hundred tokens. */
        const val MAX_TOKENS = 16_000L

        val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(20)

        /** Longest stretch with nothing arriving; the service sends something every few seconds. */
        val SILENCE_TIMEOUT: Duration = Duration.ofSeconds(60)

        /** Longest a whole reply may take before the person is told it did not work. */
        val REQUEST_TIMEOUT: Duration = Duration.ofMinutes(3)

        const val BUSY_RETRIES = 1
        const val BUSY_WAIT_MILLIS = 2_000L
    }
}
