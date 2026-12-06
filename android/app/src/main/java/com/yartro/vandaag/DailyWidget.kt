package com.yartro.vandaag

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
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
import androidx.glance.appwidget.LinearProgressIndicator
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
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import org.json.JSONObject
import kotlin.math.roundToInt

// Kleuren uit client/DESIGN.md (split-flap board).
private object C {
    val board = Color(0xF21C1C1C)
    val board2 = Color(0xFF242424)
    val board3 = Color(0xFF2B2B2B)
    val steel = Color(0xFF3A3D3F)
    val flap = Color(0xFFEEE7D8)
    val flapInk = Color(0xFF1A1A18)
    val amber = Color(0xFFE8A33D)
    val amberInk = Color(0xFF241A08)
    val brick = Color(0xFFB5533F)
    val muted = Color(0xFF9C968A)
}

private fun cp(c: Color) = ColorProvider(c)
private val Condensed = FontFamily("sans-serif-condensed")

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
            Content(store.weather, store.spotify, store.medium, store)
        }
    }
}

@Composable
private fun Content(weather: JSONObject, spotify: JSONObject, medium: JSONObject, store: Store) {
    Column(
        modifier = GlanceModifier.fillMaxSize().background(C.board).cornerRadius(28.dp).padding(14.dp)
    ) {
        Header(weather, store)
        Spacer(GlanceModifier.height(10.dp))
        SpotifyCard(spotify, SpotifyApi(store).isConnected)
        Spacer(GlanceModifier.height(10.dp))
        MediumCard(medium, store)
    }
}

// ---------------- Klok + weer ----------------

@Composable
private fun Header(weather: JSONObject, store: Store) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = GlanceModifier.defaultWeight()
                .clickable(actionStartActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)))
        ) {
            AndroidRemoteViews(RemoteViews(context.packageName, R.layout.clock))
        }
        Column(
            horizontalAlignment = Alignment.End,
            modifier = GlanceModifier.clickable(actionRunCallback<RefreshAction>())
        ) {
            if (weather.has("temp")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        WeatherApi.emoji(weather.optInt("code"), weather.optBoolean("isDay", true)),
                        style = TextStyle(fontSize = 26.sp)
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        "${weather.optDouble("temp").roundToInt()}°",
                        style = TextStyle(
                            color = cp(C.flap), fontSize = 34.sp,
                            fontWeight = FontWeight.Bold, fontFamily = Condensed
                        )
                    )
                }
                Text(
                    "${weather.optDouble("min").roundToInt()}° / ${weather.optDouble("max").roundToInt()}°" +
                        (if (weather.optInt("rain") > 0) "  ☂ ${weather.optInt("rain")}%" else ""),
                    style = TextStyle(color = cp(C.muted), fontSize = 12.sp, fontFamily = Condensed)
                )
                Text(
                    store.placeName.uppercase(),
                    style = TextStyle(color = cp(C.muted), fontSize = 11.sp, fontFamily = Condensed)
                )
            } else {
                Text("— °", style = TextStyle(color = cp(C.muted), fontSize = 30.sp, fontFamily = Condensed))
            }
        }
    }
}

// ---------------- Spotify ----------------

@Composable
private fun SpotifyCard(s: JSONObject, connected: Boolean) {
    val context = LocalContext.current
    val openSpotify: Action = context.packageManager.getLaunchIntentForPackage("com.spotify.music")
        ?.let { actionStartActivity(it) }
        ?: actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com")))

    Row(
        modifier = GlanceModifier.fillMaxWidth().background(C.board2).cornerRadius(20.dp).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!connected) {
            Text(
                "🎧  Tik om Spotify te koppelen",
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 18.dp)
                    .clickable(actionStartActivity(ComponentName(context, SetupActivity::class.java))),
                style = TextStyle(color = cp(C.flap), fontSize = 15.sp, textAlign = TextAlign.Center)
            )
            return@Row
        }

        val art = Repo.loadArt(context)
        Box(
            modifier = GlanceModifier.size(76.dp).cornerRadius(14.dp).background(C.steel)
                .clickable(openSpotify),
            contentAlignment = Alignment.Center
        ) {
            if (art != null && s.optString("title").isNotEmpty()) {
                Image(
                    ImageProvider(art), contentDescription = "Albumhoes",
                    modifier = GlanceModifier.fillMaxSize().cornerRadius(14.dp),
                    contentScale = ContentScale.Crop
                )
            } else {
                Image(
                    ImageProvider(R.drawable.ic_music), contentDescription = null,
                    colorFilter = ColorFilter.tint(cp(C.muted)), modifier = GlanceModifier.size(30.dp)
                )
            }
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            val error = s.optString("error")
            Text(
                s.optString("title").ifEmpty { "Niets aan het spelen" },
                maxLines = 1,
                style = TextStyle(color = cp(C.flap), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            )
            Text(
                error.ifEmpty { s.optString("subtitle") },
                maxLines = 1,
                style = TextStyle(color = cp(if (error.isNotEmpty()) C.brick else C.muted), fontSize = 12.sp)
            )
            Spacer(GlanceModifier.height(6.dp))
            val episode = s.optString("type") == "episode"
            val playing = s.optBoolean("isPlaying")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                if (episode) SkipText("−15", "back15") else ControlIcon(R.drawable.ic_prev, "prev", "Vorige")
                Spacer(GlanceModifier.defaultWeight())
                Box(
                    modifier = GlanceModifier.size(42.dp).cornerRadius(21.dp).background(C.amber)
                        .clickable(spotifyAction(if (playing) "pause" else "play")),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        ImageProvider(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = if (playing) "Pauze" else "Afspelen",
                        colorFilter = ColorFilter.tint(cp(C.amberInk)),
                        modifier = GlanceModifier.size(24.dp)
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
        modifier = GlanceModifier.size(40.dp).cornerRadius(20.dp).clickable(spotifyAction(cmd)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            ImageProvider(res), contentDescription = desc,
            colorFilter = ColorFilter.tint(cp(C.flap)), modifier = GlanceModifier.size(26.dp)
        )
    }
}

@Composable
private fun SkipText(label: String, cmd: String) {
    Box(
        modifier = GlanceModifier.size(40.dp).cornerRadius(20.dp).clickable(spotifyAction(cmd)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = TextStyle(color = cp(C.flap), fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Condensed)
        )
    }
}

// ---------------- 75 Medium ----------------

private data class Task(val key: String, val emoji: String, val labelKey: String)

private val TASKS = listOf(
    Task("waterMl", "💧", "water"),
    Task("workoutDone", "🏋️", "workout"),
    Task("readingOrPodcastDone", "📖", "reading"),
    Task("dietDone", "🥗", "diet"),
    Task("meditateDone", "🧘", "meditate"),
    Task("noAlcoholDone", "🚫", "noAlcohol"),
)

@Composable
private fun androidx.glance.layout.ColumnScope.MediumCard(m: JSONObject, store: Store) {
    val context = LocalContext.current
    val cardModifier = GlanceModifier.fillMaxWidth().defaultWeight()
        .background(C.board2).cornerRadius(20.dp).padding(12.dp)

    if (store.mediumToken.isEmpty() || !m.has("log")) {
        Box(
            modifier = cardModifier.clickable(actionStartActivity(ComponentName(context, SetupActivity::class.java))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (store.mediumToken.isEmpty()) "75 MEDIUM  ·  tik om in te loggen" else "75 MEDIUM  ·  laden…",
                style = TextStyle(color = cp(C.flap), fontSize = 15.sp, fontFamily = Condensed)
            )
        }
        return
    }

    val log = m.getJSONObject("log")
    val ch = m.optJSONObject("challenge") ?: JSONObject()
    val waterGoal = m.optInt("waterGoalMl", 2500).coerceAtLeast(1)
    val waterMl = log.optInt("waterMl")
    val waterDone = waterMl >= waterGoal
    val coveredByYesterday = m.optBoolean("workoutCoveredByYesterday")
    fun isDone(t: Task): Boolean = when (t.key) {
        "waterMl" -> waterDone
        "workoutDone" -> log.optBoolean("workoutDone") || coveredByYesterday
        "dietDone" -> log.optBoolean("dietDone") || log.optBoolean("dietCheatUsed")
        else -> log.optBoolean(t.key)
    }
    val doneCount = TASKS.count { isDone(it) }
    val openApp = actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(store.mediumBaseUrl)))

    Column(modifier = cardModifier) {
        // Kop: DAG [23] / 75   ·   status
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.fillMaxWidth().clickable(openApp)
        ) {
            Text("DAG", style = TextStyle(color = cp(C.muted), fontSize = 13.sp, fontFamily = Condensed))
            Spacer(GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier.background(C.flap).cornerRadius(6.dp).padding(horizontal = 8.dp, vertical = 1.dp)
            ) {
                Text(
                    ch.optInt("dayNumber").takeIf { !ch.isNull("dayNumber") }?.toString() ?: "–",
                    style = TextStyle(color = cp(C.flapInk), fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = Condensed)
                )
            }
            Text(
                " / ${ch.optInt("totalRequiredDays", 75)}",
                style = TextStyle(color = cp(C.muted), fontSize = 16.sp, fontFamily = Condensed)
            )
            Spacer(GlanceModifier.defaultWeight())
            val err = m.optString("error")
            val (statusText, statusColor) = when {
                err.isNotEmpty() -> err to C.brick
                m.optBoolean("achieved") -> "✓ DAG GEHAALD" to C.amber
                else -> "$doneCount/6 GEDAAN" to C.muted
            }
            Text(statusText, style = TextStyle(color = cp(statusColor), fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Condensed))
        }

        Spacer(GlanceModifier.height(10.dp))

        // Zes taak-flaps
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            TASKS.forEachIndexed { i, t ->
                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                val done = isDone(t)
                val action = if (t.key == "waterMl") actionRunCallback<AddWaterAction>()
                else actionRunCallback<ToggleTaskAction>(actionParametersOf(ToggleTaskAction.KEY to t.key))
                Box(
                    modifier = GlanceModifier.defaultWeight().height(44.dp)
                        .background(if (done) C.amber else C.board3).cornerRadius(10.dp)
                        .clickable(action),
                    contentAlignment = Alignment.Center
                ) {
                    Text(t.emoji, style = TextStyle(fontSize = 20.sp, textAlign = TextAlign.Center))
                }
            }
        }

        Spacer(GlanceModifier.height(10.dp))

        // Water
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.fillMaxWidth()
        ) {
            LinearProgressIndicator(
                progress = (waterMl.toFloat() / waterGoal).coerceIn(0f, 1f),
                modifier = GlanceModifier.defaultWeight().height(8.dp).cornerRadius(4.dp),
                color = cp(C.amber),
                backgroundColor = cp(C.steel)
            )
            Spacer(GlanceModifier.width(10.dp))
            Text(
                "${liters(waterMl)} / ${liters(waterGoal)} L",
                style = TextStyle(color = cp(C.flap), fontSize = 13.sp, fontFamily = Condensed)
            )
            Spacer(GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier.background(C.steel).cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clickable(actionRunCallback<AddWaterAction>()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "+ GLAS",
                    style = TextStyle(color = cp(C.flap), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Condensed)
                )
            }
        }
    }
}

private fun liters(ml: Int): String = String.format(java.util.Locale("nl", "NL"), "%.1f", ml / 1000.0)
