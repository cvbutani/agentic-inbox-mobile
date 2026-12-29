@file:OptIn(ExperimentalForeignApi::class)

package com.sonicstarsolutions.agentic.inbox.platform

import com.sonicstarsolutions.agentic.inbox.domain.model.ShareLink
import com.sonicstarsolutions.agentic.inbox.domain.model.ShareLinkContent
import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.domain.model.SharedFile
import com.sonicstarsolutions.agentic.inbox.navigation.ShareRouter
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeViewModel
import com.sonicstarsolutions.agentic.inbox.ui.compose.mimeTypeForFilename
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.Koin
import org.koin.mp.KoinPlatform
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.posix.memcpy
import kotlin.time.Clock

/**
 * App Group shared with the Share Extension (see iosApp/ShareExtension). The extension copies
 * files into a per-share session folder under `<container>/share-inbox` and puts each exact path
 * into the `agenticinbox://compose?file=...` URL; the app reads only those explicit paths and
 * removes them afterwards. Without the App Group entitlement the container lookup returns null
 * and only the URL's own text/subject or `file=` paths are used.
 */
private const val APP_GROUP = "group.com.sonicstarsolutions.agentic.inbox"
private const val SHARE_INBOX_DIR = "share-inbox"
private const val PENDING_SHARE_FILE = "pending-share.txt"
private const val TOTAL_TOO_LARGE = "Attachments can't exceed 25 MB in total"

/** A session folder not picked up within this window is an orphan from a failed handoff. */
private const val STALE_SESSION_SECONDS = 24.0 * 60 * 60

/** `onOpenURL` and the pending-file fallback can deliver the same share seconds apart. */
private const val INGEST_DEDUPE_MILLIS = 15_000L

// Only touched on Dispatchers.Main, which both entry points launch on.
private var lastIngest: ShareLinkContent? = null
private var lastIngestAt = 0L

/**
 * Reads an `agenticinbox://compose?...` URL handed to the app (SwiftUI `onOpenURL`), off the
 * main thread, and passes the result to [ShareRouter].
 */
fun ingestShareUrl(rawUrl: String) {
    val koin = KoinPlatform.getKoin()
    koin.get<CoroutineScope>().launch(Dispatchers.Main) {
        val link = ShareLink.parse(rawUrl) ?: return@launch
        ingestParsed(koin, link)
    }
}

/**
 * Fallback handoff for share extensions where `extensionContext.open` is unavailable: the
 * extension also writes the compose URL into the App Group container, and the app checks it
 * whenever it becomes active. Also sweeps session folders orphaned by a failed handoff.
 */
fun ingestPendingShare() {
    val koin = KoinPlatform.getKoin()
    koin.get<CoroutineScope>().launch(Dispatchers.Main) {
        val raw = withContext(Dispatchers.IO) { takePendingUrl() }
        val link = raw?.let { ShareLink.parse(it) }
        if (link != null) ingestParsed(koin, link)
        withContext(Dispatchers.IO) { sweepStaleSessions() }
    }
}

private suspend fun ingestParsed(koin: Koin, link: ShareLinkContent) {
    val now = Clock.System.now().toEpochMilliseconds()
    if (link == lastIngest && now - lastIngestAt < INGEST_DEDUPE_MILLIS) {
        // The same share arrived through both the URL open and the pending-file fallback.
        withContext(Dispatchers.IO) { clearPendingIfMatches(link) }
        return
    }
    lastIngest = link
    lastIngestAt = now
    val payload = withContext(Dispatchers.IO) {
        // The fallback copy has served its purpose once the share is being read.
        clearPendingIfMatches(link)
        readShareLink(link)
    }
    koin.get<ShareRouter>().share(payload)
}

private fun shareInboxPath(manager: NSFileManager): String? {
    val container = manager.containerURLForSecurityApplicationGroupIdentifier(APP_GROUP)?.path ?: return null
    return "${container.trimEnd('/')}/$SHARE_INBOX_DIR"
}

private fun takePendingUrl(): String? {
    val manager = NSFileManager.defaultManager
    val inbox = shareInboxPath(manager) ?: return null
    val path = "$inbox/$PENDING_SHARE_FILE"
    if (!manager.fileExistsAtPath(path)) return null
    val raw = NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)
    // Always consume the file once read attempt: if the extension was killed mid-write or the
    // contents are corrupted, leaving it would retry the same broken URL on every activation.
    manager.removeItemAtPath(path, error = null)
    return raw?.trim()?.takeIf { it.isNotEmpty() }
}

private fun clearPendingIfMatches(link: ShareLinkContent) {
    val manager = NSFileManager.defaultManager
    val inbox = shareInboxPath(manager) ?: return
    val path = "$inbox/$PENDING_SHARE_FILE"
    if (!manager.fileExistsAtPath(path)) return
    val pending = NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)
        ?.let { ShareLink.parse(it) }
    // Also drop a corrupt/unreadable fallback file; keep only a valid different share.
    if (pending == null || pending == link) manager.removeItemAtPath(path, error = null)
}

/** Removes old session folders that no share URL ever claimed (e.g. the extension failed to open). */
private fun sweepStaleSessions() {
    val manager = NSFileManager.defaultManager
    val inbox = shareInboxPath(manager) ?: return
    val entries = manager.contentsOfDirectoryAtPath(inbox, error = null) ?: return
    val cutoff = NSDate().timeIntervalSince1970() - STALE_SESSION_SECONDS
    for (entry in entries) {
        val name = entry as? String ?: continue
        if (name == PENDING_SHARE_FILE) continue
        val path = "$inbox/$name"
        val attributes = manager.attributesOfItemAtPath(path, error = null) ?: continue
        val modified = (attributes[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970() ?: continue
        if (modified < cutoff) manager.removeItemAtPath(path, error = null)
    }
}

/** Reads the shared text and the exact `file=` paths named by the share URL. */
internal fun readShareLink(link: ShareLinkContent): SharePayload {
    val errors = link.failures.mapTo(mutableListOf()) { "Couldn't attach \"$it\"" }
    val files = mutableListOf<SharedFile>()
    val manager = NSFileManager.defaultManager
    var totalBytes = 0L
    val sessionDirs = mutableSetOf<String>()

    for (path in link.files.distinct()) {
        val filename = path.substringAfterLast('/').takeIf { it.isNotBlank() } ?: "attachment"
        // Only files inside the App Group share-inbox are accepted: the custom URL scheme is
        // open to other apps, and it must not be able to pull arbitrary app-private files into
        // a compose draft.
        if (!isManagedSharePath(manager, path)) {
            errors += "Couldn't attach \"$filename\""
            continue
        }
        val result = readBoundedFile(manager, path)
        manager.removeItemAtPath(path, error = null)
        path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let(sessionDirs::add)

        when (result) {
            is FileRead.TooLarge -> errors += "\"$filename\" is larger than 15 MB"
            is FileRead.Failed -> errors += "Couldn't attach \"$filename\""
            is FileRead.Ok -> {
                if (totalBytes + result.bytes.size > ComposeViewModel.MAX_TOTAL_ATTACHMENT_BYTES) {
                    errors += TOTAL_TOO_LARGE
                } else {
                    files += SharedFile(filename, mimeTypeForFilename(filename), result.bytes)
                    totalBytes += result.bytes.size
                }
            }
        }
    }
    // Session folders are unique per share and hold only this URL's files; remove once drained.
    for (directory in sessionDirs) {
        manager.removeItemAtPath(directory, error = null)
    }

    return SharePayload(
        text = link.text?.takeIf { it.isNotBlank() },
        subject = link.subject?.trim()?.takeIf { it.isNotBlank() },
        files = files,
        errors = errors.distinct(),
    )
}

private fun isManagedSharePath(manager: NSFileManager, path: String): Boolean {
    val container = manager.containerURLForSecurityApplicationGroupIdentifier(APP_GROUP)?.path ?: return false
    val root = "${container.trimEnd('/')}/$SHARE_INBOX_DIR/"
    if (!path.startsWith(root)) return false
    val relative = path.removePrefix(root)
    return relative.isNotEmpty() && relative.split('/').none { it == ".." }
}

private sealed interface FileRead {
    class Ok(val bytes: ByteArray) : FileRead
    data object TooLarge : FileRead
    data object Failed : FileRead
}

private fun readBoundedFile(manager: NSFileManager, path: String): FileRead {
    if (!manager.fileExistsAtPath(path)) return FileRead.Failed
    val attributes = manager.attributesOfItemAtPath(path, error = null)
    // Refuse anything whose size cannot be checked up front: reading first and checking the
    // length afterwards would pull an arbitrarily large file into memory and risk an OOM.
    val declaredSize = (attributes?.get(NSFileSize) as? NSNumber)?.longLongValue ?: return FileRead.Failed
    if (declaredSize < 0) return FileRead.Failed
    if (declaredSize > ComposeViewModel.MAX_ATTACHMENT_BYTES) return FileRead.TooLarge
    val data = NSData.dataWithContentsOfFile(path) ?: return FileRead.Failed
    if (data.length.toLong() > ComposeViewModel.MAX_ATTACHMENT_BYTES) return FileRead.TooLarge
    return FileRead.Ok(data.toByteArray())
}

private fun NSData.toByteArray(): ByteArray {
    // Callers check the 15 MB cap before calling; the Long conversion keeps that check honest
    // and this conversion cannot overflow.
    val size = length.toLong().toInt()
    if (size == 0) return ByteArray(0)
    val result = ByteArray(size)
    result.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return result
}
