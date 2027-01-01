package io.github.thanhkaiba.kaimem.core

import com.sun.net.httpserver.HttpServer
import io.github.thanhkaiba.kaimem.core.ai.AiException
import io.github.thanhkaiba.kaimem.core.ai.AiRequest
import io.github.thanhkaiba.kaimem.core.ai.ClaudeAi
import io.github.thanhkaiba.kaimem.core.ai.ClaudeCodeEngine
import io.github.thanhkaiba.kaimem.core.ai.ClaudeLauncher
import io.github.thanhkaiba.kaimem.core.ai.ClaudeProcess
import io.github.thanhkaiba.kaimem.core.ai.Effort
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.InetSocketAddress
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The path through Claude Code: what the command is given, and how what it prints is read. */
class ClaudeCodeEngineTest {
    /** A command that prints [lines] and exits. */
    private class Scripted(lines: List<String>, stderrText: String = "", private val exit: Int = 0) : ClaudeProcess {
        val written = ByteArrayOutputStream()
        var killed = false
        override val stdin: OutputStream = written
        override val stdout: InputStream = ByteArrayInputStream(lines.joinToString("") { "$it\n" }.toByteArray())
        override val stderr: InputStream = ByteArrayInputStream(stderrText.toByteArray())
        override fun waitFor() = exit
        override fun kill() {
            killed = true
        }
    }

    private var arguments = emptyList<String>()
    private var tokenGiven = ""

    private fun engine(process: ClaudeProcess) = ClaudeCodeEngine(
        ClaudeLauncher { args, token ->
            arguments = args
            tokenGiven = token
            process
        },
        token = TOKEN,
    )

    private val request = AiRequest("Read the note.", "mai 9h gọi anh Nam", null, mapOf("type" to "object", "required" to listOf("tasks")), Effort.LOW)

    // The lines below are what Claude Code 2.1.358 printed for each case, cut down to the fields read.
    private fun delta(text: String) =
        """{"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":${Json.encodeToString(text)}}}}"""

    private fun result(text: String, error: Boolean = false, status: Int? = null, stop: String = "end_turn") =
        """{"type":"result","subtype":"success","is_error":$error,"api_error_status":$status,"stop_reason":"$stop","result":${Json.encodeToString(text)}}"""

    @Test
    fun `the command gets the question, the reply shape and no tools`() = runBlocking {
        val process = Scripted(
            listOf(
                """{"type":"system","subtype":"init","tools":[]}""",
                "not json at all",
                """{"type":"stream_event","event":{"type":"message_start","message":{"content":[]}}}""",
                delta("""{"tasks":"""),
                delta("""[]}"""),
                result("""{"tasks":[]}"""),
            ),
        )
        val jpeg = byteArrayOf(9, 8, 7)
        val reply = engine(process).ask(AiRequest("Read the page.", "Today is Friday.", jpeg, request.schema, Effort.MEDIUM))
        assertEquals("""{"tasks":[]}""", reply)
        assertEquals(TOKEN, tokenGiven)

        fun after(flag: String) = arguments[arguments.indexOf(flag) + 1]
        assertEquals("-p", arguments.first())
        assertEquals("claude-opus-5-6", after("--model"))
        assertEquals("medium", after("--effort"))
        assertEquals("", after("--tools"))
        assertTrue(arguments.containsAll(listOf("--strict-mcp-config", "--safe-mode", "--no-session-persistence")))
        val system = after("--system-prompt")
        assertTrue(system.startsWith("Read the page."))
        assertContains(system, """{"type":"object","required":["tasks"]}""")

        val sent = Json.parseToJsonElement(process.written.toString(Charsets.UTF_8).trim()).jsonObject
        val content = sent.getValue("message").jsonObject.getValue("content").jsonArray
        assertEquals("image", content[0].jsonObject.getValue("type").jsonPrimitive.content)
        assertEquals("CQgH", content[0].jsonObject.getValue("source").jsonObject.getValue("data").jsonPrimitive.content)
        assertEquals("Today is Friday.", content[1].jsonObject.getValue("text").jsonPrimitive.content)
    }

    @Test
    fun `a reply wrapped in a code fence is unwrapped, and streamed text stands in for an empty result`() = runBlocking {
        assertEquals("""{"a":1}""", engine(Scripted(listOf(result("```json\n{\"a\":1}\n```")))).ask(request))
        assertEquals("""{"b":2}""", engine(Scripted(listOf(delta("""{"b":"""), delta("2}"), result("")))).ask(request))
    }

    private fun failure(process: ClaudeProcess) = assertFailsWith<AiException> { runBlocking { engine(process).ask(request) } }

    @Test
    fun `what the command reports is told apart`() {
        val rejected = failure(Scripted(listOf(result("Failed to authenticate. API Error: 401", error = true, status = 401, stop = "stop_sequence")), exit = 1))
        assertEquals(AiException.Kind.BAD_KEY, rejected.kind)

        val busy = "API Error: Server is temporarily limiting requests (not your usage limit)"
        assertEquals(AiException.Kind.BUSY, failure(Scripted(listOf(result(busy, error = true, status = 429)), exit = 1)).kind)

        val limit = failure(Scripted(listOf(result("You've hit your session limit · resets 3pm", error = true, status = 429)), exit = 1))
        assertEquals(AiException.Kind.LIMIT, limit.kind)
        assertEquals("You've hit your session limit · resets 3pm", limit.detail)

        val refused = result("API Error: safeguards flagged this message", error = true, stop = "refusal")
        assertEquals(AiException.Kind.REFUSED, failure(Scripted(listOf(refused), exit = 1)).kind)

        assertEquals(AiException.Kind.BAD_REPLY, failure(Scripted(listOf(result("""{"tasks":[""", stop = "max_tokens")))).kind)

        val offline = result("API Error: Connection error. fetch failed", error = true)
        assertEquals(AiException.Kind.NETWORK, failure(Scripted(listOf(offline), exit = 1)).kind)

        // Nothing usable printed: what went to the error stream is passed on.
        val crashed = failure(Scripted(emptyList(), stderrText = "proot error: execve: Permission denied", exit = 255))
        assertEquals(AiException.Kind.SERVICE, crashed.kind)
        assertEquals("proot error: execve: Permission denied", crashed.detail)
        assertEquals("exit code 3", failure(Scripted(emptyList(), exit = 3)).detail)
    }

    @Test
    fun `a command that cannot start is an error with its reason`() {
        val engine = ClaudeCodeEngine({ _, _ -> throw IOException("no such file") }, TOKEN)
        val failed = assertFailsWith<AiException> { runBlocking { engine.ask(request) } }
        assertEquals(AiException.Kind.SERVICE, failed.kind)
        assertEquals("no such file", failed.detail)
    }

    /** A command that prints nothing until it is killed. */
    private class Hanging : ClaudeProcess {
        private val feed = PipedOutputStream()
        val killed = CountDownLatch(1)
        override val stdin: OutputStream = ByteArrayOutputStream()
        override val stdout: InputStream = PipedInputStream(feed)
        override val stderr: InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor() = 137
        override fun kill() {
            feed.close()
            killed.countDown()
        }
    }

    @Test
    fun `giving up or taking too long stops the command`() = runBlocking {
        val abandoned = Hanging()
        val asking = async { engine(abandoned).ask(request) }
        delay(200)
        asking.cancel()
        assertTrue(abandoned.killed.await(5, TimeUnit.SECONDS))

        val slow = Hanging()
        val engine = ClaudeCodeEngine({ _, _ -> slow }, TOKEN, timeoutMillis = 200)
        assertEquals(AiException.Kind.NETWORK, assertFailsWith<AiException> { engine.ask(request) }.kind)
        assertTrue(slow.killed.await(5, TimeUnit.SECONDS))
    }

    /**
     * The whole path with the real Claude Code, when it is installed on the machine running the
     * tests: the real command, given a made-up token, talks to a local stand-in for the service.
     */
    @Test
    fun `the real claude command carries a question and its answer`() {
        val claude = System.getenv("PATH").orEmpty().split(File.pathSeparator).map { File(it, "claude") }.firstOrNull { it.canExecute() }
        assumeTrue(claude != null, "Claude Code is not installed here")

        val seen = mutableListOf<Pair<Map<String, String>, JsonObject>>()
        val answer = """{"tasks":[{"title":"Gọi anh Nam","due_date":null,"due_time":"09:00","first_step":"Mở danh bạ"}]}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val body = exchange.requestBody.readBytes().decodeToString()
                if (exchange.requestMethod != "POST" || !exchange.requestURI.path.endsWith("/v1/messages")) {
                    exchange.sendResponseHeaders(404, -1)
                    return@createContext
                }
                synchronized(seen) {
                    seen += exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString(",") } to
                        Json.parseToJsonElement(body).jsonObject
                }
                val events = listOf(
                    buildJsonObject {
                        put("type", "message_start")
                        put(
                            "message",
                            buildJsonObject {
                                put("id", "msg_1"); put("type", "message"); put("role", "assistant"); put("model", "claude-opus-5-6")
                                put("content", buildJsonArray {})
                                put("stop_reason", null as String?); put("stop_sequence", null as String?)
                                put("usage", buildJsonObject { put("input_tokens", 10); put("output_tokens", 1) })
                            },
                        )
                    },
                    buildJsonObject { put("type", "content_block_start"); put("index", 0); put("content_block", buildJsonObject { put("type", "text"); put("text", "") }) },
                    buildJsonObject { put("type", "content_block_delta"); put("index", 0); put("delta", buildJsonObject { put("type", "text_delta"); put("text", answer) }) },
                    buildJsonObject { put("type", "content_block_stop"); put("index", 0) },
                    buildJsonObject {
                        put("type", "message_delta")
                        put("delta", buildJsonObject { put("stop_reason", "end_turn"); put("stop_sequence", null as String?) })
                        put("usage", buildJsonObject { put("output_tokens", 20) })
                    },
                    buildJsonObject { put("type", "message_stop") },
                )
                val bytes = events.joinToString("") { "event: ${it.getValue("type").jsonPrimitive.content}\ndata: $it\n\n" }.encodeToByteArray()
                exchange.responseHeaders.add("content-type", "text/event-stream")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
        // An empty home and working folder: nothing of this machine's own sign-in or settings is used.
        val home = Files.createTempDirectory("kaimem-claude").toFile()
        val launcher = ClaudeLauncher { arguments, token ->
            val builder = ProcessBuilder(listOf(claude!!.path) + arguments).directory(home)
            builder.environment().apply {
                val path = getValue("PATH")
                clear()
                put("PATH", path)
                put("HOME", home.path)
                put("DISABLE_AUTOUPDATER", "1")
                put("CLAUDE_CODE_MAX_RETRIES", "0")
                put("ANTHROPIC_BASE_URL", "http://127.0.0.1:${server.address.port}")
                put("CLAUDE_CODE_OAUTH_TOKEN", token)
            }
            val process = builder.start()
            object : ClaudeProcess {
                override val stdin = process.outputStream
                override val stdout = process.inputStream
                override val stderr = process.errorStream
                override fun waitFor() = process.waitFor()
                override fun kill() {
                    process.destroyForcibly()
                }
            }
        }
        try {
            val ai = ClaudeAi(ClaudeCodeEngine(launcher, TOKEN))
            val now = ZonedDateTime.of(2027, 1, 1, 10, 0, 0, 0, ZoneId.of("Asia/Ho_Chi_Minh"))
            val draft = runBlocking { ai.parseNote("mai 9h gọi anh Nam", now) }.single()
            assertEquals("Gọi anh Nam", draft.title)
            assertEquals("Mở danh bạ", draft.firstStep)

            val (headers, body) = synchronized(seen) { seen.last() }
            // Claude Code signs in with the token itself; the app never puts it in a request.
            assertEquals("Bearer $TOKEN", headers["authorization"])
            assertEquals("claude-opus-5-6", body.getValue("model").jsonPrimitive.content)
            assertTrue(body.getValue("tools").jsonArray.isEmpty())
            assertContains(body.getValue("system").toString(), "Answer with only one JSON object matching this JSON Schema")
            assertContains(body.getValue("messages").toString(), "mai 9h gọi anh Nam")
        } finally {
            server.stop(0)
            home.deleteRecursively()
        }
    }

    private companion object {
        const val TOKEN = "sk-ant-oat01-made-up-for-the-test"
    }
}
