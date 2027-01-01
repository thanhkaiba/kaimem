package io.github.thanhkaiba.kaimem.core.ai

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import kotlin.concurrent.thread

/** A `claude` command that has been started. */
interface ClaudeProcess {
    /** What the command reads. */
    val stdin: OutputStream

    /** What the command prints. */
    val stdout: InputStream
    val stderr: InputStream

    fun waitFor(): Int

    /** Stops the command at once. */
    fun kill()
}

/** Starts the official `claude` command with these arguments, signed in with [token]. */
fun interface ClaudeLauncher {
    @Throws(IOException::class)
    fun start(arguments: List<String>, token: String): ClaudeProcess
}

/**
 * Reaches the model through Claude Code, Anthropic's own command-line program, running on the
 * same device and signed in with the person's own subscription token (from `claude setup-token`).
 * The app only starts that program and reads what it prints; the token goes to nothing else.
 *
 * Claude Code has no switch that holds a reply to a JSON schema without giving the model a tool,
 * so the schema is part of the instructions and the reply is checked when it is read.
 */
class ClaudeCodeEngine(
    private val launcher: ClaudeLauncher,
    private val token: String,
    private val model: String = ClaudeAi.DEFAULT_MODEL,
    private val timeoutMillis: Long = REQUEST_TIMEOUT_MILLIS,
) : AiEngine {

    override suspend fun ask(request: AiRequest): String {
        val system = request.system +
            "\n\nAnswer with only one JSON object matching this JSON Schema, without a code fence:\n" +
            toJson(request.schema)
        val content = buildJsonArray {
            if (request.jpeg != null) {
                add(
                    buildJsonObject {
                        put("type", "image")
                        put(
                            "source",
                            buildJsonObject {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", Base64.getEncoder().encodeToString(request.jpeg))
                            },
                        )
                    },
                )
            }
            add(buildJsonObject { put("type", "text"); put("text", request.text) })
        }
        val message = buildJsonObject {
            put("type", "user")
            put("message", buildJsonObject { put("role", "user"); put("content", content) })
        }
        val arguments = listOf(
            "-p",
            "--input-format", "stream-json",
            "--output-format", "stream-json",
            "--verbose",
            "--include-partial-messages",
            "--model", model,
            "--effort", request.effort.wire,
            "--system-prompt", system,
        ) + SEALED

        val answer = withTimeoutOrNull(timeoutMillis) { run(arguments, "$message\n") }
            ?: throw AiException(AiException.Kind.NETWORK, "Claude Code took too long")
        return withoutFence(answer)
    }

    /** Cancelling the caller stops the command too, so nothing more is spent on an abandoned question. */
    private suspend fun run(arguments: List<String>, input: String): String =
        suspendCancellableCoroutine { waiting: CancellableContinuation<String> ->
            thread(name = "claude") {
                waiting.resumeWith(
                    runCatching {
                        val process = try {
                            launcher.start(arguments, token)
                        } catch (e: IOException) {
                            throw AiException(AiException.Kind.SERVICE, "Claude Code did not start", e, e.message)
                        }
                        waiting.invokeOnCancellation { process.kill() }
                        try {
                            talk(process, input)
                        } catch (e: IOException) {
                            throw AiException(AiException.Kind.SERVICE, "Claude Code stopped", e, e.message)
                        } finally {
                            // A command left behind by an error is not left running.
                            process.kill()
                        }
                    },
                )
            }
        }

    private fun talk(process: ClaudeProcess, input: String): String {
        var errors = ""
        val errorReader = thread { errors = runCatching { process.stderr.bufferedReader().readText() }.getOrDefault("") }
        // The command can exit before it has read a whole photograph (no usage left, say); the
        // reason is then in what it printed, so a failed write is not an error by itself.
        runCatching { process.stdin.use { it.write(input.toByteArray()) } }

        var text = ""
        var result: JsonObject? = null
        process.stdout.bufferedReader().forEachLine { line ->
            val event = runCatching { json.parseToJsonElement(line) as? JsonObject }.getOrNull() ?: return@forEachLine
            when (event.string("type")) {
                "result" -> result = event
                "stream_event" -> {
                    val inner = event["event"] as? JsonObject ?: return@forEachLine
                    when (inner.string("type")) {
                        "message_start" -> text = ""
                        "content_block_delta" -> {
                            val delta = inner["delta"] as? JsonObject
                            if (delta?.string("type") == "text_delta") text += delta.string("text").orEmpty()
                        }
                    }
                }
            }
        }
        val exitCode = process.waitFor()
        errorReader.join()

        val end = result
        val stop = end?.string("stop_reason")
        if (end != null && end["is_error"]?.jsonPrimitive?.content != "true") {
            if (stop == "max_tokens") throw AiException(AiException.Kind.BAD_REPLY, "The reply was cut short")
            return end.string("result").orEmpty().ifEmpty { text }
        }

        val reason = end?.string("result").orEmpty().ifEmpty { errors.trim() }.ifEmpty { "exit code $exitCode" }.take(MAX_DETAIL)
        val status = (end?.get("api_error_status") as? JsonPrimitive)?.intOrNull
        throw when {
            stop == "refusal" -> AiException(AiException.Kind.REFUSED, "The model declined the request")
            status == 401 || status == 403 -> AiException(AiException.Kind.BAD_KEY, "The token was rejected", detail = reason)
            // "not your usage limit" is how Claude Code words a refusal for load.
            USAGE_LIMIT.containsMatchIn(reason) && !reason.contains("not your usage limit") ->
                AiException(AiException.Kind.LIMIT, "The subscription's limit is reached", detail = reason)
            status == 429 || (status != null && status >= 500) -> AiException(AiException.Kind.BUSY, "The service is busy", detail = reason)
            NETWORK.containsMatchIn(reason) -> AiException(AiException.Kind.NETWORK, "Could not reach the service", detail = reason)
            else -> AiException(AiException.Kind.SERVICE, "Claude Code reported an error", detail = reason)
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    private fun withoutFence(text: String) =
        text.replace(Regex("^\\s*```(?:json)?\\s*"), "").replace(Regex("\\s*```\\s*$"), "")

    private fun toJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to toJson(v) })
        is Iterable<*> -> JsonArray(value.map { toJson(it) })
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString())
    }

    companion object {
        /** Longest a whole reply may take before the person is told it did not work. */
        const val REQUEST_TIMEOUT_MILLIS = 180_000L

        /** A token made by `claude setup-token`, as opposed to an API key. */
        fun isToken(credential: String) = credential.trim().startsWith("sk-ant-oat")

        /**
         * Claude only reads and answers: no tools, no servers, none of the customisations a
         * Claude Code installation can carry, and nothing about the exchange kept on disk.
         */
        private val SEALED = listOf("--tools", "", "--strict-mcp-config", "--safe-mode", "--no-session-persistence")

        private const val MAX_DETAIL = 300
        private val USAGE_LIMIT = Regex("usage limit|hit your .{0,20}limit|limit reached|out of .{0,20}usage", RegexOption.IGNORE_CASE)
        private val NETWORK = Regex("connection|network|ENOTFOUND|EAI_AGAIN|ECONNRE|timed out|fetch failed", RegexOption.IGNORE_CASE)
        private val json = Json { ignoreUnknownKeys = true }
    }
}
