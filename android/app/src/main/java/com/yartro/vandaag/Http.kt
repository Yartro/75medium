package com.yartro.vandaag

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    class HttpError(val code: Int, body: String) : Exception("HTTP $code: ${body.take(200)}")

    fun jsonBody(o: JSONObject) = o.toString().toRequestBody(JSON)
    fun emptyBody() = ByteArray(0).toRequestBody(null)

    /** Voert een request uit; geeft de body terug (of "" bij 204), gooit HttpError bij een fout. */
    fun exec(req: Request): String {
        client.newCall(req).execute().use { r ->
            val body = r.body?.string() ?: ""
            if (!r.isSuccessful) throw HttpError(r.code, body)
            return body
        }
    }
}
