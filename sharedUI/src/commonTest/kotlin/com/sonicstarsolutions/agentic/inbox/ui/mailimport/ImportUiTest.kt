package com.sonicstarsolutions.agentic.inbox.ui.mailimport

import com.sonicstarsolutions.agentic.inbox.domain.model.ImportCounts
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportProviders
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSecurity
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportTotals
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder
import com.sonicstarsolutions.agentic.inbox.domain.model.isMicrosoftMailHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportUiTest {

    private val inbox = ProbeFolder("INBOX", "INBOX", 10, "inbox")
    private val junk = ProbeFolder("Junk", "Junk", 5, null)
    private val clients = ProbeFolder("Clients", "Clients", 7, "new:Clients")
    private val nested = ProbeFolder("INBOX/Projects", "INBOX/Projects", 3, "new:Projects")

    // -- provider presets -----------------------------------------------------------------------

    @Test
    fun `provider presets match the backend hosts, ports and security`() {
        val expected = listOf(
            listOf("gmail", "imap.gmail.com", "993", "tls"),
            listOf("icloud", "imap.mail.me.com", "993", "tls"),
            listOf("yahoo", "imap.mail.yahoo.com", "993", "tls"),
            listOf("fastmail", "imap.fastmail.com", "993", "tls"),
            listOf("purelymail", "imap.purelymail.com", "993", "tls"),
            listOf("zoho", "imap.zoho.com", "993", "tls"),
            listOf("other", "", "993", "tls"),
        )
        assertEquals(
            expected,
            ImportProviders.map { listOf(it.id, it.host, it.port.toString(), it.security.wire) },
        )
        assertEquals("Gmail / Google Workspace", ImportProviders.first().label)
        assertEquals("Other (enter manually)", ImportProviders.last().label)
        assertTrue(ImportProviders.first { it.id == "gmail" }.helpUrl != null)
        assertTrue(ImportProviders.first { it.id == "gmail" }.note != null)
        assertNull(ImportProviders.first { it.id == "purelymail" }.note)
    }

    // -- folder mapping -------------------------------------------------------------------------

    @Test
    fun `targetToChoice maps null to skip, new-prefixed to new and system ids to themselves`() {
        assertEquals("skip", targetToChoice(null))
        assertEquals("new", targetToChoice("new:Clients"))
        assertEquals("inbox", targetToChoice("inbox"))
        assertEquals("spam", targetToChoice("spam"))
    }

    @Test
    fun `choiceToTarget turns skip into null and new into a sanitized folder name`() {
        assertNull(choiceToTarget("skip", inbox))
        assertEquals("inbox", choiceToTarget("inbox", inbox))
        assertEquals("archive", choiceToTarget("archive", junk))
        assertEquals("new:Clients", choiceToTarget("new", clients))
        // A folder the server already suggested as a custom folder keeps that suggestion.
        assertEquals("new:Projects", choiceToTarget("new", nested))
        val nestWithoutSuggestion = ProbeFolder("INBOX/Projects", "INBOX/Projects", 3, null)
        assertEquals("new:INBOX / Projects", choiceToTarget("new", nestWithoutSuggestion))
    }

    @Test
    fun `a new folder name is trimmed to 80 characters and falls back to Imported`() {
        val long = ProbeFolder("p", "x".repeat(100), 1, null)
        assertEquals("new:" + "x".repeat(80), choiceToTarget("new", long))
        assertEquals("new:Imported", choiceToTarget("new", ProbeFolder("p", "   ", 1, null)))
    }

    @Test
    fun `targetChoiceLabel explains skip, new and system labels`() {
        assertEquals("Don't import", targetChoiceLabel("skip", null))
        assertEquals("New folder", targetChoiceLabel("new", null))
        assertEquals("New folder: Clients", targetChoiceLabel("new", "new:Clients"))
        assertEquals("Inbox", targetChoiceLabel("inbox", "inbox"))
    }

    @Test
    fun `buildFolderMap starts from server suggestions and honours overrides`() {
        val folders = listOf(inbox, junk, clients)
        val suggested = buildFolderMap(folders, emptyMap())
        assertEquals(mapOf("INBOX" to "inbox", "Junk" to null, "Clients" to "new:Clients"), suggested)

        val overridden = buildFolderMap(folders, mapOf("INBOX" to "archive", "Junk" to "spam", "Clients" to null))
        assertEquals(mapOf("INBOX" to "archive", "Junk" to "spam", "Clients" to null), overridden)
    }

    @Test
    fun `countToImport counts only folders with a non-null target`() {
        val folders = listOf(inbox, junk, clients)
        assertEquals(ImportTotals(2, 17), countToImport(folders, buildFolderMap(folders, emptyMap())))
        assertEquals(ImportTotals(0, 0), countToImport(folders, mapOf("INBOX" to null, "Junk" to null, "Clients" to null)))
    }

    // -- progress helpers -----------------------------------------------------------------------

    private fun status(
        status: ImportJobStatus = ImportJobStatus.RUNNING,
        imported: Int = 0,
        skipped: Int = 0,
        failed: Int = 0,
        total: Int = 0,
        startedAt: String? = null,
    ) = ImportStatus(
        status = status,
        totals = ImportTotals(folders = 1, messages = total),
        counts = ImportCounts(imported, skipped, failed),
        startedAt = startedAt,
    )

    @Test
    fun `processed sums imported, skipped and failed`() {
        assertEquals(9, processed(status(imported = 5, skipped = 3, failed = 1)))
    }

    @Test
    fun `percentDone is unknown without a total, capped at 99 while running and 100 when done`() {
        assertNull(percentDone(status(total = 0, imported = 5)))
        assertEquals(50, percentDone(status(total = 100, imported = 30, skipped = 20)))
        assertEquals(99, percentDone(status(total = 10, imported = 10)))
        assertEquals(100, percentDone(status(status = ImportJobStatus.DONE, total = 0)))
    }

    @Test
    fun `formatDuration rounds to minutes and hours`() {
        assertEquals("under a minute", formatDuration(10_000))
        assertEquals("under a minute", formatDuration(29_000))
        assertEquals("1 min", formatDuration(30_000))
        assertEquals("3 min", formatDuration(180_000))
        assertEquals("1 h", formatDuration(60 * 60_000))
        assertEquals("1 h 30 min", formatDuration(90 * 60_000))
    }

    @Test
    fun `estimateRemaining returns null until enough progress and time have passed`() {
        val startedAt = "2026-01-01T00:00:00Z"
        val start = 1_767_225_600_000L
        val running = status(imported = 30, total = 90, startedAt = startedAt)

        assertEquals(120_000L, estimateRemaining(running, start + 60_000))
        assertNull(estimateRemaining(running, start + 10_000), "too early to guess")
        assertNull(estimateRemaining(status(imported = 5, total = 90, startedAt = startedAt), start + 60_000), "too few processed")
        assertNull(estimateRemaining(status(status = ImportJobStatus.DONE, imported = 30, total = 90, startedAt = startedAt), start + 60_000))
        assertNull(estimateRemaining(status(imported = 30, total = 0, startedAt = startedAt), start + 60_000))
        assertNull(estimateRemaining(status(imported = 30, total = 90, startedAt = null), start + 60_000))
        assertNull(estimateRemaining(status(imported = 30, total = 90, startedAt = "not-a-date"), start + 60_000))
    }

    // -- error mapping --------------------------------------------------------------------------

    @Test
    fun `auth errors suggest an app password for gmail, icloud and yahoo`() {
        for (provider in listOf("gmail", "icloud", "yahoo")) {
            val text = connectionErrorMessage("auth", "The server rejected the username or password.", provider)
            assertTrue(text.contains("app password"), "$provider: $text")
        }
        val other = connectionErrorMessage("auth", "The server rejected the username or password.", "fastmail")
        assertTrue(other.contains("Check the username and password"), other)
        assertFalse(other.contains("app password"), other)
    }

    @Test
    fun `connect errors append the server hint once`() {
        assertEquals(
            "Could not connect to imap.example.com:993. Check the server name and port.",
            connectionErrorMessage("connect", "Could not connect to imap.example.com:993.", "other"),
        )
        assertEquals(
            "Could not connect. Check the server name and port.",
            connectionErrorMessage("connect", null, "other"),
        )
    }

    @Test
    fun `other error codes fall back to the server message or a plain default`() {
        assertEquals("Invalid destination for \"INBOX\"", connectionErrorMessage("folderMap", "Invalid destination for \"INBOX\"", "gmail"))
        assertEquals("Choose a valid destination for every folder.", connectionErrorMessage("folderMap", null, "gmail"))
        assertEquals("An import is already running for this mailbox", connectionErrorMessage("running", "An import is already running for this mailbox", "gmail"))
        assertEquals("An import is already running for this mailbox.", connectionErrorMessage("running", null, "gmail"))
        assertEquals("There are no failed messages to retry", connectionErrorMessage("retry", "There are no failed messages to retry", "gmail"))
        assertEquals("Something went wrong.", connectionErrorMessage(null, null, "gmail"))
        assertEquals("Something went wrong.", connectionErrorMessage(null, "   ", "gmail"))
    }

    @Test
    fun `microsoft hosts are detected case-insensitively`() {
        assertTrue(isMicrosoftMailHost("outlook.office365.com"))
        assertTrue(isMicrosoftMailHost("IMAP-MAIL.OUTLOOK.COM"))
        assertTrue(isMicrosoftMailHost("mail.outlook.com"))
        assertTrue(isMicrosoftMailHost("imap.office365.com"))
        assertTrue(isMicrosoftMailHost("  outlook.office365.com  "))
        assertFalse(isMicrosoftMailHost("imap.gmail.com"))
        assertFalse(isMicrosoftMailHost(""))
    }

    @Test
    fun `formatCount groups thousands`() {
        assertEquals("0", formatCount(0))
        assertEquals("999", formatCount(999))
        assertEquals("1,000", formatCount(1000))
        assertEquals("1,234", formatCount(1234))
        assertEquals("12,345", formatCount(12345))
        assertEquals("1,234,567", formatCount(1_234_567))
    }
}
