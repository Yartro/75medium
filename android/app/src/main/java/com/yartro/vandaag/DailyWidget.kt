package com.yartro.vandaag

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.AlarmClock
import android.text.format.DateUtils
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

private object C {
    val glass = Color(0x6B0E0E12)        // donker glas over de wallpaper
    val glassLine = Color(0x1FFFFFFF)
    val white = Color(0xFFFFFFFF)
    val soft = Color(0xD9FFFFFF)
    val dim = Color(0x99FFFFFF)
    val whatsapp = Color(0xFF25D366)
    val error = Color(0xFFFF8A80)
}

private fun cp(c: Color) = ColorProvider(c)

class DailyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: android.appwidget.AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        RefreshWorker.schedule(context)
        RefreshWorker.runOnce(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        RefreshWorker.cancel(context)
    }
}

class DailyWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // Lezen van de versie zorgt dat Repo.pushWidget() een hertekening triggert.
            currentState<Preferences>()[Repo.VERSION]
            val store = Store(context)
            Content(store)
        }
    }
}

@Composable
private fun Content(store: Store) {
    // Geen achtergrond: de widget zweeft op je wallpaper.
    Column(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 2.dp)) {
        Header(store)
        Spacer(GlanceModifier.height(14.dp))
        SpotifyCard(store.spotify, SpotifyApi(store).isConnected)
        Spacer(GlanceModifier.height(10.dp))
        ChatsCard(store)
    }
}

// ---------------- Klok + weer (RemoteViews, voor tekstschaduw en live TextClock) ----------------

@Composable
private fun Header(store: Store) {
    val context = LocalContext.current
    val w = store.weather
    val rv = RemoteViews(context.packageName, R.layout.header)
    if (w.has("temp")) {
        rv.setTextViewText(R.id.weather_icon, WeatherApi.emoji(w.optInt("code"), w.optBoolean("isDay", true)))
        rv.setTextViewText(R.id.weather_temp, "${w.optDouble("temp").roundToInt()}°")
        val rain = w.optInt("rain")
        rv.setTextViewText(
            R.id.weather_line,
            "${WeatherApi.label(w.optInt("code"))} · ${w.optDouble("min").roundToInt()}°/${w.optDouble("max").roundToInt()}°" +
                if (rain >= 20) " · ☂ $rain%" else ""
        )
    } else {
        rv.setTextViewText(R.id.weather_temp, "–°")
    }
    rv.setTextViewText(R.id.weather_place, store.placeName)
    rv.setOnClickPendingIntent(
        R.id.clock_box,
        PendingIntent.getActivity(
            context, 1, Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    )
    // Tik op het weer = alles verversen.
    Box(modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 6.dp).clickable(actionRunCallback<RefreshAction>())) {
        AndroidRemoteViews(rv, modifier = GlanceModifier.fillMaxWidth())
    }
}

// ---------------- Spotify ----------------

@Composable
private fun SpotifyCard(s: JSONObject, connected: Boolean) {
    val context = LocalContext.current
    val openSpotify: Action = context.packageManager.getLaunchIntentForPackage(ListenerService.SPOTIFY)
        ?.let { actionStartActivity(it) }
        ?: actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com")))

    val backdrop = if (connected) Art.loadBackdrop(context) else null
    val base = GlanceModifier.fillMaxWidth().cornerRadius(26.dp)
    val cardModifier = (if (backdrop != null) base.background(ImageProvider(backdrop), ContentScale.Crop)
                        else base.background(C.glass)).padding(12.dp)

    if (!connected) {
        Box(
            modifier = cardModifier.clickable(actionStartActivity(ComponentName(context, SetupActivity::class.java))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "🎧  Tik om Spotify te koppelen",
                modifier = GlanceModifier.padding(vertical = 22.dp),
                style = TextStyle(color = cp(C.white), fontSize = 15.sp, textAlign = TextAlign.Center)
            )
        }
        return
    }

    val accent = s.optInt("accent", -1).let { if (it == -1) C.white else Color(it) }
    Row(modifier = cardModifier, verticalAlignment = Alignment.CenterVertically) {
        val art = Art.loadCover(context)
        Box(
            modifier = GlanceModifier.size(84.dp).cornerRadius(16.dp).background(C.glassLine).clickable(openSpotify),
            contentAlignment = Alignment.Center
        ) {
            if (art != null && s.optString("title").isNotEmpty()) {
                Image(
                    ImageProvider(art), contentDescription = "Albumhoes",
                    modifier = GlanceModifier.fillMaxSize().cornerRadius(16.dp),
                    contentScale = ContentScale.Crop
                )
            } else {
                Image(
                    ImageProvider(R.drawable.ic_music), contentDescription = null,
                    colorFilter = ColorFilter.tint(cp(C.dim)), modifier = GlanceModifier.size(32.dp)
                )
            }
        }
        Spacer(GlanceModifier.width(14.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            val error = s.optString("error")
            Text(
                s.optString("title").ifEmpty { "Niets aan het spelen" },
                maxLines = 1,
                style = TextStyle(color = cp(C.white), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
            Text(
                error.ifEmpty { s.optString("subtitle") },
                maxLines = 1,
                style = TextStyle(color = cp(if (error.isNotEmpty()) C.error else C.soft), fontSize = 13.sp)
            )
            Spacer(GlanceModifier.height(8.dp))
            val episode = s.optString("type") == "episode"
            val playing = s.optBoolean("isPlaying")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                if (episode) SkipText("−15", "back15") else ControlIcon(R.drawable.ic_prev, "prev", "Vorige")
                Spacer(GlanceModifier.defaultWeight())
                Box(
                    modifier = GlanceModifier.size(46.dp).cornerRadius(23.dp).background(accent)
                        .clickable(spotifyAction(if (playing) "pause" else "play")),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        ImageProvider(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = if (playing) "Pauze" else "Afspelen",
                        colorFilter = ColorFilter.tint(cp(Color(0xFF111111))),
                        modifier = GlanceModifier.size(26.dp)
                    )
                }
                Spacer(GlanceModifier.defaultWeight())
                if (episode) SkipText("+15", "fwd15") else ControlIcon(R.drawable.ic_next, "next", "Volgende")
            }
        }
    }
}

private fun spotifyAction(cmd: String) =
    actionRunCallback<SpotifyAction>(actionParametersOf(SpotifyAction.CMD to cmd))

@Composable
private fun ControlIcon(res: Int, cmd: String, desc: String) {
    Box(
        modifier = GlanceModifier.size(42.dp).cornerRadius(21.dp).clickable(spotifyAction(cmd)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            ImageProvider(res), contentDescription = desc,
            colorFilter = ColorFilter.tint(cp(C.white)), modifier = GlanceModifier.size(28.dp)
        )
    }
}

@Composable
private fun SkipText(label: String, cmd: String) {
    Box(
        modifier = GlanceModifier.size(42.dp).cornerRadius(21.dp).clickable(spotifyAction(cmd)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = TextStyle(color = cp(C.white), fontSize = 15.sp, fontWeight = FontWeight.Bold))
    }
}

// ---------------- WhatsApp ----------------

@Composable
private fun ColumnScope.ChatsCard(store: Store) {
    val context = LocalContext.current
    val openSetup = actionStartActivity(ComponentName(context, SetupActivity::class.java))
    val modifier = GlanceModifier.fillMaxWidth().defaultWeight()
        .background(C.glass).cornerRadius(26.dp).padding(horizontal = 14.dp, vertical = 12.dp)

    if (!ListenerService.isEnabled(context)) {
        Box(modifier = modifier.clickable(openSetup), contentAlignment = Alignment.Center) {
            Text(
                "💬  Tik om WhatsApp-berichten te tonen",
                style = TextStyle(color = cp(C.white), fontSize = 15.sp, textAlign = TextAlign.Center)
            )
        }
        return
    }

    val chats: JSONArray = store.chats
    val unread = (0 until chats.length()).count { chats.getJSONObject(it).optBoolean("unread") }
    val openWhatsApp = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
        ?.let { actionStartActivity(it) } ?: openSetup

    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.fillMaxWidth().clickable(openWhatsApp)
        ) {
            Box(modifier = GlanceModifier.size(8.dp).cornerRadius(4.dp).background(C.whatsapp)) {}
            Spacer(GlanceModifier.width(8.dp))
            Text("WhatsApp", style = TextStyle(color = cp(C.soft), fontSize = 13.sp, fontWeight = FontWeight.Medium))
            Spacer(GlanceModifier.defaultWeight())
            if (unread > 0) {
                Text("$unread nieuw", style = TextStyle(color = cp(C.whatsapp), fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
        }

        if (chats.length() == 0) {
            Spacer(GlanceModifier.height(14.dp))
            Text(
                "Geen nieuwe berichten",
                modifier = GlanceModifier.fillMaxWidth(),
                style = TextStyle(color = cp(C.dim), fontSize = 14.sp, textAlign = TextAlign.Center)
            )
            return@Column
        }

        for (i in 0 until minOf(chats.length(), 3)) {
            Spacer(GlanceModifier.height(10.dp))
            ChatRow(chats.getJSONObject(i), store.showMessageText)
        }
    }
}

@Composable
private fun ChatRow(c: JSONObject, showText: Boolean) {
    val context = LocalContext.current
    val key = c.optString("key")
    val open = Intent(context, OpenChatActivity::class.java)
        .setData(Uri.parse("vandaag://chat/${Uri.encode(key)}")) // uniek per gesprek
        .putExtra(OpenChatActivity.EXTRA_KEY, key)
        .putExtra(OpenChatActivity.EXTRA_PKG, c.optString("pkg", "com.whatsapp"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val unread = c.optBoolean("unread")
    val name = c.optString("name")

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity(open))
    ) {
        val avatar = c.optString("avatar").takeIf { it.isNotEmpty() }?.let { BitmapFactory.decodeFile(it) }
        Box(
            modifier = GlanceModifier.size(38.dp).cornerRadius(19.dp).background(C.glassLine),
            contentAlignment = Alignment.Center
        ) {
            if (avatar != null) {
                Image(
                    ImageProvider(avatar), contentDescription = null,
                    modifier = GlanceModifier.fillMaxSize().cornerRadius(19.dp), contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    name.trim().take(1).uppercase(),
                    style = TextStyle(color = cp(C.white), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    name, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = cp(C.white), fontSize = 14.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium
                    )
                )
                Text(
                    timeLabel(c.optLong("time")),
                    style = TextStyle(color = cp(if (unread) C.whatsapp else C.dim), fontSize = 12.sp)
                )
            }
            val sender = c.optString("sender")
            val count = c.optInt("count", 1)
            val text = when {
                !showText -> if (count > 1) "$count nieuwe berichten" else "Nieuw bericht"
                sender.isNotEmpty() -> "$sender: ${c.optString("text")}"
                else -> c.optString("text")
            }
            Text(
                text, maxLines = 1,
                style = TextStyle(color = cp(if (unread) C.soft else C.dim), fontSize = 13.sp)
            )
        }
    }
}

private fun timeLabel(ms: Long): String {
    if (ms <= 0) return ""
    val nl = Locale("nl", "NL")
    return when {
        DateUtils.isToday(ms) -> SimpleDateFormat("HH:mm", nl).format(ms)
        DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS) -> "gisteren"
        System.currentTimeMillis() - ms < 6 * DateUtils.DAY_IN_MILLIS -> SimpleDateFormat("EEE", nl).format(ms)
        else -> SimpleDateFormat("d MMM", nl).format(ms)
    }
}
