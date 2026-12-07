package com.jmdx.campus.data.course

import android.content.Context
import com.jmdx.campus.core.model.Course
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 课表与学期信息的本地缓存。登录态（Cookie）由 WebView 的 CookieManager 保存，这里不存密码。
 *
 * - 教务同步下来的课程存在 KEY_COURSES
 * - 用户手动新增/改过的课程存在 KEY_CUSTOM（id 以 c_ 开头）
 * - 用户删掉的教务课程存在 KEY_HIDDEN，重新同步也不会再冒出来
 */
class CourseStore(context: Context) {

    private val prefs = context.getSharedPreferences("campus_courses", Context.MODE_PRIVATE)

    fun save(
        courses: List<Course>,
        semesterLabel: String,
        studentName: String = "",
        studentId: String = "",
        className: String = ""
    ) {
        prefs.edit()
            .putString(KEY_COURSES, encode(courses))
            .putString(KEY_SEMESTER, semesterLabel)
            .putString(KEY_STUDENT_NAME, studentName)
            .putString(KEY_STUDENT_ID, studentId)
            .putString(KEY_CLASS_NAME, className)
            .putLong(KEY_SYNC_AT, System.currentTimeMillis())
            .apply()
    }

    fun load(): List<Course> = decode(prefs.getString(KEY_COURSES, null))

    fun loadCustom(): List<Course> = decode(prefs.getString(KEY_CUSTOM, null))

    fun saveCustom(courses: List<Course>) {
        prefs.edit().putString(KEY_CUSTOM, encode(courses)).apply()
    }

    fun loadHidden(): Set<String> {
        val raw = prefs.getString(KEY_HIDDEN, null) ?: return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            buildSet { for (i in 0 until array.length()) add(array.optString(i)) }
        }.getOrDefault(emptySet())
    }

    fun addHidden(id: String) {
        if (id.isBlank()) return
        val current = loadHidden() + id
        prefs.edit().putString(KEY_HIDDEN, JSONArray(current).toString()).apply()
    }

    fun semesterLabel(): String = prefs.getString(KEY_SEMESTER, "").orEmpty()

    /** 形如「<姓名> · <班级> · <学号>」，没同步过则为空。 */
    fun studentLabel(): String {
        val name = prefs.getString(KEY_STUDENT_NAME, "").orEmpty()
        val className = prefs.getString(KEY_CLASS_NAME, "").orEmpty()
        val id = prefs.getString(KEY_STUDENT_ID, "").orEmpty()
        return listOf(name, className, id).filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun studentId(): String = prefs.getString(KEY_STUDENT_ID, "").orEmpty()

    fun lastSyncText(): String? {
        val at = prefs.getLong(KEY_SYNC_AT, 0L)
        if (at <= 0L) return null
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
        return fmt.format(Date(at))
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun encode(courses: List<Course>): String {
        val array = JSONArray()
        courses.forEach { course ->
            array.put(
                JSONObject().apply {
                    put("id", course.id)
                    put("name", course.name)
                    put("teacher", course.teacher)
                    put("location", course.location)
                    put("day", course.dayOfWeek)
                    put("start", course.startSlot)
                    put("end", course.endSlot)
                    put("weeks", JSONArray(course.weeks.sorted()))
                    put("color", course.colorIndex)
                }
            )
        }
        return array.toString()
    }

    private fun decode(raw: String?): List<Course> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val weeksJson = item.optJSONArray("weeks") ?: JSONArray()
                    val weeks = buildSet {
                        for (j in 0 until weeksJson.length()) add(weeksJson.optInt(j))
                    }
                    if (weeks.isEmpty()) continue
                    val name = item.optString("name")
                    if (name.isBlank()) continue
                    add(
                        Course(
                            id = item.optString("id"),
                            name = name,
                            teacher = item.optString("teacher"),
                            location = item.optString("location"),
                            dayOfWeek = item.optInt("day"),
                            startSlot = item.optInt("start"),
                            endSlot = item.optInt("end"),
                            weeks = weeks,
                            colorIndex = item.optInt("color")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val KEY_COURSES = "courses_json"
        const val KEY_CUSTOM = "custom_courses_json"
        const val KEY_HIDDEN = "hidden_synced_ids"
        const val KEY_SEMESTER = "semester_label"
        const val KEY_SYNC_AT = "last_sync_at"
        const val KEY_STUDENT_NAME = "student_name"
        const val KEY_STUDENT_ID = "student_id"
        const val KEY_CLASS_NAME = "class_name"
    }
}
