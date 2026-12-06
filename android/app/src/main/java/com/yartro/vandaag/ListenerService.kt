package com.yartro.vandaag

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Meldingstoegang. Doet twee dingen:
 *  1. WhatsApp: leest nieuwe berichtmeldingen (afzender, tekst, profielfoto) voor de widget.
 *     Er is geen officiële WhatsApp-API voor persoonlijke chats; dit is wat Android zelf toestaat.
 *  2. Spotify: hoort direct wanneer het nummer wisselt (besturen gaat via de Web API).
 * Alle andere meldingen worden genegeerd. Er wordt niets verstuurd of opgeslagen buiten deze telefoon.
 */
class ListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var controller: MediaController? = null
    private var pendingSpotify: Job? = null
    private var pendingPush: Job? = null
    private var lastTrackKey = ""

    // ------------------------------------------------------------ lifecycle

    override fun onListenerConnected() {
        val msm = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, ListenerService::class.java)
        msm.addOnActiveSessionsChangedListener(sessionsListener, me)
        attach(msm.getActiveSessions(me))
        // Meldingen die er al staan meteen inlezen.
        runCatching { activeNotifications?.forEach { onNotificationPosted(it) } }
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

    // ------------------------------------------------------------ WhatsApp

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in WHATSAPP) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        if (title.equals("WhatsApp", ignoreCase = true)) return // "x nieuwe berichten"-samenvattingen

        val last = style?.messages?.lastOrNull()
        val isGroup = style?.isGroupConversation == true
        val name = (if (isGroup) style?.conversationTitle else null)?.toString() ?: title
        val text = last?.text?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        val sender = if (isGroup) last?.person?.name?.toString() ?: "" else ""
        val time = last?.timestamp ?: sbn.postTime
        val count = style?.messages?.size ?: 1
        val key = n.shortcutId ?: sbn.key

        n.contentIntent?.let { CONTENT_INTENTS[key] = it }

        val avatar = File(filesDir, "avatar_${key.hashCode()}.png")
        (n.getLargeIcon() ?: last?.person?.icon?.toIcon(this))?.let { saveAvatar(it, avatar) }

        val store = Store(this)
        val chats = store.chats
        val updated = JSONArray()
        updated.put(
            JSONObject().put("key", key).put("name", name).put("sender", sender).put("text", text)
                .put("time", time).put("count", count).put("unread", true)
                .put("avatar", if (avatar.exists()) avatar.path else "")
                .put("pkg", sbn.packageName)
        )
        for (i in 0 until chats.length()) {
            val c = chats.getJSONObject(i)
            if (c.optString("key") != key && updated.length() < MAX_CHATS) updated.put(c)
        }
        store.chats = updated
        schedulePush()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName !in WHATSAPP) return
        val key = sbn.notification.shortcutId ?: sbn.key
        // Gelezen (melding weg): laten staan, maar niet meer als ongelezen tonen.
        val store = Store(this)
        val chats = store.chats
        var changed = false
        for (i in 0 until chats.length()) {
            val c = chats.getJSONObject(i)
            if (c.optString("key") == key && c.optBoolean("unread")) { c.put("unread", false); changed = true }
        }
        if (changed) { store.chats = chats; schedulePush() }
    }

    private fun saveAvatar(icon: Icon, file: File) {
        runCatching {
            val d = icon.loadDrawable(this) ?: return
            val bmp = (d as? BitmapDrawable)?.bitmap ?: Bitmap.createBitmap(
                d.intrinsicWidth.coerceAtLeast(1), d.intrinsicHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888
            ).also { b -> Canvas(b).let { d.setBounds(0, 0, it.width, it.height); d.draw(it) } }
            val small = Bitmap.createScaledBitmap(bmp, 96, 96, true)
            file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Bundelt snelle reeksen meldingen tot één hertekening. */
    private fun schedulePush() {
        pendingPush?.cancel()
        pendingPush = scope.launch { delay(300); Repo.pushWidget(this@ListenerService) }
    }

    // ------------------------------------------------------------ Spotify

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { attach(it) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = onMediaChange()
        override fun onPlaybackStateChanged(state: PlaybackState?) = onMediaChange()
        override fun onSessionDestroyed() { controller = null; onMediaChange() }
    }

    private fun attach(sessions: List<MediaController>?) {
        val spotify = sessions?.firstOrNull { it.packageName == SPOTIFY } ?: return
        if (spotify.sessionToken == controller?.sessionToken) return
        controller?.unregisterCallback(callback)
        controller = spotify
        spotify.registerCallback(callback)
        onMediaChange()
    }

    private fun onMediaChange() {
        val c = controller
        val store = Store(this)
        if (c != null && SpotifyApi(store).isConnected) {
            val md = c.metadata
            if (md != null) {
                val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
                val snap = store.spotify
                    .put("isPlaying", c.playbackState?.state == PlaybackState.STATE_PLAYING)
                    .put("error", "")
                c.playbackState?.position?.let { snap.put("progressMs", it) }
                val key = "$title|$artist"
                var art: Bitmap? = null
                if (key != lastTrackKey && title.isNotEmpty()) {
                    lastTrackKey = key
                    snap.put("title", title).put("subtitle", artist)
                    art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                }
                store.spotify = snap
                art?.let { Art.save(this, it) } // na het opslaan: zet ook de nieuwe accentkleur
            }
        }
        // Direct tonen, en kort daarna (gedebounced) de exacte staat via de Web API.
        pendingSpotify?.cancel()
        pendingSpotify = scope.launch {
            Repo.pushWidget(this@ListenerService)
            delay(1500)
            Repo.refreshSpotify(this@ListenerService)
            Repo.pushWidget(this@ListenerService)
        }
    }

    companion object {
        const val SPOTIFY = "com.spotify.music"
        val WHATSAPP = setOf("com.whatsapp", "com.whatsapp.w4b")
        private const val MAX_CHATS = 4

        /** Tik-acties van de WhatsApp-meldingen (alleen in het geheugen; na herstart opent WhatsApp zelf). */
        val CONTENT_INTENTS = ConcurrentHashMap<String, PendingIntent>()

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
            return flat.contains(ComponentName(context, ListenerService::class.java).flattenToString())
        }
    }
}
