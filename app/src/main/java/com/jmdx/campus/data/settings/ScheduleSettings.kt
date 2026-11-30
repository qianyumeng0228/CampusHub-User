package com.jmdx.campus.data.settings

import org.json.JSONObject

/**
 * 课表设置，对应小爱课程表「课程表设置」页里的各项。
 * 存在 campus_settings → schedule_settings_json。
 */
data class ScheduleSettings(
    /** 是否显示周末（关掉后只显示周一到周五） */
    val showWeekend: Boolean = true,
    /** 是否显示非本周课程（关掉后只显示本周生效的课） */
    val showOtherWeeks: Boolean = true,
    /** 每周起始日：false=周一，true=周日 */
    val weekStartsSunday: Boolean = false,
    /** 本学期总周数 */
    val totalWeeks: Int = 20,
    /** 手动指定当前周（0 表示按学期开始日期自动算） */
    val currentWeekOverride: Int = 0,
    /** 上午 / 下午 / 晚上 各显示几节 */
    val morningCount: Int = 3,
    val afternoonCount: Int = 3,
    val eveningCount: Int = 2,
    /** 课程背景主题序号，0 为默认白底 */
    val themeIndex: Int = 0,
    /** 本科 / 专科 */
    val degree: String = "本科",
    /** 每节课时长相同（在课程时间设置页里生效） */
    val equalDuration: Boolean = false,
    /** 课程建议总开关 */
    val adviceEnabled: Boolean = true,
    /** 下节课建议 */
    val nextClassAdvice: Boolean = true,
    /** 次日课程建议 */
    val tomorrowAdvice: Boolean = true,
    /** 语音播报课程详情 */
    val voiceDetails: Boolean = true
) {

    fun toJson(): String = JSONObject().apply {
        put("showWeekend", showWeekend)
        put("showOtherWeeks", showOtherWeeks)
        put("weekStartsSunday", weekStartsSunday)
        put("totalWeeks", totalWeeks)
        put("currentWeekOverride", currentWeekOverride)
        put("morningCount", morningCount)
        put("afternoonCount", afternoonCount)
        put("eveningCount", eveningCount)
        put("themeIndex", themeIndex)
        put("degree", degree)
        put("equalDuration", equalDuration)
        put("adviceEnabled", adviceEnabled)
        put("nextClassAdvice", nextClassAdvice)
        put("tomorrowAdvice", tomorrowAdvice)
        put("voiceDetails", voiceDetails)
    }.toString()

    companion object {

        const val MAX_TOTAL_WEEKS = 30

        fun fromJson(raw: String?): ScheduleSettings {
            if (raw.isNullOrBlank()) return ScheduleSettings()
            return runCatching {
                val json = JSONObject(raw)
                ScheduleSettings(
                    showWeekend = json.optBoolean("showWeekend", true),
                    showOtherWeeks = json.optBoolean("showOtherWeeks", true),
                    weekStartsSunday = json.optBoolean("weekStartsSunday", false),
                    totalWeeks = json.optInt("totalWeeks", 20).coerceIn(1, MAX_TOTAL_WEEKS),
                    currentWeekOverride = json.optInt("currentWeekOverride", 0)
                        .coerceIn(0, MAX_TOTAL_WEEKS),
                    morningCount = json.optInt("morningCount", 3).coerceIn(1, 5),
                    afternoonCount = json.optInt("afternoonCount", 3).coerceIn(0, 5),
                    eveningCount = json.optInt("eveningCount", 2).coerceIn(0, 4),
                    themeIndex = json.optInt("themeIndex", 0).coerceIn(0, 5),
                    degree = json.optString("degree", "本科").ifBlank { "本科" },
                    equalDuration = json.optBoolean("equalDuration", false),
                    adviceEnabled = json.optBoolean("adviceEnabled", true),
                    nextClassAdvice = json.optBoolean("nextClassAdvice", true),
                    tomorrowAdvice = json.optBoolean("tomorrowAdvice", true),
                    voiceDetails = json.optBoolean("voiceDetails", true)
                )
            }.getOrDefault(ScheduleSettings())
        }
    }
}
