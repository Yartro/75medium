package com.yartro.vandaag

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

/** Open-Meteo: gratis, geen API-key. */
object WeatherApi {
    fun current(lat: Double, lon: Double): JSONObject {
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", lat.toString())
            .addQueryParameter("longitude", lon.toString())
            .addQueryParameter("current", "temperature_2m,weather_code,is_day")
            .addQueryParameter("daily", "temperature_2m_max,temperature_2m_min,precipitation_probability_max")
            .addQueryParameter("forecast_days", "1")
            .addQueryParameter("timezone", "auto")
            .build()
        val o = JSONObject(Http.exec(Request.Builder().url(url).build()))
        val cur = o.getJSONObject("current")
        val daily = o.getJSONObject("daily")
        return JSONObject()
            .put("temp", cur.getDouble("temperature_2m"))
            .put("code", cur.getInt("weather_code"))
            .put("isDay", cur.optInt("is_day", 1) == 1)
            .put("max", daily.getJSONArray("temperature_2m_max").optDouble(0))
            .put("min", daily.getJSONArray("temperature_2m_min").optDouble(0))
            .put("rain", daily.getJSONArray("precipitation_probability_max").optInt(0))
            .put("updatedAt", System.currentTimeMillis())
    }

    /** Plaatsnaam -> (naam, lat, lon). */
    fun geocode(name: String): Triple<String, Double, Double>? {
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", name)
            .addQueryParameter("count", "1")
            .addQueryParameter("language", "nl")
            .build()
        val o = JSONObject(Http.exec(Request.Builder().url(url).build()))
        val r = o.optJSONArray("results")?.optJSONObject(0) ?: return null
        return Triple(r.getString("name"), r.getDouble("latitude"), r.getDouble("longitude"))
    }

    fun emoji(code: Int, isDay: Boolean): String = when (code) {
        0 -> if (isDay) "☀️" else "🌙"
        1, 2 -> if (isDay) "⛅" else "☁️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }

    fun label(code: Int): String = when (code) {
        0 -> "Helder"
        1 -> "Licht bewolkt"
        2 -> "Half bewolkt"
        3 -> "Bewolkt"
        45, 48 -> "Mist"
        in 51..57 -> "Motregen"
        in 61..67 -> "Regen"
        in 71..77 -> "Sneeuw"
        in 80..82 -> "Buien"
        85, 86 -> "Sneeuwbuien"
        in 95..99 -> "Onweer"
        else -> ""
    }
}
