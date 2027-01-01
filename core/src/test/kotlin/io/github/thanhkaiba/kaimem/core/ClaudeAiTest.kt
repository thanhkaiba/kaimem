package io.github.thanhkaiba.kaimem.core

import com.sun.net.httpserver.HttpServer
import io.github.thanhkaiba.kaimem.core.ai.AiException
import io.github.thanhkaiba.kaimem.core.ai.ClaudeAi
import io.github.thanhkaiba.kaimem.core.ai.StuckReason
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.InetSocketAddress
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs the real client against a local stand-in for the API, to check what is sent and how replies are read. */
class ClaudeAiTest {
    private data class Seen(val path: String, val headers: Map<String, String>, val body: JsonObject)
    private data class Canned(val status: Int, val body: String, val contentType: String = "application/json")

    private val seen = mutableListOf<Seen>()
    private val replies = ArrayDeque<Canned>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            seen += Seen(
                exchange.requestURI.toString(),
                exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString(",") },
                Json.parseToJsonElement(body).jsonObject,
            )
            val reply = replies.removeFirst()
            val bytes = reply.body.encodeToByteArray()
            exchange.responseHeaders.add("content-type", reply.contentType)
            exchange.sendResponseHeaders(reply.status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val ai = ClaudeAi(apiKey = "sk-ant-api03-test", baseUrl = "http://127.0.0.1:${server.address.port}")

    @AfterTest
    fun stop() {
        ai.close()
        server.stop(0)
    }

    /** A reply as the service streams it: the message opens, each block arrives, the message closes. */
    private fun message(stopReason: String, text: String? = null): Canned {
        val events = buildList {
            add(
                buildJsonObject {
                    put("type", "message_start")
                    put(
                        "message",
                        buildJsonObject {
                            put("id", "msg_1")
                            put("type", "message")
                            put("role", "assistant")
                            put("model", "claude-opus-5-6")
                            put("content", buildJsonArray {})
                            put("stop_reason", null as String?)
                            put("stop_sequence", null as String?)
                            put("usage", buildJsonObject { put("input_tokens", 10); put("output_tokens", 1) })
                        },
                    )
                },
            )
            fun block(index: Int, start: JsonObject, delta: JsonObject) {
                add(buildJsonObject { put("type", "content_block_start"); put("index", index); put("content_block", start) })
                add(buildJsonObject { put("type", "content_block_delta"); put("index", index); put("delta", delta) })
                add(buildJsonObject { put("type", "content_block_stop"); put("index", index) })
            }
            block(
                0,
                buildJsonObject { put("type", "thinking"); put("thinking", ""); put("signature", "") },
                buildJsonObject { put("type", "signature_delta"); put("signature", "sig") },
            )
            if (text != null) {
                block(
                    1,
                    buildJsonObject { put("type", "text"); put("text", "") },
                    buildJsonObject { put("type", "text_delta"); put("text", text) },
                )
            }
            add(
                buildJsonObject {
                    put("type", "message_delta")
                    put("delta", buildJsonObject { put("stop_reason", stopReason); put("stop_sequence", null as String?) })
                    put("usage", buildJsonObject { put("output_tokens", 20) })
                },
            )
            add(buildJsonObject { put("type", "message_stop") })
        }
        val body = events.joinToString("") { "event: ${it.getValue("type").jsonPrimitive.content}\ndata: $it\n\n" }
        return Canned(200, body, "text/event-stream")
    }

    private val pageJson = """
        {"items":[
          {"title":"Gọi anh Nam vụ hợp đồng","checked":true,"due_date":null,"due_time":null,"suggested_date":"2027-01-01","suggested_time":"09:00","first_step":"Mở danh bạ","uncertain":false,"existing_id":"t1"},
          {"title":"Nộp báo cáo thuế","checked":false,"due_date":"2027-01-15","due_time":"9:00","suggested_date":"2027-01-15","suggested_time":"10:00","first_step":"Mở thư mục hóa đơn","uncertain":true,"existing_id":null},
          {"title":"Mua sữa","checked":false,"due_date":"thứ 6","due_time":"sáng","suggested_date":"2027-01-01","suggested_time":"17:30","first_step":"Ghi vào danh sách","uncertain":false,"existing_id":"t9"}
        ],"page_note":null}
    """.trimIndent()

    @Test
    fun `read page sends the photo, the tracked tasks and the reply shape`() = runBlocking {
        replies += message("end_turn", pageJson)
        val tracked = listOf(task("real-id-1", "Gọi anh Nam vụ hợp đồng"))
        val jpeg = byteArrayOf(1, 2, 3, 4)

        val reading = ai.readPage(jpeg, tracked, at(21))

        val request = seen.single()
        assertTrue(request.path.startsWith("/v1/messages"))
        // The SDK sends the key as a bearer token on the current API version.
        assertEquals("Bearer sk-ant-api03-test", request.headers["authorization"])
        assertTrue("server-side-fallback-2026-07-01" in request.headers.getValue("anthropic-beta"))
        val body = request.body
        assertEquals("claude-opus-5-6", body.getValue("model").jsonPrimitive.content)
        assertEquals(JsonPrimitive("default"), body["fallbacks"])
        assertNull(body["thinking"])
        val output = body.getValue("output_config").jsonObject
        assertEquals("medium", output.getValue("effort").jsonPrimitive.content)
        val format = output.getValue("format").jsonObject
        assertEquals("json_schema", format.getValue("type").jsonPrimitive.content)
        val schema = format.getValue("schema").jsonObject
        assertEquals("object", schema.getValue("type").jsonPrimitive.content)
        assertEquals(JsonPrimitive(false), schema["additionalProperties"])
        val item = schema.getValue("properties").jsonObject.getValue("items").jsonObject.getValue("items").jsonObject
        assertEquals(
            setOf(
                "title", "checked", "due_date", "due_time", "suggested_date", "suggested_time",
                "first_step", "uncertain", "existing_id",
            ),
            item.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet(),
        )

        val content = body.getValue("messages").jsonArray.single().jsonObject.getValue("content").jsonArray
        val image = content[0].jsonObject
        assertEquals("image", image.getValue("type").jsonPrimitive.content)
        val source = image.getValue("source").jsonObject
        assertEquals("image/jpeg", source.getValue("media_type").jsonPrimitive.content)
        assertEquals(Base64.getEncoder().encodeToString(jpeg), source.getValue("data").jsonPrimitive.content)
        val text = content[1].jsonObject.getValue("text").jsonPrimitive.content
        assertTrue("2026-12-31 (Thursday) 21:00" in text, text)
        assertTrue("id t1: Gọi anh Nam vụ hợp đồng" in text, text)

        // The short id goes back to the real one; an id that was never offered is ignored.
        assertEquals(listOf("real-id-1", null, null), reading.lines.map { it.existingId })
        assertEquals(listOf(true, false, false), reading.lines.map { it.checked })
        assertEquals(TODAY.plusDays(15), reading.lines[1].dueDate)
        assertEquals(LocalTime.of(9, 0), reading.lines[1].dueTime)
        assertTrue(reading.lines[1].uncertain)
        // A date or time that is not in the agreed form is dropped.
        assertNull(reading.lines[2].dueDate)
        assertNull(reading.lines[2].dueTime)
        // A proposed time is kept only for an unticked line that names no time of its own.
        assertEquals(
            listOf(null, null, LocalDateTime.of(2027, 1, 1, 17, 30)),
            reading.lines.map { it.suggestedAt },
        )
        assertNull(reading.note)
    }

    @Test
    fun `a reply that failed the schema is asked for once more`() = runBlocking {
        replies += message("schema_enforcement_failed")
        replies += message("end_turn", """{"tasks":[{"title":"Gọi anh Nam","due_date":"2027-01-01","due_time":null,"first_step":"Mở danh bạ"}]}""")
        val drafts = ai.parseNote("mai gọi anh nam", at(10))
        assertEquals(2, seen.size)
        assertEquals("low", seen[0].body.getValue("output_config").jsonObject.getValue("effort").jsonPrimitive.content)
        assertEquals("Gọi anh Nam", drafts.single().title)
        assertEquals(TODAY.plusDays(1), drafts.single().dueDate)
        assertEquals("Mở danh bạ", drafts.single().firstStep)
    }

    @Test
    fun `a note without a time comes back with a proposed reminder time`() = runBlocking {
        replies += message(
            "end_turn",
            """{"tasks":[
              {"title":"Gọi ngân hàng hỏi thẻ","due_date":null,"due_time":null,"suggested_date":"2026-12-31","suggested_time":"15:00","first_step":"Tìm số tổng đài"},
              {"title":"Họp nhóm","due_date":"2027-01-02","due_time":"09:00","suggested_date":"2027-01-02","suggested_time":"08:30","first_step":"Mở lịch"},
              {"title":"Mua sữa","due_date":null,"due_time":null,"suggested_date":"2026-12-31","suggested_time":"08:00","first_step":"Ghi vào danh sách"}
            ]}""",
        )
        val drafts = ai.parseNote("gọi ngân hàng hỏi thẻ, 9h thứ 7 họp nhóm, mua sữa", at(10))
        // Kept for the untimed task; dropped where the note names a time or the moment has passed.
        assertEquals(listOf(LocalDateTime.of(TODAY, LocalTime.of(15, 0)), null, null), drafts.map { it.suggestedAt })
        assertNull(drafts[0].dueDate)
        val item = seen.single().body.getValue("output_config").jsonObject.getValue("format").jsonObject
            .getValue("schema").jsonObject.getValue("properties").jsonObject.getValue("tasks").jsonObject.getValue("items").jsonObject
        assertEquals(
            setOf("title", "due_date", "due_time", "suggested_date", "suggested_time", "first_step"),
            item.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet(),
        )
    }

    @Test
    fun `a time the reader returns without a date still becomes a reminder`() = runBlocking {
        replies += message(
            "end_turn",
            """{"tasks":[{"title":"Gọi anh Nam","due_date":null,"due_time":"14:00","suggested_date":null,"suggested_time":null,"first_step":""}]}""",
        )
        val draft = ai.parseNote("gọi anh nam 14h", at(10)).single()
        assertEquals(TODAY, draft.dueDate)
        assertEquals(LocalTime.of(14, 0), draft.dueTime)
        // An empty first step means none was needed.
        assertNull(draft.firstStep)
    }

    @Test
    fun `two schema failures in a row give up`() {
        replies += message("schema_enforcement_failed")
        replies += message("schema_enforcement_failed")
        val e = assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }
        assertEquals(AiException.Kind.BAD_REPLY, e.kind)
    }

    @Test
    fun `a refusal and a cut-off reply are reported, not parsed`() {
        replies += message("refusal")
        assertEquals(AiException.Kind.REFUSED, assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }.kind)
        replies += message("max_tokens", """{"tasks":[{"title":"Gọi""")
        assertEquals(AiException.Kind.BAD_REPLY, assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }.kind)
    }

    @Test
    fun `unstick reads title and first step`() = runBlocking {
        replies += message("end_turn", """{"title":"Viết dàn ý báo cáo","first_step":"Mở tệp, gõ ba gạch đầu dòng"}""")
        val result = ai.unstick(task("1", "Viết báo cáo quý").copy(firstStep = "Mở tệp báo cáo"), StuckReason.TOO_BIG)
        assertEquals("Viết dàn ý báo cáo", result.title)
        assertEquals("Mở tệp, gõ ba gạch đầu dòng", result.firstStep)
        val text = seen.single().body.getValue("messages").jsonArray.single().jsonObject
            .getValue("content").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content
        assertTrue("Viết báo cáo quý" in text && "too big" in text && "Mở tệp báo cáo" in text, text)
    }

    @Test
    fun `a rejected key is told apart from other errors`() {
        val error = """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""
        replies += Canned(401, error)
        assertEquals(AiException.Kind.BAD_KEY, assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }.kind)
        replies += Canned(402, """{"type":"error","error":{"type":"billing_error","message":"no credit"}}""")
        assertEquals(AiException.Kind.NO_CREDIT, assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }.kind)
        replies += Canned(400, """{"type":"error","error":{"type":"invalid_request_error","message":"bad"}}""")
        assertEquals(AiException.Kind.SERVICE, assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }.kind)
    }

    @Test
    fun `an empty balance reported as a bad request is still told apart`() {
        replies += Canned(400, """{"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low to access the Anthropic API."}}""")
        assertEquals(AiException.Kind.NO_CREDIT, assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }.kind)
    }

    @Test
    fun `a busy service is asked once more, and the reply is streamed`() = runBlocking {
        val overloaded = """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}"""
        replies += Canned(529, overloaded)
        replies += message("end_turn", """{"tasks":[{"title":"Gọi anh Nam","due_date":null,"due_time":null,"first_step":""}]}""")
        assertEquals("Gọi anh Nam", ai.parseNote("gọi anh nam", at(10)).single().title)
        assertEquals(2, seen.size)
        assertEquals("true", seen.last().body.getValue("stream").jsonPrimitive.content)

        // Still busy after that: the person is told, with nothing more sent on their behalf.
        replies += Canned(529, overloaded)
        replies += Canned(529, overloaded)
        assertEquals(AiException.Kind.BUSY, assertFailsWith<AiException> { ai.parseNote("x", at(10)) }.kind)
        assertEquals(4, seen.size)
    }

    @Test
    fun `no connection is a network error`() {
        server.stop(0)
        val e = assertFailsWith<AiException> { runBlocking { ai.parseNote("x", at(10)) } }
        assertEquals(AiException.Kind.NETWORK, e.kind)
    }
}
