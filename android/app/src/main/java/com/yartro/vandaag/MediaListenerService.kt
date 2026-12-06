package com.yartro.vandaag

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Optioneel. Met 'meldingstoegang' aan hoort deze service het direct als Spotify van
 * nummer wisselt of pauzeert, en ververst dan de widget. Zonder deze service ververst de
 * widget Spotify alleen na een tik en elke 15 minuten. Besturen gaat altijd via de Web API.
 */
class MediaListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var controller: MediaController? = null
    private var pending: Job? = null
    private var lastKey = ""

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { attach(it) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = onChange()
        override fun onPlaybackStateChanged(state: PlaybackState?) = onChange()
        override fun onSessionDestroyed() { controller = null; onChange() }
    }

    override fun onListenerConnected() {
        val msm = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, MediaListenerService::class.java)
        msm.addOnActiveSessionsChangedListener(sessionsListener, me)
        attach(msm.getActiveSessions(me))
    }

    override fun onListenerDisconnected() {
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsListener)
        controller?.unregisterCallback(callback)
        controller = null
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun attach(sessions: List<MediaController>?) {
        val spotify = sessions?.firstOrNull { it.packageName == SPOTIFY } ?: return
        if (spotify.sessionToken == controller?.sessionToken) return
        controller?.unregisterCallback(callback)
        controller = spotify
        spotify.registerCallback(callback)
        onChange()
    }

    private fun onChange() {
        val c = controller
        val store = Store(this)
        if (c != null && SpotifyApi(store).isConnected) {
            // Direct tonen wat de media-sessie zegt (sneller dan de API)...
            val md = c.metadata
            val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
            if (md != null) {
                val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
                val key = "$title|$artist"
                val snap = store.spotify.put("isPlaying", playing).put("error", "")
                    .put("progressMs", c.playbackState?.position ?: snap0(store))
                if (key != lastKey && title.isNotEmpty()) {
                    lastKey = key
                    snap.put("title", title).put("subtitle", artist)
                    val art: Bitmap? = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    if (art != null) Repo.saveArt(this, art)
                }
                store.spotify = snap
            }
        }
        // ...en kort daarna (gedebounced) de exacte staat via de Web API.
        pending?.cancel()
        pending = scope.launch {
            Repo.pushWidget(this@MediaListenerService)
            delay(1500)
            Repo.refreshSpotify(this@MediaListenerService)
            Repo.pushWidget(this@MediaListenerService)
        }
    }

    private fun snap0(store: Store) = store.spotify.optLong("progressMs")

    companion object {
        const val SPOTIFY = "com.spotify.music"

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
            return flat.contains(ComponentName(context, MediaListenerService::class.java).flattenToString())
        }
    }
}
