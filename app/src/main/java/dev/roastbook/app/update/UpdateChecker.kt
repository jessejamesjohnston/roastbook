package dev.roastbook.app.update

import android.util.Log
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** What a check for a newer release found. */
sealed interface UpdateCheckResult {
    /** [version] (without its `v`) is newer than the installed one. */
    data class Available(val version: String) : UpdateCheckResult
    /** The latest release is the installed version or older. */
    data object UpToDate : UpdateCheckResult
    /** The repository has no published release yet (GitHub answers 404). */
    data object NoRelease : UpdateCheckResult
    /** No connection, or GitHub could not be reached. */
    data object Offline : UpdateCheckResult
    /** GitHub answered, but not with a release we can read (rate limit, server error, odd tag). */
    data object Failed : UpdateCheckResult
}

/**
 * Asks GitHub's public API for the latest Roastbook release and compares it with the installed
 * version. One unauthenticated GET; the request carries no cookies, no account, no device or app
 * version, only a fixed User-Agent (GitHub refuses requests without one). It follows no redirect.
 * Connecting and each read time out after 15 seconds, a deadline of [TOTAL_SECONDS] from the start
 * is checked between reads of the answer's body, and at most [MAX_ANSWER_BYTES] of it is read;
 * there is no hard total (a single read can still take up to its 15 seconds). Nothing is
 * downloaded: when there is a newer version, the person opens [RELEASES_PAGE] from "View release".
 */
@Singleton
class UpdateChecker @Inject constructor() {
    /** The API host; tests point it at a local server. */
    var apiBase: String = "https://api.github.com"

    /**
     * The deadline from the start, checked between reads of the answer's body (connecting and each
     * read have their own 15-second limits; there is no hard total); tests shorten it.
     */
    var totalSeconds: Long = TOTAL_SECONDS
    private val http = client()
    private val json = Json { ignoreUnknownKeys = true }

    private fun client() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        // The one address is fixed; an answer that points elsewhere is not followed.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /**
     * Compares the latest published release with [installedVersion]. Never throws: no connection
     * (or a connection that goes silent) is [UpdateCheckResult.Offline]; an answer still arriving
     * at the time limit, and anything else that goes wrong, an Error included, is
     * [UpdateCheckResult.Failed]: GitHub was reached and did not answer with a release.
     */
    suspend fun check(installedVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(totalSeconds)
        val request = Request.Builder()
            .url("${apiBase.trimEnd('/')}/repos/$REPO/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        try {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> UpdateCheckResult.NoRelease
                    !response.isSuccessful -> {
                        Log.w(TAG, "GitHub answered HTTP ${response.code}")
                        UpdateCheckResult.Failed
                    }
                    else -> {
                        val body = response.body?.byteStream()?.let { readBounded(it, deadline) } ?: return@use UpdateCheckResult.Failed
                        val tag = runCatching { json.parseToJsonElement(body).jsonObject["tag_name"]?.jsonPrimitive?.content }.getOrNull()
                        when (AppVersion.isNewer(tag, installedVersion)) {
                            true -> UpdateCheckResult.Available(AppVersion.display(tag!!))
                            false -> UpdateCheckResult.UpToDate
                            null -> UpdateCheckResult.Failed
                        }
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "GitHub couldn't be reached", e)
            UpdateCheckResult.Offline
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // An Error too (out of memory on an odd answer): a failed check, never the end of the app or the job.
            Log.w(TAG, "The update check failed", e)
            UpdateCheckResult.Failed
        }
    }

    /**
     * The body as text, or null when it is larger than [MAX_ANSWER_BYTES] or still arriving at
     * [deadline] (a failed check: GitHub didn't answer with a release).
     */
    private fun readBounded(stream: InputStream, deadline: Long): String? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            if (System.currentTimeMillis() > deadline) {
                Log.w(TAG, "GitHub's answer took too long")
                return null
            }
            val n = stream.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_ANSWER_BYTES) {
                Log.w(TAG, "GitHub's answer was larger than a release")
                return null
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        /** The public repository releases are published from. */
        const val REPO = "jessejamesjohnston/roastbook"
        /** Where a person reads about and downloads the newest release. Built here, never taken from a response. */
        const val RELEASES_PAGE = "https://github.com/$REPO/releases/latest"
        const val USER_AGENT = "Roastbook"
        /** The most of an answer read; the real one is a few kilobytes. */
        const val MAX_ANSWER_BYTES = 64 * 1024
        /** The deadline checked between body reads, beyond the connect and per-read timeouts. */
        const val TOTAL_SECONDS = 30L
        private const val TAG = "UpdateCheck"
    }
}
