// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.stt

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends transcribed text to the OpenWhisper cleanup server (OpenAI-compatible
 * /v1/chat/completions) and returns the cleaned text.
 * The server URL comes from the STT cleanup setting, an empty URL disables cleanup.
 */
object CleanupClient {
    private const val TAG = "CleanupClient"
    private const val TIMEOUT_MS = 8000
    private const val MODEL = "text-cleanup-pipeline"

    /** Returns the cleaned text, or the original text when cleanup is disabled or fails. */
    fun cleanupIfEnabled(context: Context?, text: String): String {
        if (context == null || text.isBlank()) return text
        val serverUrl = context.prefs()
            .getString(Settings.PREF_STT_CLEANUP_SERVER_URL, Defaults.PREF_STT_CLEANUP_SERVER_URL)
            ?.trim()
        if (serverUrl.isNullOrEmpty()) return text
        return cleanup(serverUrl, text) ?: text
    }

    private fun cleanup(serverUrl: String, text: String): String? {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(serverUrl.trimEnd('/') + "/v1/chat/completions")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val body = JSONObject().apply {
                put("model", MODEL)
                put("stream", false)
                put("messages", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("content", text)
                }))
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            if (code !in 200..299) {
                Log.w(TAG, "cleanup server returned HTTP $code")
                return null
            }
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val content = JSONObject(response)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            return content.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "cleanup request failed", e)
            return null
        } finally {
            connection?.disconnect()
        }
    }
}
