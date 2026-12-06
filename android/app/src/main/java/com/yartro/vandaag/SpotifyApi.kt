package com.yartro.vandaag

import android.net.Uri
import android.util.Base64
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Spotify Web API met OAuth Authorization Code + PKCE (geen client secret nodig).
 * Besturen van het afspelen vereist Spotify Premium.
 */
class SpotifyApi(private val store: Store) {

    companion object {
        const val REDIRECT_URI = "vandaag://spotify-callback"
        private const val SCOPES =
            "user-read-playback-state user-modify-playback-state user-read-currently-playing"
        private const val API = "https://api.spotify.com/v1"
    }

    val isConnected get() = store.spotifyRefresh.isNotEmpty()

    // ---------- OAuth ----------

    fun buildAuthUri(): Uri {
        val verifier = randomString(64)
        store.pkceVerifier = verifier
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        return Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", store.spotifyClientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SCOPES)
            .build()
    }

    fun exchangeCode(code: String) {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", store.spotifyClientId)
            .add("code_verifier", store.pkceVerifier)
            .build()
        saveTokens(JSONObject(Http.exec(tokenRequest(form))))
    }

    private fun refreshTokens() {
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", store.spotifyRefresh)
            .add("client_id", store.spotifyClientId)
            .build()
        saveTokens(JSONObject(Http.exec(tokenRequest(form))))
    }

    private fun tokenRequest(form: FormBody) =
        Request.Builder().url("https://accounts.spotify.com/api/token").post(form).build()

    private fun saveTokens(o: JSONObject) {
        store.spotifyAccess = o.getString("access_token")
        // Spotify kan bij PKCE-refresh een nieuw refresh token geven; zo niet, houd het oude.
        o.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { store.spotifyRefresh = it }
        store.spotifyExpiresAt = System.currentTimeMillis() + (o.optLong("expires_in", 3600) - 60) * 1000
    }

    fun disconnect() {
        store.spotifyAccess = ""
        store.spotifyRefresh = ""
        store.spotifyExpiresAt = 0
    }

    private fun token(): String {
        if (store.spotifyAccess.isEmpty() || System.currentTimeMillis() > store.spotifyExpiresAt) {
            refreshTokens()
        }
        return store.spotifyAccess
    }

    private fun call(block: Request.Builder.() -> Request.Builder): String {
        fun make() = Request.Builder().header("Authorization", "Bearer ${token()}").block().build()
        return try {
            Http.exec(make())
        } catch (e: Http.HttpError) {
            if (e.code != 401) throw e
            store.spotifyExpiresAt = 0 // token ingetrokken of verlopen: één keer verversen
            Http.exec(make())
        }
    }

    // ---------- Player ----------

    /** Huidige staat als snapshot voor de widget, of null als er niets speelt/geen apparaat actief is. */
    fun nowPlaying(): JSONObject? {
        val body = call { url("$API/me/player?additional_types=episode").get() }
        if (body.isBlank()) return null
        val o = JSONObject(body)
        val item = o.optJSONObject("item") ?: return null
        val type = o.optString("currently_playing_type", item.optString("type", "track"))
        val title = item.optString("name")
        val (subtitle, images) = if (type == "episode") {
            val show = item.optJSONObject("show")
            (show?.optString("name") ?: "") to (item.optJSONArray("images") ?: show?.optJSONArray("images"))
        } else {
            val artists = item.optJSONArray("artists")
            val names = (0 until (artists?.length() ?: 0)).joinToString(", ") {
                artists!!.getJSONObject(it).optString("name")
            }
            names to item.optJSONObject("album")?.optJSONArray("images")
        }
        // Kies de kleinste afbeelding van >= 200px (scheelt geheugen in de widget).
        var artUrl = ""
        if (images != null) {
            var best = Int.MAX_VALUE
            for (i in 0 until images.length()) {
                val img = images.getJSONObject(i)
                val w = img.optInt("width", 300)
                if (w in 200 until best) { best = w; artUrl = img.optString("url") }
            }
            if (artUrl.isEmpty() && images.length() > 0) artUrl = images.getJSONObject(0).optString("url")
        }
        return JSONObject()
            .put("title", title)
            .put("subtitle", subtitle)
            .put("artUrl", artUrl)
            .put("isPlaying", o.optBoolean("is_playing"))
            .put("type", type)
            .put("progressMs", o.optLong("progress_ms"))
            .put("device", o.optJSONObject("device")?.optString("name") ?: "")
    }

    fun play() {
        try {
            call { url("$API/me/player/play").put(Http.emptyBody()) }
        } catch (e: Http.HttpError) {
            if (e.code != 404) throw e
            // Geen actief apparaat: neem deze telefoon (of het eerste beschikbare) over.
            val devices = JSONObject(call { url("$API/me/player/devices").get() }).optJSONArray("devices")
                ?: throw e
            var pick: JSONObject? = null
            for (i in 0 until devices.length()) {
                val d = devices.getJSONObject(i)
                if (pick == null || d.optString("type").equals("Smartphone", true)) pick = d
            }
            val id = pick?.optString("id") ?: throw NoDeviceException()
            call {
                url("$API/me/player").put(
                    Http.jsonBody(JSONObject().put("device_ids", org.json.JSONArray().put(id)).put("play", true))
                )
            }
        }
    }

    fun pause() { call { url("$API/me/player/pause").put(Http.emptyBody()) } }
    fun next() { call { url("$API/me/player/next").post(Http.emptyBody()) } }
    fun previous() { call { url("$API/me/player/previous").post(Http.emptyBody()) } }
    fun seekTo(ms: Long) {
        call { url("$API/me/player/seek?position_ms=${ms.coerceAtLeast(0)}").put(Http.emptyBody()) }
    }

    class NoDeviceException : Exception("Geen Spotify-apparaat actief")

    private fun randomString(len: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val rnd = SecureRandom()
        return (1..len).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }
}
