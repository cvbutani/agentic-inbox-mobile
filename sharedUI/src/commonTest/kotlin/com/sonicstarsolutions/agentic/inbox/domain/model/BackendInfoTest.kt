package com.sonicstarsolutions.agentic.inbox.domain.model

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.backend_repo_link
import agentic_inbox.sharedui.generated.resources.backend_requirement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackendInfoTest {

    @Test
    fun `repository link is the fork's https url without a trailing slash`() {
        assertEquals("https://github.com/SonicStar-Solutions/agentic-inbox", BackendInfo.REPO_URL)
        assertFalse(BackendInfo.REPO_URL.endsWith("/"))
    }

    @Test
    fun `user-facing copy lives in compose resources`() {
        assertTrue(Res.string.backend_requirement != Res.string.backend_repo_link)
    }
}
