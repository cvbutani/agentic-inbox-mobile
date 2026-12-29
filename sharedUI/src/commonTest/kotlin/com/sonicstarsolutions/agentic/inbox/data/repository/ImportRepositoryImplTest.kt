package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.network.AgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.data.network.createAgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.data.network.dto.ImapConnectionDto
import com.sonicstarsolutions.agentic.inbox.data.network.dto.RetryFailedImportDto
import com.sonicstarsolutions.agentic.inbox.data.network.dto.StartImapImportDto
import com.sonicstarsolutions.agentic.inbox.domain.model.ImapConnection
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportCounts
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportFailure
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportRetry
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSecurity
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSource
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportTotals
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult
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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportRepositoryImplTest {

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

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

    private fun bodyJson(engine: MockEngine) =
        Json.parseToJsonElement((engine.requestHistory.single().body as TextContent).text).jsonObject

    private val connection = ImapConnection(
        host = "imap.gmail.com",
        port = 993,
        security = ImportSecurity.TLS,
        username = "me@gmail.com",
        password = "app-password-123",
    )

    private val statusJson = """
        {
          "status":"running",
          "source":{"host":"imap.gmail.com","port":993,"security":"tls","username":"me@gmail.com"},
          "startedBy":"teammate@example.com",
          "currentFolder":"INBOX",
          "totals":{"folders":2,"messages":10},
          "folderIndex":1,
          "counts":{"imported":5,"skipped":2,"failed":1},
          "failures":[{"folder":"INBOX","path":"INBOX","uid":42,"uidValidity":9001,"reason":"Message too large"}],
          "failureCount":3,
          "error":null,
          "retry":{"attempt":2,"nextAttemptAt":"2026-01-01T00:05:00.000Z"},
          "startedAt":"2026-01-01T00:00:00.000Z",
          "updatedAt":"2026-01-01T00:00:01.000Z",
          "finishedAt":null
        }
    """.trimIndent()

    @Test
    fun `testConnection posts the connection and maps the probe result`() = runTest {
        val engine = MockEngine {
            respond(
                content = """
                    {
                      "folders":[
                        {"path":"INBOX","name":"INBOX","messages":3,"suggested":"inbox"},
                        {"path":"Junk","name":"Junk","messages":4,"suggested":null},
                        {"path":"Clients","name":"Clients","messages":5,"suggested":"new:Clients"}
                      ],
                      "totalMessages":3
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = json,
            )
        }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val result = repository.testConnection("mb1", connection)

        assertEquals(
            ProbeResult(
                folders = listOf(
                    ProbeFolder("INBOX", "INBOX", 3, "inbox"),
                    ProbeFolder("Junk", "Junk", 4, null),
                    ProbeFolder("Clients", "Clients", 5, "new:Clients"),
                ),
                totalMessages = 3,
            ),
            result.getOrThrow(),
        )
        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/v1/mailboxes/mb1/import/imap/test", request.url.encodedPath)
        val sent = bodyJson(engine)
        assertEquals("imap.gmail.com", sent["host"]!!.jsonPrimitive.content)
        assertEquals("993", sent["port"]!!.jsonPrimitive.content)
        assertEquals("tls", sent["security"]!!.jsonPrimitive.content)
        assertEquals("me@gmail.com", sent["username"]!!.jsonPrimitive.content)
        assertEquals("app-password-123", sent["password"]!!.jsonPrimitive.content)
    }

    @Test
    fun `startImport posts folderMap with null skip targets and maps the status`() = runTest {
        val engine = MockEngine {
            respond(content = statusJson, status = HttpStatusCode.Accepted, headers = json)
        }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val result = repository.startImport(
            mailboxId = "mb1",
            connection = connection,
            folderMap = mapOf("INBOX" to "inbox", "Junk" to null, "Clients" to "new:Clients"),
        )

        assertEquals(
            ImportStatus(
                status = ImportJobStatus.RUNNING,
                source = ImportSource("imap.gmail.com", 993, ImportSecurity.TLS, "me@gmail.com"),
                startedBy = "teammate@example.com",
                currentFolder = "INBOX",
                totals = ImportTotals(2, 10),
                folderIndex = 1,
                counts = ImportCounts(imported = 5, skipped = 2, failed = 1),
                failures = listOf(ImportFailure("INBOX", "INBOX", 42, 9001L, "Message too large")),
                failureCount = 3,
                error = null,
                retry = ImportRetry(2, "2026-01-01T00:05:00.000Z"),
                startedAt = "2026-01-01T00:00:00.000Z",
                updatedAt = "2026-01-01T00:00:01.000Z",
                finishedAt = null,
            ),
            result.getOrThrow(),
        )
        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/v1/mailboxes/mb1/import/imap/start", request.url.encodedPath)
        val sent = bodyJson(engine)
        val map = sent["folderMap"]!!.jsonObject
        assertEquals("inbox", map["INBOX"]!!.jsonPrimitive.content)
        assertTrue(map.containsKey("Junk"))
        assertEquals("null", map["Junk"].toString())
        assertEquals("new:Clients", map["Clients"]!!.jsonPrimitive.content)
        assertEquals("tls", sent["security"]!!.jsonPrimitive.content)
    }

    @Test
    fun `getStatus GETs the status endpoint and maps every field`() = runTest {
        val body = statusJson.replace(
            "\"error\":null",
            "\"error\":\"Connection dropped\"",
        ).replace(
            "\"status\":\"running\"",
            "\"status\":\"error\"",
        ).replace(
            "\"retry\":{\"attempt\":2,\"nextAttemptAt\":\"2026-01-01T00:05:00.000Z\"}",
            "\"retry\":null",
        ).replace("\"finishedAt\":null", "\"finishedAt\":\"2026-01-01T00:06:00.000Z\"")
        val engine = MockEngine { respond(content = body, status = HttpStatusCode.OK, headers = json) }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val status = repository.getStatus("mb1").getOrThrow()

        assertEquals(ImportJobStatus.ERROR, status.status)
        assertEquals("Connection dropped", status.error)
        assertNull(status.retry)
        assertEquals("2026-01-01T00:06:00.000Z", status.finishedAt)
        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/api/v1/mailboxes/mb1/import/imap/status", request.url.encodedPath)
    }

    @Test
    fun `an idle status with no source parses with defaults`() = runTest {
        val engine = MockEngine {
            respond(
                content = """
                    {"status":"idle","source":null,"startedBy":null,"currentFolder":null,
                     "totals":{"folders":0,"messages":0},"folderIndex":0,
                     "counts":{"imported":0,"skipped":0,"failed":0},"failures":[],
                     "failureCount":0,"error":null,"retry":null,
                     "startedAt":null,"updatedAt":null,"finishedAt":null}
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = json,
            )
        }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val status = repository.getStatus("mb1").getOrThrow()

        assertEquals(ImportStatus(), status)
    }

    @Test
    fun `cancel and dismiss POST to their endpoints`() = runTest {
        var call = 0
        val engine = MockEngine {
            call++
            val body = if (call == 1) statusJson.replace("\"status\":\"running\"", "\"status\":\"canceled\"")
            else statusJson.replace("\"status\":\"running\"", "\"status\":\"done\"")
            respond(content = body, status = HttpStatusCode.OK, headers = json)
        }
        val repository = ImportRepositoryImpl(apiFor(engine))

        assertEquals(ImportJobStatus.CANCELED, repository.cancelImport("mb1").getOrThrow().status)
        assertEquals(ImportJobStatus.DONE, repository.dismissFailures("mb1").getOrThrow().status)

        assertEquals(2, engine.requestHistory.size)
        assertEquals(HttpMethod.Post, engine.requestHistory[0].method)
        assertEquals("/api/v1/mailboxes/mb1/import/imap/cancel", engine.requestHistory[0].url.encodedPath)
        assertEquals(HttpMethod.Post, engine.requestHistory[1].method)
        assertEquals("/api/v1/mailboxes/mb1/import/imap/dismiss-failures", engine.requestHistory[1].url.encodedPath)
    }

    @Test
    fun `retryFailed posts only the password`() = runTest {
        val engine = MockEngine { respond(content = statusJson, status = HttpStatusCode.Accepted, headers = json) }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val result = repository.retryFailed("mb1", "again")

        assertTrue(result.isSuccess)
        val request = engine.requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/v1/mailboxes/mb1/import/imap/retry-failed", request.url.encodedPath)
        val sent = bodyJson(engine)
        assertEquals(setOf("password"), sent.keys)
        assertEquals("again", sent["password"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a 409 already-running start becomes an ApiException carrying the code`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"error":"An import is already running for this mailbox","code":"running"}""",
                status = HttpStatusCode.Conflict,
                headers = json,
            )
        }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val failure = repository.startImport("mb1", connection, emptyMap()).exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(409, failure.status)
        assertEquals("running", failure.code)
        assertEquals("An import is already running for this mailbox", failure.message)
    }

    @Test
    fun `a 422 auth failure from testConnection keeps the server message and code`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"error":"The server rejected the username or password.","code":"auth"}""",
                status = HttpStatusCode.UnprocessableEntity,
                headers = json,
            )
        }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val failure = repository.testConnection("mb1", connection).exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(422, failure.status)
        assertEquals("auth", failure.code)
        assertEquals("The server rejected the username or password.", failure.message)
    }

    @Test
    fun `a 400 host or folderMap failure keeps the server message and code`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"error":"Invalid destination for \"INBOX\"","code":"folderMap"}""",
                status = HttpStatusCode.BadRequest,
                headers = json,
            )
        }
        val repository = ImportRepositoryImpl(apiFor(engine))

        val failure = repository.startImport("mb1", connection, mapOf("INBOX" to "draft")).exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals(400, failure.status)
        assertEquals("folderMap", failure.code)
        assertEquals("Invalid destination for \"INBOX\"", failure.message)
    }

    @Test
    fun `password DTOs redact the password in toString`() {
        val text = listOf(
            ImapConnectionDto("imap.gmail.com", 993, "tls", "me@gmail.com", "secret-pw").toString(),
            StartImapImportDto("imap.gmail.com", 993, "tls", "me@gmail.com", "secret-pw", emptyMap()).toString(),
            RetryFailedImportDto("secret-pw").toString(),
            connection.toString(),
        )
        for (line in text) {
            assertFalse(line.contains("secret-pw"), line)
            assertFalse(line.contains("app-password-123"), line)
            assertTrue(line.contains("***"), line)
        }
    }
}
