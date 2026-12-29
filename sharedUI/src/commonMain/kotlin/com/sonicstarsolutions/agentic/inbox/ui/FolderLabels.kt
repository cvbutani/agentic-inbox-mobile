package com.sonicstarsolutions.agentic.inbox.ui

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.folder_archive
import agentic_inbox.sharedui.generated.resources.folder_drafts
import agentic_inbox.sharedui.generated.resources.folder_inbox
import agentic_inbox.sharedui.generated.resources.folder_sent
import agentic_inbox.sharedui.generated.resources.folder_spam
import agentic_inbox.sharedui.generated.resources.folder_trash
import androidx.compose.runtime.Composable
import com.sonicstarsolutions.agentic.inbox.domain.model.Folder
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import org.jetbrains.compose.resources.StringResource

/** Resource for a system folder's display name, or null for a custom folder. */
fun systemFolderNameResource(id: String): StringResource? = when (id) {
    SystemFolders.INBOX -> Res.string.folder_inbox
    SystemFolders.DRAFT -> Res.string.folder_drafts
    SystemFolders.SENT -> Res.string.folder_sent
    SystemFolders.ARCHIVE -> Res.string.folder_archive
    SystemFolders.SPAM -> Res.string.folder_spam
    SystemFolders.TRASH -> Res.string.folder_trash
    else -> null
}

/** System folder names are localised at display time; custom folder names are user content. */
@Composable
fun folderDisplayName(folder: Folder): String {
    if (folder.isSystem) {
        val resource = systemFolderNameResource(folder.id)
        if (resource != null) return safeStringResource(resource)
    }
    return folder.name
}

/** ViewModel-side equivalent: holds the resource key until a composable resolves it. */
fun folderNameMessage(folderId: String, folderName: String): UiMessage {
    val resource = systemFolderNameResource(folderId)
    return if (resource != null) UiMessage.Resource(resource) else UiMessage.Text(folderName)
}
