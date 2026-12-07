package com.jmdx.campus.data.stailin

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class StailinApiException(message: String) : Exception(message)

/**
 * 斯泰麟运动小程序 API 客户端。
 *
 * 鉴权方式是请求头 token，token 来自微信扫码授权或开发者手动导入。除了读取今日路线
 * 和历史记录，还提供生成路线、按路线逐个打卡的接口，供一键跑完功能调用。
 */
object StailinApi {
    private const val BASE = "https://sport.mestallion.com"
    private const val DEFAULT_STATION = "河北经贸大学"

    fun fetchDashboard(token: String): Result<StailinDashboard> = runCatching {
        val today = post("/api/mini/sport/today", token, emptyMap())
        val history = post(
            "/api/mini/sport/history",
            token,
            mapOf("page" to "1", "limit" to "8")
        )

        val data = today.optJSONObject("data")
        val user = parseUser(today)
        val line = parseLine(data?.optJSONObject("line"))
        val rows = history.optJSONObject("data")?.optJSONArray("list")
            ?.let(::parseHistory)
            ?: emptyList()

        StailinDashboard(
            user = user,
            line = line,
            history = rows,
            minPace = data?.optDouble("min1km", 0.0) ?: 0.0,
            maxPace = data?.optDouble("max1km", 0.0) ?: 0.0,
            centerLat = data?.optDouble("center_lat", 0.0) ?: 0.0,
            centerLng = data?.optDouble("center_lng", 0.0) ?: 0.0
        )
    }

    /** 按组织中心坐标生成今日路线；服务端返回 data=null，随后重新拉 today 即可。 */
    fun generateLine(token: String, lat: Double, lng: Double): Result<Unit> = runCatching {
        post(
            "/api/mini/sport/getline",
            token,
            mapOf("lat" to lat.toString(), "lng" to lng.toString())
        )
        Unit
    }

    /** 打卡一个路线点：id 使用 line.lines[].id，坐标使用该点自身的经纬度。 */
    fun daka(token: String, point: StailinPoint): Result<Unit> = runCatching {
        post(
            "/api/mini/sport/daka",
            token,
            mapOf(
                "ble" to "false",
                "gps" to "true",
                "lat" to point.lat.toString(),
                "lng" to point.lng.toString(),
                "bs_id" to point.bsId,
                "bs_name" to point.bsName,
                "id" to point.id.toString()
            )
        )
        Unit
    }

    private fun parseUser(root: JSONObject): StailinUser? {
        val data = root.optJSONObject("data")
        val user = data?.optJSONObject("user") ?: root.optJSONObject("user") ?: return null
        val station = data?.optJSONObject("station")?.optString("name").orEmpty()
        return StailinUser(
            name = user.optString("name").orEmpty(),
            studentId = user.optString("xuehao").orEmpty(),
            totalKm = user.optDouble("sport_count", 0.0),
            runCount = user.optInt("sport_num", 0),
            activeDays = user.optInt("sport_days", 0),
            stationName = station.ifBlank { DEFAULT_STATION }
        )
    }

    private fun parseLine(line: JSONObject?): StailinLine? {
        if (line == null) return null
        val points = line.optJSONArray("lines")?.let(::parsePoints) ?: emptyList()
        return StailinLine(
            id = line.optLong("id", 0L),
            totalMeters = line.optDouble("total", 0.0),
            completedMeters = line.optDouble("complete", 0.0),
            clockIn = line.optInt("clock_in", 0),
            clockInTotal = line.optInt("clock_in_total", points.size),
            startTime = line.optNullableString("starttime"),
            state = line.optInt("state", 0),
            points = points
        )
    }

    private fun parsePoints(array: JSONArray): List<StailinPoint> {
        val out = ArrayList<StailinPoint>(array.length())
        for (i in 0 until array.length()) {
            val point = array.optJSONObject(i) ?: continue
            val clockInTime = point.optString("clock_in_time").orEmpty()
            out += StailinPoint(
                id = point.optLong("id", 0L),
                pointId = point.optLong("point_id", 0L),
                name = point.optString("point_name").orEmpty(),
                lat = point.optDouble("lat", 0.0),
                lng = point.optDouble("lng", 0.0),
                totalDistance = point.optDouble("total_distence", 0.0),
                ble = point.optInt("ble", 0),
                gps = point.optInt("gps", 1),
                bsId = point.optNullableString("bs_id").orEmpty(),
                bsName = point.optNullableString("bs_name").orEmpty(),
                done = clockInTime.isNotBlank() && clockInTime != "null"
            )
        }
        return out
    }

    private fun parseHistory(array: JSONArray): List<StailinHistoryItem> {
        val out = ArrayList<StailinHistoryItem>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            out += StailinHistoryItem(
                id = item.optLong("id", 0L),
                totalMeters = item.optDouble("total", 0.0),
                completedMeters = item.optDouble("complete", 0.0),
                clockIn = item.optInt("clock_in", 0),
                clockInTotal = item.optInt("clock_in_total", 0),
                state = item.optInt("state", 0),
                startTime = item.optNullableString("starttime"),
                endTime = item.optNullableString("endtime"),
                createTime = item.optNullableString("create_time")
            )
        }
        return out
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() && it != "null" }
    }

    private fun post(path: String, token: String, params: Map<String, String>): JSONObject {
        val body = params.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        val connection = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doInput = true
            doOutput = true
            setRequestProperty("token", token)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "CampusHub-Android/0.1")
        }

        try {
            connection.outputStream.use { output ->
                output.write(body.toByteArray(StandardCharsets.UTF_8))
            }
            val httpCode = connection.responseCode
            val raw = (if (httpCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            if (raw.isBlank()) {
                throw StailinApiException("服务端没有返回数据（HTTP $httpCode）")
            }
            val json = JSONObject(raw)
            val apiCode = json.optInt("code", -1)
            if (apiCode != 200) {
                val message = json.optString("msg").ifBlank { "请求失败" }
                throw StailinApiException(if (apiCode == -10001) "登录态已失效，请重新导入 token" else "$message（$apiCode）")
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
