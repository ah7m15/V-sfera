package app.vsfera

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

/** Вход через VK ID (OAuth 2.1 + PKCE). Пароль вводится только на странице VK. */
class VkAuth(context: Context) {
    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    private val appId = BuildConfig.VK_APP_ID
    private val redirect = "vk$appId://vk.ru/blank.html"

    private fun random(): String {
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        return encode(bytes)
    }

    private fun encode(b: ByteArray) =
        Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    fun loginUri(): Uri {
        val verifier = random()
        val state = random()
        prefs.edit().putString("verifier", verifier).putString("state", state).apply()
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        return Uri.parse("https://id.vk.ru/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", appId)
            .appendQueryParameter("redirect_uri", redirect)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    /** Обменивает код на токен и возвращает имя пользователя. Вызывать не из UI-потока. */
    fun finish(uri: Uri): String {
        val state = prefs.getString("state", null)
        check(state != null && uri.getQueryParameter("state") == state) { "Неверный state" }
        val code = uri.getQueryParameter("code") ?: error("Вход отменён")
        val token = post("https://id.vk.ru/oauth2/auth", mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "code_verifier" to prefs.getString("verifier", "")!!,
            "client_id" to appId,
            "device_id" to (uri.getQueryParameter("device_id") ?: ""),
            "redirect_uri" to redirect,
            "state" to state
        )).getString("access_token")
        // Токен не сохраняется на диск: он нужен только для запроса профиля.
        val user = post("https://id.vk.ru/oauth2/user_info",
            mapOf("client_id" to appId, "access_token" to token)).getJSONObject("user")
        prefs.edit().remove("verifier").remove("state").apply()
        return "${user.optString("first_name")} ${user.optString("last_name")}".trim()
    }

    private fun post(url: String, form: Map<String, String>): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15000
            c.readTimeout = 15000
            val body = form.entries.joinToString("&") { "${it.key}=${Uri.encode(it.value)}" }
            c.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (c.responseCode < 400) c.inputStream else c.errorStream
            val json = JSONObject(stream.bufferedReader().use { it.readText() })
            check(!json.has("error")) { json.optString("error_description", json.optString("error")) }
            return json
        } finally {
            c.disconnect()
        }
    }
}
