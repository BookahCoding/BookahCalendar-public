package dev.bookah.calendar.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Sign-in on Nextcloud's own page in the browser (Login Flow v2). The app never sees the real password: Nextcloud makes it an app password of
 * its own, which can be taken back there (Settings, Security).
 */
class LoginFlow(private val http: OkHttpClient, private val pollMs: Long = 2_000, private val giveUpMs: Long = 20 * 60_000L) {
    @Serializable private data class Start(val poll: Poll, val login: String)
    @Serializable private data class Poll(val token: String, val endpoint: String)
    @Serializable private data class Done(val loginName: String, val appPassword: String)

    /** [page] is opened in the browser. The token stays in here and is never shown or logged. */
    class Started internal constructor(val page: String, internal val server: String, internal val token: String, internal val endpoint: String) {
        override fun toString() = "Started"
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** [server] is a clean address from [normalizeServerAddress]. Throws [CalDavException] when there is no Nextcloud there, IOException when it cannot be reached. */
    suspend fun start(server: String): Started = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$server/index.php/login/v2").header("User-Agent", Http.USER_AGENT).post(ByteArray(0).toRequestBody()).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw CalDavException(resp.code, "No sign-in page")
            val s = runCatching { json.decodeFromString(Start.serializer(), resp.body.string()) }.getOrElse { throw CalDavException(0, "Not a Nextcloud") }
            // both addresses come from the server: they must be as safe as the one that was typed, or the token would travel in the open
            if (!safe(s.login, server) || !safe(s.poll.endpoint, server)) throw CalDavException(0, "Unsafe sign-in address")
            Started(s.login, server, s.poll.token, s.poll.endpoint)
        }
    }

    /** Waits until the sign-in was allowed in the browser; null when nobody did within 20 minutes. Cancel the coroutine to stop waiting. */
    suspend fun await(s: Started): Session? {
        val end = System.nanoTime() + giveUpMs * 1_000_000L
        while (System.nanoTime() < end) {
            val done = withContext(Dispatchers.IO) {
                val req = Request.Builder().url(s.endpoint).header("User-Agent", Http.USER_AGENT).post(FormBody.Builder().add("token", s.token).build()).build()
                try {
                    // 404 = not allowed yet
                    http.newCall(req).execute().use { r -> if (r.isSuccessful) runCatching { json.decodeFromString(Done.serializer(), r.body.string()) }.getOrNull() else null }
                } catch (e: IOException) {
                    null      // the connection often pauses while the browser is in front
                }
            }
            if (done != null) return Session(s.server, done.loginName, done.appPassword)
            delay(pollMs)
        }
        return null
    }

    private fun safe(address: String, server: String): Boolean {
        val u: HttpUrl = address.toHttpUrlOrNull() ?: return false
        return u.isHttps || u.scheme == server.toHttpUrlOrNull()?.scheme
    }
}
