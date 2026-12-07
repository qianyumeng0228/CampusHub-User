package com.jmdx.campus.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.jmdx.campus.MainActivity
import com.jmdx.campus.R
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.core.model.Timetable
import com.jmdx.campus.core.time.WeekCalculator
import com.jmdx.campus.data.course.CourseRepository
import com.jmdx.campus.data.course.CourseStore
import com.jmdx.campus.data.course.demoCourses
import com.jmdx.campus.data.profile.HuebProfile
import com.jmdx.campus.data.settings.SettingsStore
import java.time.LocalDate

/** 桌面小部件：显示今天的课程。 */
class TodayCoursesWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id -> update(context, appWidgetManager, id) }
    }

    companion object {

        private val dayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

        fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val settings = SettingsStore(context)
            val store = CourseStore(context)
            val timetable = Timetable.fromJson(settings.timetableJson) ?: Timetable.HUEB_DEFAULT
            val start = runCatching { LocalDate.parse(settings.semesterStart) }
                .getOrDefault(LocalDate.parse(HuebProfile.SEMESTER_START))
            val scheduleSettings = settings.loadScheduleSettings()
            val week = if (scheduleSettings.currentWeekOverride > 0) {
                scheduleSettings.currentWeekOverride
            } else WeekCalculator.currentWeek(start)

            val synced = store.load().filterNot { it.id in store.loadHidden() }
            val custom = store.loadCustom()
            val courses: List<Course> =
                (if (synced.isEmpty() && custom.isEmpty()) demoCourses else synced + custom)
                    .filter { it.isActive(week) }

            val today = LocalDate.now()
            val todayCourses = courses
                .filter { it.dayOfWeek == today.dayOfWeek.value }
                .sortedBy { it.startSlot }

            val views = RemoteViews(context.packageName, R.layout.widget_today)
            views.setTextViewText(
                R.id.widget_title,
                "${today.monthValue}月${today.dayOfMonth}日 ${dayNames[today.dayOfWeek.value - 1]} · 第 $week 周"
            )
            val body = if (todayCourses.isEmpty()) {
                "今天没有课"
            } else {
                todayCourses.joinToString("\n") { course ->
                    val time = timetable.timeRange(course.startSlot, course.endSlot)
                    val location = if (course.location.isBlank()) "" else "  @${course.location}"
                    "$time  ${course.name}$location"
                }
            }
            views.setTextViewText(R.id.widget_body, body)

            val intent = Intent(context, MainActivity::class.java)
                .putExtra("tab", 1)
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            manager.updateAppWidget(widgetId, views)
        }
    }
}
