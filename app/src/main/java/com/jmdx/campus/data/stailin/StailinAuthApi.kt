package com.jmdx.campus.data.stailin

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class StailinAuthException(message: String) : Exception(message)

data class StailinQrSession(
    val sessionId: String,
    val status: String,
    val imageBase64: String,
    val expiresAt: Long
)

data class StailinAuthResult(
    val status: String,
    val token: String?,
    val userName: String?,
    val error: String?
)

/**
 * 斯泰麟 Token 服务的扫码登录客户端。
 *
 * 流程：创建二维码 -> 用户用微信扫码确认 -> 轮询 session -> 服务端返回 32 位 token。
 * 只有创建/轮询扫码会话，不接触 API Key、不上传别人的 token。
 */
object StailinAuthApi {
    private const val BASE = "https://shizukux-hw.xiaoyuanqiang.xyz/stailin"

    fun createSession(): Result<StailinQrSession> = runCatching {
        val json = request("POST", "/api/session", "{}")
        val sessionId = json.optString("session_id").trim()
        val imageBase64 = json.optString("image_base64").trim()
        if (sessionId.isBlank()) {
            throw StailinAuthException(json.optString("error").ifBlank { "创建扫码会话失败" })
        }
        if (imageBase64.isBlank()) {
            throw StailinAuthException("服务端没有返回二维码图片")
        }
        StailinQrSession(
            sessionId = sessionId,
            status = json.optString("status").ifBlank { "pending" },
            imageBase64 = imageBase64,
            expiresAt = json.optLong("expires_at", 0L)
        )
    }

    fun pollSession(sessionId: String): Result<StailinAuthResult> = runCatching {
        val json = request("GET", "/api/session/$sessionId", null)
        val status = json.optString("status").ifBlank { "unknown" }
        StailinAuthResult(
            status = status,
            token = json.optString("token").takeIf { it.isNotBlank() && it != "null" },
            userName = json.optJSONObject("user")?.optString("name")?.takeIf { it.isNotBlank() },
            error = json.optString("error").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun request(method: String, path: String, body: String?): JSONObject {
        val connection = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            doInput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "CampusHub-Android/0.1.4")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }

        try {
            if (body != null) {
                connection.outputStream.use { output ->
                    output.write(body.toByteArray(StandardCharsets.UTF_8))
                }
            }
            val httpCode = connection.responseCode
            val raw = (if (httpCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            if (raw.isBlank()) {
                throw StailinAuthException("扫码服务没有返回数据（HTTP $httpCode）")
            }
            val json = JSONObject(raw)
            if (httpCode !in 200..299) {
                throw StailinAuthException(
                    json.optString("error").ifBlank { "扫码服务请求失败（HTTP $httpCode）" }
                )
            }
            return json
        } finally {
            connection.disconnect()
        }
    }
}
