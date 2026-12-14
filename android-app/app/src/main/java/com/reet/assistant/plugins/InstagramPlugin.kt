package com.reet.assistant.plugins

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object InstagramPlugin {
    private const val GRAPH_BASE = "https://graph.facebook.com/v22.0"

    suspend fun getProfile(accountId: String, accessToken: String): String {
        validateCredentials(accountId, accessToken)
        val url = "$GRAPH_BASE/${enc(accountId)}?fields=id,username,name,biography,followers_count,follows_count,media_count"
        return httpRequest("GET", url, accessToken = accessToken)
    }

    suspend fun listMedia(accountId: String, accessToken: String, limit: Int): String {
        validateCredentials(accountId, accessToken)
        val safeLimit = limit.coerceIn(1, 10)
        val url = "$GRAPH_BASE/${enc(accountId)}/media?fields=id,caption,media_type,timestamp,like_count,comments_count,permalink&limit=$safeLimit"
        return httpRequest("GET", url, accessToken = accessToken)
    }

    suspend fun getComments(mediaId: String, accessToken: String): String {
        require(mediaId.isNotBlank()) { "media_id is required." }
        require(accessToken.isNotBlank()) { "Instagram Graph Access Token is missing in Plugins tab." }
        val url = "$GRAPH_BASE/${enc(mediaId)}/comments?fields=id,text,username,timestamp"
        return httpRequest("GET", url, accessToken = accessToken)
    }

    suspend fun replyToComment(commentId: String, message: String, accessToken: String): String {
        require(commentId.isNotBlank()) { "comment_id is required." }
        require(message.isNotBlank()) { "Reply message cannot be empty." }
        require(accessToken.isNotBlank()) { "Instagram Graph Access Token is missing in Plugins tab." }
        val url = "$GRAPH_BASE/${enc(commentId)}/replies"
        val body = "message=${enc(message)}"
        return httpRequest("POST", url, body, accessToken)
    }

    suspend fun publishImagePost(
        accountId: String,
        imageUrl: String,
        caption: String,
        accessToken: String,
    ): String {
        validateCredentials(accountId, accessToken)
        require(imageUrl.startsWith("https://")) { "image_url must be a public https:// image URL." }

        val createUrl = "$GRAPH_BASE/${enc(accountId)}/media"
        val createBody = "image_url=${enc(imageUrl)}&caption=${enc(caption)}"
        val containerJson = JSONObject(httpRequest("POST", createUrl, createBody, accessToken))
        val creationId = containerJson.optString("id")
        if (creationId.isBlank()) {
            throw IllegalStateException("Instagram did not return a media container id: $containerJson")
        }

        val publishUrl = "$GRAPH_BASE/${enc(accountId)}/media_publish"
        val publishBody = "creation_id=${enc(creationId)}"
        return httpRequest("POST", publishUrl, publishBody, accessToken)
    }

    fun shareCaptionDraft(context: Context, caption: String): String {
        require(caption.isNotBlank()) { "Caption cannot be empty." }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, caption)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Draft to Instagram").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return "Opened Android Share sheet with your Instagram caption draft."
    }

    private fun validateCredentials(accountId: String, accessToken: String) {
        require(accountId.isNotBlank() && accessToken.isNotBlank()) {
            "Instagram Business Account ID aur Meta Access Token missing hain. Plugins tab mein add karein (Business/Creator accounts only)."
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value.trim(), "UTF-8")

    private suspend fun httpRequest(
        method: String,
        url: String,
        formBody: String? = null,
        accessToken: String? = null,
    ): String =
        withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 20_000
                readTimeout = 30_000
                if (!accessToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer ${accessToken.trim()}")
                }
                if (formBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                }
            }
            try {
                if (formBody != null) {
                    conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.readText().orEmpty()
                if (code !in 200..299) {
                    throw IllegalStateException("Instagram Graph API ($code): ${text.take(280)}")
                }
                text
            } finally {
                conn.disconnect()
            }
        }
}
