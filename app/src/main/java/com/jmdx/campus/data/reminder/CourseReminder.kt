package com.jmdx.campus.data.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.jmdx.campus.MainActivity
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.core.model.Timetable
import com.jmdx.campus.core.time.WeekCalculator
import com.jmdx.campus.data.course.CourseRepository
import com.jmdx.campus.data.course.CourseStore
import com.jmdx.campus.data.settings.ScheduleSettings
import com.jmdx.campus.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 课程提醒：本地 AlarmManager 排程，不依赖服务器。
 * - 下节课提醒：上课前 20 分钟
 * - 次日课程建议：当天 21:00 汇总第二天课程
 */
object CourseReminderScheduler {

    const val CHANNEL_ID = "course_advice"
    private const val PREFS = "campus_reminder"
    private const val KEY_IDS = "scheduled_ids"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "课程提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "上课前与前一晚的课程建议"
                }
            )
        }
    }

    fun refresh(
        context: Context,
        courses: List<Course>,
        timetable: Timetable,
        settings: ScheduleSettings,
        semesterStart: LocalDate
    ) {
        ensureChannel(context)
        cancelAll(context)

        if (!settings.adviceEnabled) return
        val now = LocalDateTime.now()
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val ids = mutableSetOf<Int>()

        if (settings.nextClassAdvice) {
            for (offset in 0..2L) {
                val date = LocalDate.now().plusDays(offset)
                val week = WeekCalculator.currentWeek(semesterStart, date)
                courses.filter { it.dayOfWeek == date.dayOfWeek.value && it.isActive(week) }
                    .forEach { course ->
                        val start = parseTime(timetable.startOf(course.startSlot)) ?: return@forEach
                        val at = LocalDateTime.of(date, start).minusMinutes(20)
                        if (at.isAfter(now)) {
                            val id = (course.id.hashCode() * 31 + offset.toInt() + 1)
                            schedule(
                                context, alarmManager, id, at,
                                title = "20 分钟后上课",
                                text = "${course.name} · ${course.location.ifBlank { "教室待定" }} · " +
                                    "${timetable.startOf(course.startSlot)}-${timetable.endOf(course.endSlot)}"
                            )
                            ids += id
                        }
                    }
            }
        }

        if (settings.tomorrowAdvice) {
            val tomorrow = LocalDate.now().plusDays(1)
            val week = WeekCalculator.currentWeek(semesterStart, tomorrow)
            val tomorrowCourses = courses
                .filter { it.dayOfWeek == tomorrow.dayOfWeek.value && it.isActive(week) }
                .sortedBy { it.startSlot }
            val at = LocalDateTime.of(LocalDate.now(), LocalTime.of(21, 0))
            if (tomorrowCourses.isNotEmpty() && at.isAfter(now)) {
                val summary = tomorrowCourses.joinToString("；") {
                    "${it.name} ${timetable.startOf(it.startSlot)} ${it.location}"
                }
                val id = 900_001
                schedule(
                    context, alarmManager, id, at,
                    title = "明天有 ${tomorrowCourses.size} 节课",
                    text = summary
                )
                ids += id
            }
        }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_IDS, ids.map { it.toString() }.toSet())
            .apply()
    }

    /** 开机 / 应用启动时按本地存储重排，避免重启后提醒丢失。 */
    fun refreshFromStorage(context: Context, onDone: (() -> Unit)? = null) {
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            runCatching {
                val store = CourseStore(context)
                val settingsStore = SettingsStore(context)
                val courses = CourseRepository(store).allCourses()
                val timetable = Timetable.fromJson(settingsStore.timetableJson) ?: Timetable.HUEB_DEFAULT
                val settings = settingsStore.loadScheduleSettings()
                val start = runCatching { LocalDate.parse(settingsStore.semesterStart) }
                    .getOrElse { LocalDate.now() }
                refresh(context, courses, timetable, settings, start)
            }
            onDone?.invoke()
        }
    }

    /** 课程建议页里「发一条测试提醒」，用来确认通知权限和声音是否正常。 */
    fun sendTestNotification(context: Context) {
        CourseReminderReceiver().onReceive(
            context,
            Intent(context, CourseReminderReceiver::class.java)
                .putExtra("id", 900_002)
                .putExtra("title", "课程提醒测试")
                .putExtra("text", "看到这条通知，说明课前提醒和次日汇总可以正常送达。")
        )
    }

    private fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_IDS, emptySet()).orEmpty()
        saved.forEach { raw ->
            raw.toIntOrNull()?.let { id ->
                alarmManager.cancel(pendingIntent(context, id))
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_IDS).apply()
    }

    private fun schedule(
        context: Context,
        alarmManager: AlarmManager,
        id: Int,
        at: LocalDateTime,
        title: String,
        text: String
    ) {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = pendingIntent(context, id, title, text)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        }
    }

    private fun pendingIntent(
        context: Context,
        id: Int,
        title: String = "",
        text: String = ""
    ): PendingIntent {
        val intent = Intent(context, CourseReminderReceiver::class.java).apply {
            putExtra("id", id)
            putExtra("title", title)
            putExtra("text", text)
        }
        return PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun parseTime(raw: String): LocalTime? = runCatching { LocalTime.parse(raw) }.getOrNull()
}

class CourseReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        CourseReminderScheduler.ensureChannel(context)
        val id = intent.getIntExtra("id", 0)
        val title = intent.getStringExtra("title").orEmpty().ifBlank { "课程提醒" }
        val text = intent.getStringExtra("text").orEmpty()
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).putExtra("tab", 1),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CourseReminderScheduler.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.notify(id, notification)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            CourseReminderScheduler.refreshFromStorage(context)
        }
    }
}
