package com.yartro.vandaag

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/** Haalt data op, schrijft snapshots in de Store en ververst de widget. */
object Repo {
    private const val TAG = "Vandaag"
    val VERSION = longPreferencesKey("v")

    /** Laat alle geplaatste widgets opnieuw tekenen met de nieuwste snapshots. */
    suspend fun pushWidget(context: Context) {
        val ids = GlanceAppWidgetManager(context).getGlanceIds(DailyWidget::class.java)
        val now = System.nanoTime()
        for (id in ids) {
            updateAppWidgetState(context, id) { it[VERSION] = now }
            DailyWidget().update(context, id)
        }
    }

    suspend fun refreshAll(context: Context, force: Boolean = false) = coroutineScope {
        val jobs = listOf(
            async { refreshWeather(context, force) },
            async { refreshSpotify(context) },
        )
        jobs.forEach { it.await() }
        pushWidget(context)
    }

    // ---------- Weer ----------

    suspend fun refreshWeather(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val store = Store(context)
        val last = store.weather.optLong("updatedAt")
        if (!force && System.currentTimeMillis() - last < 20 * 60_000) return@withContext
        runCatching { store.weather = WeatherApi.current(store.lat, store.lon) }
            .onFailure { Log.w(TAG, "weer", it) }
    }

    // ---------- Spotify ----------

    suspend fun refreshSpotify(context: Context) = withContext(Dispatchers.IO) {
        val store = Store(context)
        val api = SpotifyApi(store)
        if (!api.isConnected) return@withContext
        runCatching {
            val np = api.nowPlaying()
            if (np == null) {
                // Niets actief: laat de laatste track staan maar als gepauzeerd.
                store.spotify = store.spotify.put("isPlaying", false).put("error", "")
            } else {
                val prev = store.spotify
                val prevArt = prev.optString("artUrl")
                store.spotify = np.put("error", "").put("updatedAt", System.currentTimeMillis())
                    .put("accent", prev.optInt("accent", -1))
                if (np.optString("artUrl") != prevArt || !Art.cover(context).exists()) {
                    downloadArt(context, np.optString("artUrl"))
                }
            }
        }.onFailure {
            Log.w(TAG, "spotify", it)
            store.spotify = store.spotify.put("error", "Spotify onbereikbaar")
        }
    }

    suspend fun spotifyCommand(context: Context, cmd: String) = withContext(Dispatchers.IO) {
        val store = Store(context)
        val api = SpotifyApi(store)
        val snap = store.spotify
        // Optimistische UI voor play/pause.
        when (cmd) {
            "play" -> { store.spotify = snap.put("isPlaying", true); pushWidget(context) }
            "pause" -> { store.spotify = snap.put("isPlaying", false); pushWidget(context) }
        }
        runCatching {
            when (cmd) {
                "play" -> api.play()
                "pause" -> api.pause()
                "next" -> api.next()
                "prev" -> api.previous()
                "back15" -> api.seekTo(snap.optLong("progressMs") - 15_000)
                "fwd15" -> api.seekTo(snap.optLong("progressMs") + 15_000)
            }
        }.onFailure {
            Log.w(TAG, "spotify $cmd", it)
            val msg = when {
                it is SpotifyApi.NoDeviceException -> "Open Spotify eerst"
                it is Http.HttpError && it.code == 403 -> "Premium nodig"
                else -> "Mislukt"
            }
            store.spotify = store.spotify.put("error", msg)
        }
        // Spotify heeft even nodig voordat de nieuwe staat zichtbaar is.
        kotlinx.coroutines.delay(600)
        refreshSpotify(context)
        pushWidget(context)
    }

    // ---------- Album-art ----------

    private fun downloadArt(context: Context, url: String) {
        if (url.isEmpty()) { Art.clear(context); return }
        runCatching {
            Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val bytes = r.body?.bytes() ?: return
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { Art.save(context, it) }
            }
        }.onFailure { Log.w(TAG, "art", it) }
    }
}
