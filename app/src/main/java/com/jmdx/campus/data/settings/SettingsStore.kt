package com.jmdx.campus.data.settings

import android.content.Context
import com.jmdx.campus.data.profile.HuebProfile

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("campus_settings", Context.MODE_PRIVATE)

    var studentId: String
        get() = prefs.getString("student_id", "").orEmpty()
        set(value) = prefs.edit().putString("student_id", value).apply()

    var semesterStart: String
        get() = prefs.getString("semester_start", HuebProfile.SEMESTER_START).orEmpty()
        set(value) = prefs.edit().putString("semester_start", value).apply()

    /** 用户自定义的作息时间（8 个大节的起止），为空表示用学校默认。 */
    var timetableJson: String
        get() = prefs.getString("timetable_json", "").orEmpty()
        set(value) = prefs.edit().putString("timetable_json", value).apply()

    /** 课表设置（显示周末、总周数、节数、主题等），见 ScheduleSettings。 */
    var scheduleSettingsJson: String
        get() = prefs.getString("schedule_settings_json", "").orEmpty()
        set(value) = prefs.edit().putString("schedule_settings_json", value).apply()

    fun loadScheduleSettings(): ScheduleSettings =
        ScheduleSettings.fromJson(scheduleSettingsJson)

    fun saveScheduleSettings(value: ScheduleSettings) {
        scheduleSettingsJson = value.toJson()
    }
}
