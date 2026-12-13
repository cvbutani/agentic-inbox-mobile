package com.sonicstarsolutions.agentic.inbox.util

import kotlin.test.Test
import kotlin.test.assertEquals

class EmailBodyHtmlTest {

    @Test
    fun `plain text keeps its line breaks`() {
        assertEquals(
            "<div style=\"white-space:pre-wrap\">one<br>two<br><br>three</div>",
            EmailBodyHtml.forDisplay("one\r\ntwo\n\nthree"),
        )
    }

    @Test
    fun `plain text is escaped`() {
        assertEquals(
            "<div style=\"white-space:pre-wrap\">Alice &lt;alice@example.dev&gt; &amp; co</div>",
            EmailBodyHtml.forDisplay("Alice <alice@example.dev> & co"),
        )
    }

    @Test
    fun `html is shown as it is`() {
        assertEquals("<p>Hi</p>\n<p>there</p>", EmailBodyHtml.forDisplay("<p>Hi</p>\n<p>there</p>"))
    }

    @Test
    fun `a blank body stays blank`() {
        assertEquals("", EmailBodyHtml.forDisplay(""))
    }
}
