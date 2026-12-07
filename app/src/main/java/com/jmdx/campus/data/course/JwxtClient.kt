package com.jmdx.campus.data.course

import android.util.Log
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.data.profile.HuebProfile
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

data class JwxtSyncResult(
    val courses: List<Course>,
    val studentName: String,
    val studentId: String,
    val className: String
)

/**
 * 正方教务 V9 课表接口。要点：
 * 1. 必须走 https（http 会 301 到 https，POST 会被吞掉）；
 * 2. 携带 /jwglxt 路径下的 JSESSIONID，只带根路径 Cookie 会被判未登录；
 * 3. 参数 xnm 学年、xqm 学期（3=第一学期，12=第二学期）、kzlx=ck。
 */
class JwxtClient(
    private val cookie: String,
    private val baseUrl: String = HuebProfile.profile.jwxtBaseUrl
) {

    fun fetch(xnm: String, xqm: String, kzlx: String = "ck"): Result<JwxtSyncResult> = runCatching {
        val profile = HuebProfile.profile
        val apiUrl = URL(baseUrl + profile.courseApiPath + "?gnmkdm=N2151")
        val conn = apiUrl.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("Cookie", cookie)
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            conn.setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Referer", baseUrl + REFERER_PATH)
            conn.setRequestProperty("X-Requested-With", "XMLHttpRequest")

            val body = "xnm=$xnm&xqm=$xqm&kzlx=$kzlx&xsdm="
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                error("接口返回 HTTP $code，登录态可能已失效")
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            Log.d(TAG, "sync code=$code bytes=${text.length} cookieLen=${cookie.length}")

            if (looksLikeHtml(text)) {
                Log.d(TAG, "html response: ${text.take(300)}")
                error("教务返回的是登录网页而不是课表，请从个人门户点「本科教务新系统」后再同步")
            }
            parse(text)
        } finally {
            conn.disconnect()
        }
    }

    companion object {

        private const val TAG = "JwxtClient"
        private const val REFERER_PATH =
            "/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N2151&layout=default"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

        /** 教务网关未登录时返回 HTML，先识别，避免 JSONObject 抛类型异常。 */
        fun looksLikeHtml(text: String): Boolean {
            val clean = text.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
            return clean.startsWith("<") ||
                clean.contains("<!doctype html", ignoreCase = true) ||
                clean.contains("<html", ignoreCase = true)
        }

        fun parse(json: String): JwxtSyncResult {
            val clean = json.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
            if (!clean.startsWith("{")) {
                error("教务返回了网页而不是课表，请从个人门户点「本科教务新系统」后再同步")
            }
            val root = JSONObject(clean)
            val info = root.optJSONObject("xsxx")
            val studentName = info?.optString("XM").orEmpty()
            val studentId = info?.optString("XH").orEmpty()
            val className = info?.optString("BJMC").orEmpty()

            val list = root.optJSONArray("kbList") ?: JSONArray()
            val result = mutableListOf<Course>()
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val name = item.optString("kcmc").trim()
                if (name.isEmpty()) continue
                val day = item.optString("xqj").toIntOrNull() ?: continue
                if (day !in 1..7) continue
                val slotRange = parseSlots(item.optString("jcs")) ?: continue
                val weeks = parseWeeks(item.optString("zcd"))
                result += Course(
                    id = "${name}_${day}_${slotRange.first}_${slotRange.second}_$i",
                    name = name,
                    teacher = item.optString("xm").trim(),
                    location = cleanLocation(item.optString("cdmc")),
                    dayOfWeek = day,
                    startSlot = slotRange.first,
                    endSlot = slotRange.second,
                    weeks = weeks,
                    colorIndex = result.size % 6
                )
            }
            if (result.isEmpty()) error("本学期课表为空，可能还没排课")
            return JwxtSyncResult(result, studentName, studentId, className)
        }

        /** 正方教室名常带"投影""(录播)"等后缀，去掉后课表格子才放得下。 */
        private fun cleanLocation(raw: String): String {
            var text = raw.trim()
            listOf("（录播）", "(录播)", "录播", "投影", "多媒体").forEach { text = text.replace(it, "") }
            return text.trim()
        }

        private fun parseSlots(text: String): Pair<Int, Int>? {
            val numbers = Regex("\\d+").findAll(text).map { it.value.toInt() }.toList()
            return when {
                numbers.size >= 2 -> numbers[0] to numbers[1]
                numbers.size == 1 -> numbers[0] to numbers[0]
                else -> null
            }
        }

        private fun parseWeeks(text: String): Set<Int> {
            val weeks = mutableSetOf<Int>()
            text.split(',', '，', '、', '；', ';').forEach { segment ->
                if (segment.isBlank()) return@forEach
                val numbers = Regex("\\d+").findAll(segment).map { it.value.toInt() }.toList()
                if (numbers.isEmpty()) return@forEach
                val range = if (numbers.size >= 2) numbers[0]..numbers[1] else numbers[0]..numbers[0]
                val oddOnly = segment.contains("单")
                val evenOnly = segment.contains("双")
                range.forEach { week ->
                    if (oddOnly && week % 2 == 0) return@forEach
                    if (evenOnly && week % 2 == 1) return@forEach
                    weeks += week
                }
            }
            return if (weeks.isEmpty()) (1..18).toSet() else weeks
        }
    }
}

object JwxtSemester {

    /** 学年：1 月仍属于上一学年第一学期，其余取当年。 */
    fun academicYear(today: LocalDate = LocalDate.now()): String {
        val year = today.year
        return if (today.monthValue == 1) (year - 1).toString() else year.toString()
    }

    /** 正方学期编码：3 = 第一学期（8 月—次年 1 月），12 = 第二学期（2—7 月）。 */
    fun termCode(today: LocalDate = LocalDate.now()): String =
        if (today.monthValue in 2..7) "12" else "3"

    fun label(today: LocalDate = LocalDate.now()): String {
        val startYear = academicYear(today).toInt()
        val termName = if (termCode(today) == "3") "第一学期" else "第二学期"
        return "$startYear-${startYear + 1}学年$termName"
    }
}
