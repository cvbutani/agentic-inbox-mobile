package com.sonicstarsolutions.agentic.inbox.util

import kotlin.test.Test
import kotlin.test.assertEquals

class RichTextEditingTest {

    @Test
    fun `bold wraps a selection and toggles off when applied again`() {
        val first = RichTextEditing.apply(RichTextAction.BOLD, "hello", 0, 5)
        assertEquals("**hello**", first.text)
        assertEquals(2, first.selectionStart)
        assertEquals(7, first.selectionEnd)

        val second = RichTextEditing.apply(RichTextAction.BOLD, first.text, first.selectionStart, first.selectionEnd)
        assertEquals("hello", second.text)
        assertEquals(0, second.selectionStart)
        assertEquals(5, second.selectionEnd)
    }

    @Test
    fun `bold with no selection inserts markers with the cursor between them`() {
        val result = RichTextEditing.apply(RichTextAction.BOLD, "ab", 1, 1)

        assertEquals("a****b", result.text)
        assertEquals(3, result.selectionStart)
        assertEquals(3, result.selectionEnd)
    }

    @Test
    fun `italic wraps the selection in single stars`() {
        val result = RichTextEditing.apply(RichTextAction.ITALIC, "hi there", 3, 8)

        assertEquals("hi *there*", result.text)
        assertEquals(4, result.selectionStart)
        assertEquals(9, result.selectionEnd)
    }

    @Test
    fun `bullet list prefixes every selected line and toggles off again`() {
        val first = RichTextEditing.apply(RichTextAction.BULLET_LIST, "one\ntwo", 0, 7)
        assertEquals("- one\n- two", first.text)

        val second = RichTextEditing.apply(
            RichTextAction.BULLET_LIST,
            first.text,
            first.selectionStart,
            first.selectionEnd,
        )
        assertEquals("one\ntwo", second.text)
    }

    @Test
    fun `quote prefixes the current line`() {
        val result = RichTextEditing.apply(RichTextAction.QUOTE, "hello", 2, 2)

        assertEquals("> hello", result.text)
    }

    @Test
    fun `link wraps selected text and selects the url placeholder`() {
        val result = RichTextEditing.apply(RichTextAction.LINK, "click here", 0, 10)

        assertEquals("[click here](https://)", result.text)
        assertEquals("https://", result.text.substring(result.selectionStart, result.selectionEnd))
    }

    @Test
    fun `link with no selection inserts placeholder text and selects it`() {
        val result = RichTextEditing.apply(RichTextAction.LINK, "", 0, 0)

        assertEquals("[text](https://)", result.text)
        assertEquals("text", result.text.substring(result.selectionStart, result.selectionEnd))
    }

    @Test
    fun `out of range selections are clamped`() {
        val result = RichTextEditing.apply(RichTextAction.BOLD, "hi", 5, 9)

        assertEquals("hi****", result.text)
    }
}
