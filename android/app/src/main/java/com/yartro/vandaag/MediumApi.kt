package com.yartro.vandaag

import okhttp3.Request
import org.json.JSONObject

/** Praat met dezelfde Azure Functions-API als de 75 Medium-webapp. */
class MediumApi(private val store: Store) {
    private val base get() = store.mediumBaseUrl + "/api"

    private fun req(path: String) = Request.Builder()
        .url(base + path)
        .header("x-auth-token", store.mediumToken)

    fun login(name: String): JSONObject {
        val body = Http.exec(
            Request.Builder().url("$base/login")
                .post(Http.jsonBody(JSONObject().put("name", name))).build()
        )
        return JSONObject(body)
    }

    fun settings(): JSONObject = JSONObject(Http.exec(req("/settings").get().build()))

    fun today(): JSONObject = JSONObject(Http.exec(req("/days/today").get().build()))

    fun patchToday(key: String, value: Boolean): JSONObject = JSONObject(
        Http.exec(req("/days/today").put(Http.jsonBody(JSONObject().put(key, value))).build())
    )

    fun addWater(deltaMl: Int): JSONObject = JSONObject(
        Http.exec(req("/days/today/water").post(Http.jsonBody(JSONObject().put("deltaMl", deltaMl))).build())
    )
}
