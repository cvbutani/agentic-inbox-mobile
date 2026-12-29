package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.network.AgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.data.network.createAgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeAttachment
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import de.jensklingenberg.ktorfit.Ktorfit
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DraftSyncRepositoryImplTest {

    private fun apiFor(engine: MockEngine): AgenticInboxApi {
        val client = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = false })
            }
            defaultRequest { contentType(ContentType.Application.Json) }
        }
        return Ktorfit.Builder()
            .baseUrl("https://my-worker.example.dev", checkUrl = false)
            .httpClient(client)
            .build()
            .createAgenticInboxApi()
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun draft(
        id: String = "d1",
        mode: String = "NEW",
        serverSynced: Boolean = false,
        originalEmailId: String? = null,
        threadId: String? = null,
    ) = Draft(
        id = id,
        mailboxId = "mb1",
        to = "bob@example.dev",
        cc = " carol@example.dev ",
        subject = "Hello",
        body = "Body text",
        mode = mode,
        originalEmailId = originalEmailId,
        threadId = threadId,
        updatedAt = 5L,
        serverSynced = serverSynced,
        pendingSync = true,
    )

    private fun bodyJson(engine: MockEngine) =
        Json.parseToJsonElement((engine.requestHistory.single().body as TextContent).text).jsonObject

    @Test
    fun `creating a draft posts it with the local id as draft_id`() = runTest {
        val engine = MockEngine {
            respond("""{"id":"d1","status":"draft","subject":"Hello","recipient":"bob@example.dev","date":"2026-12-01T00:00:00Z"}""", HttpStatusCode.Created, json)
        }

        val result = DraftSyncRepositoryImpl(apiFor(engine)).create("mb1", draft())

        assertTrue(result.isSuccess)
        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/v1/mailboxes/mb1/drafts", request.url.encodedPath)
        val body = bodyJson(engine)
        assertEquals("d1", body["draft_id"]!!.jsonPrimitive.content)
        assertEquals("bob@example.dev", body["to"]!!.jsonPrimitive.content)
        assertEquals("carol@example.dev", body["cc"]!!.jsonPrimitive.content)
        assertEquals("Hello", body["subject"]!!.jsonPrimitive.content)
        assertEquals("Body text", body["body"]!!.jsonPrimitive.content)
        assertFalse("in_reply_to" in body)
        assertFalse("thread_id" in body)
    }

    @Test
    fun `updating a draft puts it to its own path without draft_id`() = runTest {
        val engine = MockEngine {
            respond("""{"id":"d1","status":"draft","subject":"Hello","recipient":"bob@example.dev","date":"2026-12-01T00:00:00Z"}""", HttpStatusCode.OK, json)
        }

        val result = DraftSyncRepositoryImpl(apiFor(engine)).update("mb1", draft(serverSynced = true))

        assertTrue(result.isSuccess)
        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/api/v1/mailboxes/mb1/drafts/d1", request.url.encodedPath)
        assertFalse("draft_id" in bodyJson(engine))
    }

    @Test
    fun `updating a draft deleted on the server recreates it through the idempotent POST`() = runTest {
        val engine = MockEngine { request ->
            when (request.method) {
                HttpMethod.Put -> respond("""{"error":"Draft not found"}""", HttpStatusCode.NotFound, json)
                else -> respond(
                    """{"id":"d1","status":"draft","subject":"Hello","recipient":"bob@example.dev","date":"2026-12-01T00:00:00Z"}""",
                    HttpStatusCode.Created,
                    json,
                )
            }
        }

        val result = DraftSyncRepositoryImpl(apiFor(engine)).update("mb1", draft(serverSynced = true))

        assertTrue(result.isSuccess)
        assertEquals(listOf(HttpMethod.Put, HttpMethod.Post), engine.requestHistory.map { it.method })
        val create = engine.requestHistory.last()
        assertEquals("/api/v1/mailboxes/mb1/drafts", create.url.encodedPath)
        val body = Json.parseToJsonElement((create.body as TextContent).text).jsonObject
        assertEquals("d1", body["draft_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a bare 404 on update also recreates the deleted draft`() = runTest {
        val engine = MockEngine { request ->
            when (request.method) {
                HttpMethod.Put -> respond("Not Found", HttpStatusCode.NotFound)
                else -> respond(
                    """{"id":"d1","status":"draft","subject":"Hello","recipient":"bob@example.dev","date":"2026-12-01T00:00:00Z"}""",
                    HttpStatusCode.Created,
                    json,
                )
            }
        }

        val result = DraftSyncRepositoryImpl(apiFor(engine)).update("mb1", draft(serverSynced = true))

        assertTrue(result.isSuccess)
        assertEquals(listOf(HttpMethod.Put, HttpMethod.Post), engine.requestHistory.map { it.method })
    }

    @Test
    fun `reply drafts keep in_reply_to and thread_id but forward drafts do not`() = runTest {
        val replyEngine = MockEngine {
            respond("""{"id":"d1","status":"draft","subject":"Re: Hello","recipient":"bob@example.dev","date":"2026-12-01T00:00:00Z"}""", HttpStatusCode.Created, json)
        }
        DraftSyncRepositoryImpl(apiFor(replyEngine)).create(
            "mb1",
            draft(mode = "REPLY", originalEmailId = "e1", threadId = "t1"),
        )
        val replyBody = bodyJson(replyEngine)
        assertEquals("e1", replyBody["in_reply_to"]!!.jsonPrimitive.content)
        assertEquals("t1", replyBody["thread_id"]!!.jsonPrimitive.content)

        val forwardEngine = MockEngine {
            respond("""{"id":"d2","status":"draft","subject":"Fwd: Hello","recipient":"bob@example.dev","date":"2026-12-01T00:00:00Z"}""", HttpStatusCode.Created, json)
        }
        DraftSyncRepositoryImpl(apiFor(forwardEngine)).create(
            "mb1",
            draft(id = "d2", mode = "FORWARD", originalEmailId = "e1", threadId = "t1"),
        )
        val forwardBody = bodyJson(forwardEngine)
        assertFalse("in_reply_to" in forwardBody)
        assertFalse("thread_id" in forwardBody)
    }

    @Test
    fun `an edited server draft updates the same draft id`() = runTest {
        val engine = MockEngine {
            respond("""{"id":"agent-draft","status":"draft","subject":"Re: Hello","recipient":"bob@example.dev","date":"2026-12-01T00:00:00Z"}""", HttpStatusCode.OK, json)
        }

        val result = DraftSyncRepositoryImpl(apiFor(engine)).update(
            "mb1",
            draft(id = "agent-draft", mode = "EDIT_DRAFT", serverSynced = true, originalEmailId = "orig1", threadId = "t1"),
        )

        assertTrue(result.isSuccess)
        val request = engine.requestHistory.single()
        assertEquals("/api/v1/mailboxes/mb1/drafts/agent-draft", request.url.encodedPath)
        val body = bodyJson(engine)
        assertEquals("orig1", body["in_reply_to"]!!.jsonPrimitive.content)
        assertEquals("t1", body["thread_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `drafts with attachments stay pending instead of syncing a lossy text-only copy`() = runTest {
        val engine = MockEngine { respond("", HttpStatusCode.NoContent) }
        val withFile = draft().copy(
            attachments = listOf(ComposeAttachment("notes.txt", "text/plain", "hello".encodeToByteArray())),
        )
        val repository = DraftSyncRepositoryImpl(apiFor(engine))

        val create = repository.create("mb1", withFile)
        val update = repository.update("mb1", withFile.copy(id = "d1", serverSynced = true))

        assertTrue(create.isFailure)
        assertTrue(update.isFailure)
        assertTrue(engine.requestHistory.isEmpty(), "no text-only draft may be pushed when files are attached")
    }

    @Test
    fun `deleting a draft deletes its email row`() = runTest {
        val engine = MockEngine { respond("", HttpStatusCode.NoContent) }

        val result = DraftSyncRepositoryImpl(apiFor(engine)).delete("mb1", "d1")

        assertTrue(result.isSuccess)
        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertEquals("/api/v1/mailboxes/mb1/emails/d1", request.url.encodedPath)
    }

    @Test
    fun `a conflict comes back as the server's message`() = runTest {
        val engine = MockEngine {
            respond("""{"error":"That id belongs to a message that is not a draft"}""", HttpStatusCode.Conflict, json)
        }

        val failure = DraftSyncRepositoryImpl(apiFor(engine))
            .update("mb1", draft(id = "e1", serverSynced = true)).exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(409, failure.status)
        assertEquals("That id belongs to a message that is not a draft", failure.message)
    }
}
