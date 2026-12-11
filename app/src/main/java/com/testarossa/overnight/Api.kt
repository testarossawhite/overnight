package com.testarossa.overnight

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Four narrow GETs against our own backend. The CoinGecko key is not in this
 * app, this repo or CI — it lives in server environment variables only.
 *
 * Errors keep the server's human sentence and code: a 429 is a hard stop that
 * is shown, never retried in a loop; a refusal to calibrate is not an error
 * at all and arrives inside a normal verdict.
 */
sealed interface ApiResult {
    data class Ok(val body: String, val json: JSONObject) : ApiResult
    data class Failed(val http: Int?, val code: String?, val sentence: String) : ApiResult
}

object Api {
    private fun get(path: String): ApiResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(Config.baseUrl + path).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Overnight/1.0 (Android)")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.readText().orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            when {
                code in 200..299 && json != null -> ApiResult.Ok(body, json)
                json != null -> ApiResult.Failed(code, json.strOrNull("code"),
                    json.strOrNull("error") ?: "The backend answered $code.")
                else -> ApiResult.Failed(code, null, "The backend answered $code, without an explanation.")
            }
        } catch (e: Exception) {
            ApiResult.Failed(null, "OFFLINE",
                "No answer from the backend. If a verdict is stored on this phone, it is shown with its age — nothing is invented.")
        } finally {
            conn?.disconnect()
        }
    }

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")
    fun check(mint: String) = get("/api/check?mint=${q(mint)}")
    fun examples() = get("/api/examples")
    fun price(pool: String) = get("/api/price?pool=${q(pool)}")
}
