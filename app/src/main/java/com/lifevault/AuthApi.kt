package com.lifevault

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ApiResult(val success: Boolean, val message: String, val token: String? = null, val httpCode: Int? = null)

object AuthApi {
    private const val BASE_URL = "https://vsultapi.ncc-pcoy.org.ng"

    suspend fun register(email: String, password: String): ApiResult =
        request("/auth/register", "POST", JSONObject().put("email", email).put("password", password))

    suspend fun login(email: String, password: String): ApiResult =
        request("/auth/login", "POST", JSONObject().put("email", email).put("password", password), expectToken = true)

    suspend fun profile(token: String): ApiResult =
        request("/auth/me", "GET", null, token)

    suspend fun logout(token: String): ApiResult =
        request("/auth/logout", "POST", JSONObject(), token)

    suspend fun changeEmail(token: String, currentPassword: String, newEmail: String): ApiResult =
        request("/auth/change-email", "POST", JSONObject().put("current_password", currentPassword).put("new_email", newEmail), token)

    suspend fun changePassword(token: String, currentPassword: String, newPassword: String): ApiResult =
        request("/auth/change-password", "POST", JSONObject().put("current_password", currentPassword).put("new_password", newPassword), token)

    private suspend fun request(
        path: String,
        method: String,
        body: JSONObject?,
        token: String? = null,
        expectToken: Boolean = false
    ): ApiResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                if (token != null) setRequestProperty("Authorization", "Bearer $token")
            }
            if (body != null) connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("message", raw) }
            val message = json.optString("message").ifBlank {
                json.optString("status").ifBlank { if (code in 200..299) "Request completed." else "Request failed (HTTP $code)." }
            }
            val accessToken = if (expectToken) json.optString("access_token").takeIf { it.isNotBlank() } else null
            ApiResult(code in 200..299 && (!expectToken || accessToken != null), message, accessToken, code)
        } catch (e: Exception) {
            ApiResult(false, "Connection problem: ${e.localizedMessage ?: "please try again."}")
        } finally {
            connection?.disconnect()
        }
    }
}
