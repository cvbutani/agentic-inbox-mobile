package com.sonicstarsolutions.agentic.inbox.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.domain.model.SharedFile
import com.sonicstarsolutions.agentic.inbox.domain.model.sharedTextOrNull
import com.sonicstarsolutions.agentic.inbox.navigation.ShareRouter
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeViewModel
import com.sonicstarsolutions.agentic.inbox.ui.compose.mimeTypeForFilename
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.mp.KoinPlatform
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Reads content shared into the app (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`) off the main
 * thread and hands it to [ShareRouter]. Other intents are ignored. Reading runs in Koin's
 * application scope so an activity recreation mid-read doesn't drop the share.
 */
fun openFromShare(context: Context, intent: Intent?) {
    if (intent == null) return
    // Reopening from Recents replays the old intent; that is not a new share.
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
    when (intent.action) {
        Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> Unit
        else -> return
    }
    val appContext = context.applicationContext
    val koin = KoinPlatform.getKoin()
    val scope = koin.get<CoroutineScope>()
    scope.launch {
        val payload = withContext(Dispatchers.IO) { readShare(appContext, intent) }
        koin.get<ShareRouter>().share(payload)
    }
}

/** Reads text and stream URIs out of a share intent, capping every read so a huge file can't OOM. */
internal fun readShare(context: Context, intent: Intent): SharePayload {
    val text = sharedTextOrNull(
        extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
        clipTexts = clipTextItems(intent),
    )
    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()?.takeIf { it.isNotBlank() }
    val errors = mutableListOf<String>()
    val files = mutableListOf<SharedFile>()
    var totalBytes = 0L

    for (uri in sharedUris(intent)) {
        val filename = displayName(context, uri)
        val mimeType = resolveMimeType(context, uri, filename, intent.type)
        val declaredSize = declaredSize(context, uri)

        if (declaredSize != null && declaredSize > ComposeViewModel.MAX_ATTACHMENT_BYTES) {
            errors += "\"$filename\" is larger than 15 MB"
            continue
        }
        if (declaredSize != null && totalBytes + declaredSize > ComposeViewModel.MAX_TOTAL_ATTACHMENT_BYTES) {
            errors += TOTAL_TOO_LARGE
            continue
        }

        when (val result = readBounded(context, uri, ComposeViewModel.MAX_ATTACHMENT_BYTES)) {
            is ReadResult.TooLarge -> errors += "\"$filename\" is larger than 15 MB"
            is ReadResult.Failed -> errors += "Couldn't attach \"$filename\""
            is ReadResult.Ok -> {
                if (totalBytes + result.bytes.size > ComposeViewModel.MAX_TOTAL_ATTACHMENT_BYTES) {
                    errors += TOTAL_TOO_LARGE
                } else {
                    files += SharedFile(filename, mimeType, result.bytes)
                    totalBytes += result.bytes.size
                }
            }
        }
    }

    return SharePayload(
        text = text,
        subject = subject,
        files = files,
        errors = errors.distinct(),
    )
}

private const val TOTAL_TOO_LARGE = "Attachments can't exceed 25 MB in total"

/** Text/HTML carried in ClipData items, used when EXTRA_TEXT is absent. */
private fun clipTextItems(intent: Intent): List<String?> {
    val clip = intent.clipData ?: return emptyList()
    return (0 until clip.itemCount).map { index ->
        val item = clip.getItemAt(index)
        item.text?.toString() ?: item.htmlText
    }
}

/** Every URI the share carries: EXTRA_STREAM (single or list) plus any ClipData items. */
private fun sharedUris(intent: Intent): List<Uri> {
    val uris = mutableListOf<Uri>()
    val streamList = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
    } else {
        null
    }
    if (streamList != null) {
        uris.addAll(streamList)
    } else {
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::add)
    }
    intent.clipData?.let { clip ->
        for (index in 0 until clip.itemCount) {
            clip.getItemAt(index).uri?.let(uris::add)
        }
    }
    return uris.distinctBy { it.toString() }
}

private fun displayName(context: Context, uri: Uri): String {
    val fromProvider = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && !cursor.isNull(index)) cursor.getString(index) else null
        }
    }.getOrNull()
    return fromProvider?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "attachment"
}

private fun resolveMimeType(context: Context, uri: Uri, filename: String, intentType: String?): String {
    val resolved = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    val candidate = listOf(resolved, intentType)
        .firstOrNull { !it.isNullOrBlank() && it != "*/*" }
    val fromFilename = mimeTypeForFilename(filename)
    return when {
        candidate == null -> fromFilename
        candidate == "application/octet-stream" && fromFilename != "application/octet-stream" -> fromFilename
        else -> candidate
    }
}

/** Provider-declared file size, when it knows one; null for unknown-length streams. */
private fun declaredSize(context: Context, uri: Uri): Long? = runCatching {
    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
        descriptor.length.takeIf { it >= 0 }
    }
}.getOrNull()

private sealed interface ReadResult {
    class Ok(val bytes: ByteArray) : ReadResult
    data object TooLarge : ReadResult
    data object Failed : ReadResult
}

/** Reads at most [maxBytes]; the stream is stopped as soon as it exceeds the cap. */
private fun readBounded(context: Context, uri: Uri, maxBytes: Int): ReadResult = try {
    val input: InputStream = context.contentResolver.openInputStream(uri) ?: return ReadResult.Failed
    input.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) return ReadResult.TooLarge
            output.write(buffer, 0, read)
        }
        ReadResult.Ok(output.toByteArray())
    }
} catch (_: Exception) {
    ReadResult.Failed
}
