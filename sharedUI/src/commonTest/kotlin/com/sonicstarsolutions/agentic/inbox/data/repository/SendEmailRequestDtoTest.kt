package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeEmailRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SendEmailRequestDtoTest {

    private fun request(body: String, htmlBody: String? = null) = ComposeEmailRequest(
        fromEmail = "me@example.dev",
        fromName = "Me",
        to = listOf("a@example.dev"),
        cc = emptyList(),
        bcc = emptyList(),
        subject = "Hi",
        body = body,
        htmlBody = htmlBody,
    )

    @Test
    fun `a message goes out as html with line breaks alongside the plain text`() {
        val dto = request("one\ntwo").toDto()

        assertEquals("one\ntwo", dto.text)
        assertEquals("<div style=\"white-space:pre-wrap\">one<br>two</div>", dto.html)
    }

    @Test
    fun `an empty body still carries content the server accepts`() {
        val dto = request("").toDto()

        assertTrue(!dto.html.isNullOrEmpty())
    }

    @Test
    fun `a body that is already html is sent as written`() {
        val dto = request("Hi", htmlBody = "<p><b>Hi</b></p>").toDto()

        assertEquals("<p><b>Hi</b></p>", dto.html)
        assertEquals("Hi", dto.text)
    }
}
