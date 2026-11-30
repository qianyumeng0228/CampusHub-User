package com.jmdx.campus.data.bodytest

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class BodyTestStudent(
    val name: String,
    val studentNo: String,
    val schoolName: String,
)

data class BodyTestYear(
    val year: String,
    val gradeName: String,
    val height: String,
    val weight: String,
    val bmi: String,
    val vitalCapacity: String,
    val run50: String,
    val sitReach: String,
    val standingJump: String,
    val pullUp: String,
    val run1000: String,
    val standardScore: String,
    val totalScore: String,
    val level: String,
)

data class BodyTestData(
    val student: BodyTestStudent,
    val years: List<BodyTestYear>,
)

object BodyTestApi {
    private const val BASE = "https://school-wx.qshnhealth.com"
    private const val UCENTER = "$BASE/maidi-gateway/maidi-ucenter/wechat"
    private const val TPQ = "$BASE/maidi-gateway/tpq-server/wechat"
    private const val UA = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"

    private fun get(url: String): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            requestMethod = "GET"
            setRequestProperty("User-Agent", UA)
        }
        try {
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun query(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }

    fun fetch(sessionId: String): BodyTestData {
        val studentJson = get("$TPQ/student/getStudentBySessionId?${query("sessionId" to sessionId, "clientType" to "1")}")
        val studentData = studentJson.optJSONObject("data") ?: throw IllegalStateException(studentJson.optString("desc", "体测 session 无效"))
        val studentNo = studentData.optString("studentNo")
        val schoolCode = studentData.optString("schoolCode")
        val provinceCode = studentData.optString("provinceCode")
        val student = BodyTestStudent(
            name = studentData.optString("studentName"),
            studentNo = studentNo,
            schoolName = studentData.optString("schoolName"),
        )

        val historyJson = get(
            "$TPQ/student/getStudentHistory?" + query(
                "studentNo" to studentNo,
                "schoolCode" to schoolCode,
                "provinceCode" to provinceCode,
                "sessionId" to sessionId,
                "clientType" to "1",
            )
        )
        val history = historyJson.optJSONObject("data") ?: JSONObject()
        val years = mutableListOf<BodyTestYear>()
        val yearKeys = history.keys()
        while (yearKeys.hasNext()) {
            val year = yearKeys.next()
            val yearObj = history.optJSONObject(year) ?: continue
            val semKeys = yearObj.keys()
            while (semKeys.hasNext()) {
                val item = yearObj.optJSONObject(semKeys.next()) ?: continue
                val p = item.optJSONObject("physicalData") ?: continue
                if (p.optString("scored") != "1") continue
                years.add(
                    BodyTestYear(
                        year = year,
                        gradeName = item.optString("gradeName"),
                        height = p.optString("shengao"),
                        weight = p.optString("tizhong"),
                        bmi = p.optString("bmi"),
                        vitalCapacity = p.optString("feihuoliang"),
                        run50 = p.optString("pao50"),
                        sitReach = p.optString("zwtqq"),
                        standingJump = p.optString("lidingtiaoyuan"),
                        pullUp = p.optString("yintixiangshang"),
                        run1000 = p.optString("pao1000"),
                        standardScore = p.optString("standardScore"),
                        totalScore = p.optString("totalScore"),
                        level = p.optString("totalScoreDengji"),
                    )
                )
                break
            }
        }
        return BodyTestData(student, years.sortedByDescending { it.year.toIntOrNull() ?: 0 })
    }
}
