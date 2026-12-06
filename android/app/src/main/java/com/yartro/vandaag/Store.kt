package com.yartro.vandaag

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Alle instellingen en de laatst bekende widget-data, in één SharedPreferences-bestand. */
class Store(context: Context) {
    private val p: SharedPreferences =
        context.applicationContext.getSharedPreferences("vandaag", Context.MODE_PRIVATE)

    // --- 75 Medium ---
    var mediumBaseUrl: String
        get() = p.getString("mediumBaseUrl", "") ?: ""
        set(v) = p.edit().putString("mediumBaseUrl", v.trim().trimEnd('/')).apply()
    var mediumToken: String
        get() = p.getString("mediumToken", "") ?: ""
        set(v) = p.edit().putString("mediumToken", v).apply()
    var mediumName: String
        get() = p.getString("mediumName", "") ?: ""
        set(v) = p.edit().putString("mediumName", v).apply()
    var cupSizeMl: Int
        get() = p.getInt("cupSizeMl", 250)
        set(v) = p.edit().putInt("cupSizeMl", v).apply()

    // --- Spotify ---
    var spotifyClientId: String
        get() = p.getString("spotifyClientId", "") ?: ""
        set(v) = p.edit().putString("spotifyClientId", v.trim()).apply()
    var spotifyAccess: String
        get() = p.getString("spotifyAccess", "") ?: ""
        set(v) = p.edit().putString("spotifyAccess", v).apply()
    var spotifyRefresh: String
        get() = p.getString("spotifyRefresh", "") ?: ""
        set(v) = p.edit().putString("spotifyRefresh", v).apply()
    var spotifyExpiresAt: Long
        get() = p.getLong("spotifyExpiresAt", 0)
        set(v) = p.edit().putLong("spotifyExpiresAt", v).apply()
    var pkceVerifier: String
        get() = p.getString("pkceVerifier", "") ?: ""
        set(v) = p.edit().putString("pkceVerifier", v).apply()

    // --- Weer ---
    var placeName: String
        get() = p.getString("placeName", "Den Hout") ?: "Den Hout"
        set(v) = p.edit().putString("placeName", v).apply()
    var lat: Double
        get() = p.getFloat("lat", 51.6533f).toDouble()
        set(v) = p.edit().putFloat("lat", v.toFloat()).apply()
    var lon: Double
        get() = p.getFloat("lon", 4.8172f).toDouble()
        set(v) = p.edit().putFloat("lon", v.toFloat()).apply()

    // --- Snapshots (JSON) die de widget tekent ---
    var weather: JSONObject
        get() = json("weather")
        set(v) = p.edit().putString("weather", v.toString()).apply()
    var medium: JSONObject
        get() = json("medium")
        set(v) = p.edit().putString("medium", v.toString()).apply()
    var spotify: JSONObject
        get() = json("spotify")
        set(v) = p.edit().putString("spotify", v.toString()).apply()

    private fun json(key: String): JSONObject =
        runCatching { JSONObject(p.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
}
