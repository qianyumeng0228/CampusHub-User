package com.jmdx.campus.data.bodytest

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

object BodyTestCloudApi {
    private const val BASE = "https://shizukux-hw.xiaoyuanqiang.xyz/bodytest"
    private const val DEVICE_KEY = "cloud_device_id"

    fun deviceId(context: Context): String {
        val prefs = context.getSharedPreferences("bodytest", Context.MODE_PRIVATE)
        val existing = prefs.getString(DEVICE_KEY, "").orEmpty()
        if (existing.isNotBlank()) return existing
        val value = "dev-" + UUID.randomUUID().toString().replace("-", "").take(20)
        prefs.edit().putString(DEVICE_KEY, value).apply()
        return value
    }

    fun clearSession(deviceId: String) {
        runCatching {
            val conn = (URL("$BASE/api/bodytest/logout").openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 6000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(("{\"deviceId\":\"$deviceId\"}").toByteArray()) }
            conn.responseCode
            conn.disconnect()
        }
    }

    fun createWechatQr(deviceId: String): JSONObject? =
        getJson("$BASE/api/bodytest/wechat_qr/new?device_id=" + URLEncoder.encode(deviceId, "UTF-8"))

    fun pollWechatQr(uuid: String): JSONObject? =
        getJson("$BASE/api/bodytest/wechat_qr/" + URLEncoder.encode(uuid, "UTF-8"))

    private fun getJson(url: String): JSONObject? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 30000
            requestMethod = "GET"
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    fun fetchSession(deviceId: String): String? {
        val conn = (URL("$BASE/api/bodytest/session/" + URLEncoder.encode(deviceId, "UTF-8")).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 10000
            requestMethod = "GET"
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                JSONObject(text).optString("sessionId").ifBlank { null }
            }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
