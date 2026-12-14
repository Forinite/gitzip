package com.example.gitzip

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** GitHub OAuth device flow: no redirect URI and no client secret needed. */
object GitHubAuth {
    data class DeviceCode(
        val deviceCode: String, val userCode: String,
        val verificationUri: String, val interval: Int, val expiresIn: Int
    )
    data class User(val login: String, val id: Long, val name: String?)

    private fun request(url: String, params: Map<String, String>? = null, bearer: String? = null): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/json")
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
            if (params != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                val body = params.entries.joinToString("&") {
                    URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
                }
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            return JSONObject(stream.bufferedReader().readText())
        } finally {
            conn.disconnect()
        }
    }

    suspend fun requestCode(): DeviceCode = withContext(Dispatchers.IO) {
        check(GITHUB_CLIENT_ID.isNotBlank()) { "Set GITHUB_CLIENT_ID in Config.kt first" }
        val r = request(
            "https://github.com/login/device/code",
            mapOf("client_id" to GITHUB_CLIENT_ID, "scope" to GITHUB_SCOPES)
        )
        if (r.has("error")) error(r.optString("error_description", r.getString("error")))
        DeviceCode(
            r.getString("device_code"), r.getString("user_code"),
            r.getString("verification_uri"), r.optInt("interval", 5), r.optInt("expires_in", 900)
        )
    }

    /** Polls until the user approves in the browser. Cancel the coroutine to stop. */
    suspend fun awaitToken(dc: DeviceCode): String = withContext(Dispatchers.IO) {
        var interval = dc.interval
        val deadline = System.currentTimeMillis() + dc.expiresIn * 1000L
        while (System.currentTimeMillis() < deadline) {
            delay(interval * 1000L)
            val r = request(
                "https://github.com/login/oauth/access_token",
                mapOf(
                    "client_id" to GITHUB_CLIENT_ID,
                    "device_code" to dc.deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"
                )
            )
            val token = r.optString("access_token")
            if (token.isNotEmpty()) return@withContext token
            when (r.optString("error")) {
                "authorization_pending" -> {}
                "slow_down" -> interval = r.optInt("interval", interval + 5)
                "expired_token" -> error("Code expired. Please try again.")
                "access_denied" -> error("Sign-in was cancelled on GitHub.")
                else -> error(r.optString("error_description", "Sign-in failed"))
            }
        }
        error("Code expired. Please try again.")
    }

    suspend fun fetchUser(token: String): User = withContext(Dispatchers.IO) {
        val r = request("https://api.github.com/user", bearer = token)
        User(r.getString("login"), r.getLong("id"), r.optString("name").takeIf { it.isNotBlank() && it != "null" })
    }
}
