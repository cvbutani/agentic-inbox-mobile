package com.sonicstarsolutions.agentic.inbox.data.network

import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * A 400 (rejected request), 409 (conflict), 422 (failed IMAP sign-in), 429 (rate limited) or 502
 * (the mail provider rejected a request) from the server, or a 403 that carries the server's own
 * JSON error, with its structured `{error, code, details}` body already digested. [message] is
 * phrased for the user, so presentation code can show it as is; [code] is the server's
 * machine-readable error code (e.g. "auth", "connect", "running", "retry").
 *
 * Only these statuses are mapped: others keep their raw Ktor exception because callers inspect
 * them (Cloudflare Access redirects and HTML 403 denials → the connection check).
 */
class ApiException(
    val status: Int,
    message: String,
    /** Per-field validation messages from a Zod 400, keyed by field name. Empty otherwise. */
    val fieldErrors: Map<String, List<String>> = emptyMap(),
    /** Seconds the server asked the client to wait (429 numeric `Retry-After`). */
    val retryAfterSeconds: Int? = null,
    /** Machine-readable error code from the server's `{error, code}` body (e.g. "auth", "running"). */
    val code: String? = null,
    /** Absolute epoch millis parsed from an HTTP-date `Retry-After` header. */
    val retryAfterAtEpochMillis: Long? = null,
) : Exception(message)

private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

// 422 covers IMAP sign-in failures; the rest were mapped before the import endpoints existed.
private val mappedStatuses = setOf(400, 403, 404, 409, 422, 429, 502)

/** Maps [t] to an [ApiException] when it's a [ResponseException] with a mapped status; any other
 * throwable is returned as is. Reads the response body, hence suspending. */
suspend fun mapApiError(t: Throwable): Throwable {
    if (t !is ResponseException) return t
    val status = t.response.status.value
    if (status !in mappedStatuses) return t

    // A body that can't be read or isn't the Worker's JSON just means "no details" — but a
    // cancellation mid-read must keep propagating.
    val body = try {
        lenientJson.parseToJsonElement(t.response.bodyAsText()) as? JsonObject
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    val serverMessage = body?.get("error")?.let { (it as? JsonPrimitive)?.contentOrNull }?.takeIf { it.isNotBlank() }
    val serverCode = body?.get("code")?.let { (it as? JsonPrimitive)?.contentOrNull }?.takeIf { it.isNotBlank() }

    return when (status) {
        400 -> {
            val fieldErrors = body?.fieldErrors().orEmpty()
            // Cross-field rules (e.g. "no attachments when scheduling") arrive as form-level errors.
            val details = body?.formErrors().orEmpty() +
                fieldErrors.entries.map { (field, errors) -> "$field: ${errors.joinToString(", ")}" }
            val message = when {
                serverMessage == null -> "The server rejected the request (400)"
                details.isEmpty() -> serverMessage
                else -> serverMessage + " — " + details.joinToString("; ")
            }
            ApiException(status, message, fieldErrors, code = serverCode)
        }

        // A 403 or 404 without the server's JSON error is a Cloudflare Access denial or a wrong URL
        // (an HTML page): keep it raw so the
        // connection check can describe it.
        403, 404 -> if (serverMessage == null) t else ApiException(status, serverMessage, code = serverCode)

        409 -> ApiException(
            status,
            serverMessage ?: "The request conflicts with existing data (409)",
            code = serverCode,
        )

        422 -> ApiException(
            status,
            serverMessage ?: "The server couldn't process the request (422)",
            code = serverCode,
        )

        502 -> ApiException(
            status,
            serverMessage ?: "The server couldn't complete the request (502)",
            code = serverCode,
        )

        else -> {
            val nowMillis = Clock.System.now().toEpochMilliseconds()
            val retryAfter = parseRetryAfter(t.response.headers[HttpHeaders.RetryAfter], nowMillis)
            val message = serverMessage ?: when {
                retryAfter.seconds != null -> "Too many requests — please try again in ${retryAfter.seconds} seconds"
                retryAfter.atEpochMillis != null -> {
                    val remainingSeconds = ((retryAfter.atEpochMillis - nowMillis + 999) / 1000).coerceAtLeast(0)
                    if (remainingSeconds > 0) {
                        "Too many requests — please try again in $remainingSeconds seconds"
                    } else {
                        "Too many requests — please try again shortly"
                    }
                }
                else -> "Too many requests — please try again shortly"
            }
            ApiException(
                status,
                message,
                retryAfterSeconds = retryAfter.seconds,
                code = serverCode,
                retryAfterAtEpochMillis = retryAfter.atEpochMillis,
            )
        }
    }
}

internal data class RetryAfterInfo(val seconds: Int? = null, val atEpochMillis: Long? = null)

internal fun parseRetryAfter(raw: String?, nowMillis: Long): RetryAfterInfo {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return RetryAfterInfo()
    value.toIntOrNull()?.let { seconds -> return RetryAfterInfo(seconds = seconds.takeIf { it >= 0 }) }
    return RetryAfterInfo(atEpochMillis = parseHttpDate(value, nowMillis))
}

private val IMF_FIXDATE = Regex("""^(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun), (\d{2}) ([A-Z][a-z]{2}) (\d{4}) (\d{2}):(\d{2}):(\d{2}) GMT$""")
private val RFC850_DATE = Regex("""^(?:Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday), (\d{2})-([A-Z][a-z]{2})-(\d{2}) (\d{2}):(\d{2}):(\d{2}) GMT$""")
private val ASCTIME_DATE = Regex("""^(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun) ([A-Z][a-z]{2}) +(\d{1,2}) (\d{2}):(\d{2}):(\d{2}) (\d{4})$""")

private val MONTHS = mapOf(
    "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
    "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
)

/** Parses the three HTTP-date formats RFC 7231 allows in Retry-After. */
private fun parseHttpDate(value: String, nowMillis: Long): Long? {
    IMF_FIXDATE.matchEntire(value)?.let { m ->
        return httpDateMillis(
            year = m.groupValues[3].toInt(),
            month = m.groupValues[2],
            day = m.groupValues[1].toInt(),
            hour = m.groupValues[4].toInt(),
            minute = m.groupValues[5].toInt(),
            second = m.groupValues[6].toInt(),
        )
    }
    RFC850_DATE.matchEntire(value)?.let { m ->
        val twoDigitYear = m.groupValues[3].toInt()
        return httpDateMillis(
            year = expandRfc850Year(twoDigitYear, nowMillis),
            month = m.groupValues[2],
            day = m.groupValues[1].toInt(),
            hour = m.groupValues[4].toInt(),
            minute = m.groupValues[5].toInt(),
            second = m.groupValues[6].toInt(),
        )
    }
    ASCTIME_DATE.matchEntire(value)?.let { m ->
        return httpDateMillis(
            year = m.groupValues[6].toInt(),
            month = m.groupValues[1],
            day = m.groupValues[2].trim().toInt(),
            hour = m.groupValues[3].toInt(),
            minute = m.groupValues[4].toInt(),
            second = m.groupValues[5].toInt(),
        )
    }
    return null
}

/**
 * RFC 7231's two-digit-year expansion for obsolete RFC 850 dates: pick the most recent year with
 * that suffix that is no more than fifty years in the future. In 2026, "94" means 1994 while
 * "70" means 2070, not 1970.
 */
internal fun expandRfc850Year(twoDigitYear: Int, nowMillis: Long): Int {
    val nowYear = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(TimeZone.UTC).year
    val candidate = 2000 + twoDigitYear
    return if (candidate > nowYear + 50) candidate - 100 else candidate
}

private fun httpDateMillis(year: Int, month: String, day: Int, hour: Int, minute: Int, second: Int): Long? {
    val monthNumber = MONTHS[month.lowercase()] ?: return null
    return try {
        LocalDateTime(year, monthNumber, day, hour, minute, second)
            .toInstant(TimeZone.UTC)
            .toEpochMilliseconds()
    } catch (_: Exception) {
        null
    }
}

/** Zod's `error.flatten()` shape: `{"details":{"fieldErrors":{"field":["msg", ...]}}}`. */
private fun JsonObject.fieldErrors(): Map<String, List<String>> {
    val fields = (get("details") as? JsonObject)?.get("fieldErrors") as? JsonObject ?: return emptyMap()
    return fields.mapNotNull { (field, value) ->
        val messages = (value as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        if (messages.isEmpty()) null else field to messages
    }.toMap()
}

/** Zod's `error.flatten()` form-level messages: `{"details":{"formErrors":["msg", ...]}}`. */
private fun JsonObject.formErrors(): List<String> =
    ((get("details") as? JsonObject)?.get("formErrors") as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        .orEmpty()
