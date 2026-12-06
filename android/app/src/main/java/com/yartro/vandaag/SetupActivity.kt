package com.yartro.vandaag

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Eenvoudig instellingenscherm: inloggen bij 75 Medium, Spotify koppelen, plaats voor het weer. */
class SetupActivity : Activity() {
    private val scope = MainScope()
    private lateinit var store: Store
    private lateinit var root: LinearLayout

    private lateinit var mediumStatus: TextView
    private lateinit var spotifyStatus: TextView
    private lateinit var spotifyButton: Button
    private lateinit var liveStatus: TextView
    private lateinit var weatherStatus: TextView

    private val board = Color.parseColor("#1C1C1C")
    private val board2 = Color.parseColor("#242424")
    private val flap = Color.parseColor("#EEE7D8")
    private val muted = Color.parseColor("#9C968A")
    private val amber = Color.parseColor("#E8A33D")
    private val amberInk = Color.parseColor("#241A08")
    private val condensed = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        window.statusBarColor = board
        window.navigationBarColor = board

        // Als widget-configuratie gestart: meteen OK, zodat de widget altijd geplaatst wordt.
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }

        buildUi()
        handleRedirect(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRedirect(intent)
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ UI

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(40))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(board); addView(root) })

        root.addView(TextView(this).apply {
            text = "VANDAAG"
            typeface = condensed; textSize = 34f; setTextColor(flap); letterSpacing = 0.06f
        })
        root.addView(label("Eén widget voor klok, weer, Spotify en je 75 Medium-dag."))

        // ---- 75 Medium
        val medium = card("75 MEDIUM")
        val url = input("https://…azurestaticapps.net", store.mediumBaseUrl, InputType.TYPE_TEXT_VARIATION_URI)
        val name = input("Je voornaam", store.mediumName, InputType.TYPE_TEXT_VARIATION_PERSON_NAME)
        medium.addView(label("Adres van de webapp")); medium.addView(url)
        medium.addView(label("Naam")); medium.addView(name)
        mediumStatus = label("")
        medium.addView(button("Inloggen") { loginMedium(url.text.toString(), name.text.toString()) })
        medium.addView(mediumStatus)

        // ---- Spotify
        val sp = card("SPOTIFY")
        sp.addView(label(
            "1. Maak een app op developer.spotify.com/dashboard (kies 'Web API').\n" +
            "2. Zet als Redirect URI: ${SpotifyApi.REDIRECT_URI}\n" +
            "3. Plak hieronder de Client ID en tik op Koppelen.\n" +
            "Afspelen besturen werkt alleen met Spotify Premium."
        ))
        sp.addView(button("Kopieer redirect-URI", primary = false) {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("redirect", SpotifyApi.REDIRECT_URI))
            toast("Gekopieerd")
        })
        val clientId = input("Client ID", store.spotifyClientId, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        sp.addView(clientId)
        spotifyButton = button("Koppel Spotify") { toggleSpotify(clientId.text.toString()) }
        sp.addView(spotifyButton)
        spotifyStatus = label("")
        sp.addView(spotifyStatus)

        sp.addView(label("\nLive updates: laat de widget direct zien wanneer Spotify van nummer wisselt. " +
            "Hiervoor vraagt Android om 'meldingstoegang'. De app leest alleen de media-sessie van Spotify."))
        sp.addView(button("Live updates instellen", primary = false) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        liveStatus = label("")
        sp.addView(liveStatus)

        // ---- Weer
        val w = card("WEER")
        val place = input("Plaats", store.placeName, InputType.TYPE_CLASS_TEXT)
        w.addView(place)
        w.addView(button("Plaats opslaan") { savePlace(place.text.toString()) })
        weatherStatus = label("")
        w.addView(weatherStatus)

        root.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, dp(16)))
        root.addView(button("Klaar") {
            scope.launch { Repo.refreshAll(applicationContext, force = true) }
            finish()
        })
    }

    private fun updateStatuses() {
        if (!::mediumStatus.isInitialized) return
        mediumStatus.text = if (store.mediumToken.isNotEmpty()) "✓ Ingelogd als ${store.mediumName}" else "Niet ingelogd"
        val connected = SpotifyApi(store).isConnected
        spotifyStatus.text = if (connected) "✓ Gekoppeld" else "Niet gekoppeld"
        spotifyButton.text = if (connected) "Ontkoppel Spotify" else "Koppel Spotify"
        liveStatus.text = if (MediaListenerService.isEnabled(this)) "✓ Live updates staan aan" else "Live updates staan uit"
        weatherStatus.text = "Huidige plaats: ${store.placeName}"
    }

    // ------------------------------------------------------------------ acties

    private fun loginMedium(url: String, name: String) {
        if (url.isBlank() || name.isBlank()) { toast("Vul adres en naam in"); return }
        store.mediumBaseUrl = if (url.startsWith("http")) url else "https://$url"
        mediumStatus.text = "Bezig…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val api = MediumApi(store)
                    val r = api.login(name.trim())
                    store.mediumToken = r.getString("token")
                    store.mediumName = r.optString("name", name)
                    store.cupSizeMl = api.settings().optInt("cupSizeMl", 250)
                }
            }
            result.onFailure {
                mediumStatus.text = if (it is Http.HttpError && it.code == 401) "Naam onbekend" else "Mislukt: ${it.message}"
            }.onSuccess {
                updateStatuses()
                Repo.refreshMedium(applicationContext)
                Repo.pushWidget(applicationContext)
            }
        }
    }

    private fun toggleSpotify(clientId: String) {
        val api = SpotifyApi(store)
        if (api.isConnected) {
            api.disconnect(); updateStatuses()
            scope.launch { Repo.pushWidget(applicationContext) }
            return
        }
        if (clientId.isBlank()) { toast("Vul eerst de Client ID in"); return }
        store.spotifyClientId = clientId
        CustomTabsIntent.Builder().build().launchUrl(this, api.buildAuthUri())
    }

    private fun handleRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "vandaag" || data.host != "spotify-callback") return
        val code = data.getQueryParameter("code")
        if (code == null) {
            spotifyStatus.text = "Koppelen geannuleerd (${data.getQueryParameter("error") ?: "onbekend"})"
            return
        }
        spotifyStatus.text = "Bezig met koppelen…"
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { SpotifyApi(store).exchangeCode(code) } }
                .onFailure { spotifyStatus.text = "Mislukt: ${it.message}" }
                .onSuccess {
                    updateStatuses()
                    Repo.refreshSpotify(applicationContext)
                    Repo.pushWidget(applicationContext)
                }
        }
        setIntent(Intent(this, SetupActivity::class.java)) // niet opnieuw verwerken bij rotatie
    }

    private fun savePlace(name: String) {
        if (name.isBlank()) return
        weatherStatus.text = "Zoeken…"
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { WeatherApi.geocode(name.trim()) }.getOrNull() }
            if (r == null) { weatherStatus.text = "Plaats niet gevonden"; return@launch }
            store.placeName = r.first; store.lat = r.second; store.lon = r.third
            updateStatuses()
            Repo.refreshWeather(applicationContext, force = true)
            Repo.pushWidget(applicationContext)
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun card(title: String): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply { setColor(board2); cornerRadius = dp(18).toFloat() }
        }
        c.addView(TextView(this).apply {
            text = title; typeface = condensed; textSize = 15f; setTextColor(amber); letterSpacing = 0.08f
        })
        root.addView(c, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(16) })
        return c
    }

    private fun label(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(muted); setPadding(0, dp(6), 0, dp(2))
    }

    private fun input(hint: String, value: String, type: Int) = EditText(this).apply {
        this.hint = hint; setText(value); setTextColor(flap); setHintTextColor(muted)
        inputType = InputType.TYPE_CLASS_TEXT or type
        isSingleLine = true
    }

    private fun button(t: String, primary: Boolean = true, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; typeface = condensed; textSize = 15f
        setTextColor(if (primary) amberInk else flap)
        background = GradientDrawable().apply {
            setColor(if (primary) amber else Color.parseColor("#3A3D3F")); cornerRadius = dp(12).toFloat()
        }
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(46)).apply { topMargin = dp(10) }
        setOnClickListener { onClick() }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
