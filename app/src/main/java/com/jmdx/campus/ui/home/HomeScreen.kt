package com.jmdx.campus.ui.home

import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.core.model.Timetable
import com.jmdx.campus.data.profile.HuebProfile
import com.jmdx.campus.data.qiekj.QiekjApi
import com.jmdx.campus.data.qiekj.QiekjToken
import com.jmdx.campus.data.settings.ScheduleSettings
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormatter = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)

@Composable
fun HomeScreen(
    week: Int,
    courses: List<Course>,
    realData: Boolean,
    timetable: Timetable,
    settings: ScheduleSettings,
    semesterStart: LocalDate,
    onOpenUrl: (String, String) -> Unit,
    onOpenLife: () -> Unit,
    onOpenOneCard: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenBathroom: () -> Unit
) {
    val context = LocalContext.current
    var bathSummary by remember { mutableStateOf("实时空位") }
    var bathHint by remember { mutableStateOf("胖乖生活选空位开洗") }
    LaunchedEffect(Unit) {
        val t = withContext(Dispatchers.IO) { QiekjToken.read(context) }
        if (!t.isNullOrBlank()) {
            val list = withContext(Dispatchers.IO) {
                runCatching { QiekjApi.listShowerDevices(t) }.getOrElse { emptyList() }
            }
            if (list.isNotEmpty()) {
                val total = list.size
                val busy = list.count { it.status == 20 }
                val rate = busy * 100.0 / total
                bathSummary = String.format("空闲 %d/%d", total - busy, total)
                bathHint = String.format("使用率 %.1f%% · 胖乖开洗", rate)
            }
        }
    }
    val today = LocalDate.now()
    val todayDow = today.dayOfWeek.value
    val todayCourses = courses
        .filter { it.dayOfWeek == todayDow && it.isActive(week) }
        .sortedBy { it.startSlot }
    val weekCourses = courses.filter { it.isActive(week) }
    val weekSpan = courses.flatMap { it.weeks }.sorted().let { weeks ->
        if (weeks.isEmpty()) null else "${weeks.first()}–${weeks.last()}"
    }

    val now = LocalTime.now()
    val currentCourse = todayCourses.firstOrNull { course ->
        val start = timetable.startOf(course.startSlot)
        val end = timetable.endOf(course.endSlot)
        !now.isBefore(LocalTime.parse(start)) && now.isBefore(LocalTime.parse(end))
    }
    val nextCourse = todayCourses.firstOrNull { course ->
        val start = timetable.startOf(course.startSlot)
        LocalTime.parse(start).isAfter(now)
    }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        TextToSpeech(context) { status -> ttsReady = status == TextToSpeech.SUCCESS }
    }
    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val speakToday: () -> Unit = speak@{
        if (!settings.voiceDetails) {
            Toast.makeText(context, "语音播报已在「课程表设置」里关闭", Toast.LENGTH_SHORT).show()
            return@speak
        }
        if (!ttsReady) {
            Toast.makeText(context, "语音引擎还在准备，稍后再试", Toast.LENGTH_SHORT).show()
            return@speak
        }
        val text = buildString {
            append("今天是${today.monthValue}月${today.dayOfMonth}日，第${week}周。")
            if (todayCourses.isEmpty()) {
                append("今天没有课。")
            } else {
                append("今天有${todayCourses.size}节课。")
                todayCourses.forEachIndexed { index, course ->
                    append("第${index + 1}节，${timetable.startOf(course.startSlot)}，")
                    append("${course.name}，${course.location}。")
                }
            }
        }
        tts.language = Locale.CHINA
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "today-courses")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { HomeHeader(today, week, onSpeak = speakToday) }
        item { TodayCoursesCard(todayCourses, week, weekSpan, timetable) }
        if (currentCourse != null || nextCourse != null) {
            item { NextCourseCard(currentCourse, nextCourse, timetable) }
        } else if (weekCourses.isNotEmpty()) {
            item { NextCourseCard(null, null, timetable) }
        }
        item {
            QuickGrid(
                onOpenLife = onOpenLife,
                onOpenOneCard = onOpenOneCard,
                onOpenAuth = {
                    onOpenUrl(HuebProfile.profile.campusNetwork.authUrl, "校园网认证")
                },
                onOpenBathroom = onOpenBathroom,
                bathSummary = bathSummary,
                bathHint = bathHint
            )
        }
        item {
            EntryGrid(
                onOpenUrl = onOpenUrl,
                onOpenLife = onOpenLife,
                onOpenOneCard = onOpenOneCard,
                onOpenCalendar = onOpenCalendar,
                onOpenBathroom = onOpenBathroom
            )
        }
        item { FooterNote(realData) }
    }
}

@Composable
private fun HomeHeader(today: LocalDate, week: Int, onSpeak: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("经贸校园通", fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = today.format(dateFormatter),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "第 $week 周",
                        fontSize = 12.sp,
                        color = HuebBlue,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(HuebBlueLight)
                    .clickable(onClick = onSpeak)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text("语音播报", fontSize = 11.sp, color = HuebBlue)
            }
        }
    }
}

@Composable
private fun TodayCoursesCard(courses: List<Course>, week: Int, weekSpan: String?, timetable: Timetable) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("今日课程", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text(
                    text = if (courses.isEmpty()) "空闲" else "${courses.size} 节",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
            Spacer(Modifier.height(10.dp))
            if (courses.isEmpty()) {
                Text(
                    text = when {
                        weekSpan != null -> "本周（第 $week 周）没有课，本学期课程安排在第 $weekSpan 周。"
                        else -> "今天没有安排，可以去图书馆或空教室自习。"
                    },
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            } else {
                courses.forEachIndexed { index, course ->
                    if (index > 0) {
                        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = DividerColor)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(66.dp)) {
                            Text(course.slotText(), fontSize = 10.sp, color = TextSecondary, maxLines = 1)
                            Text(
                                text = timetable.startOf(course.startSlot),
                                fontSize = 10.sp,
                                color = TextSecondary,
                                maxLines = 1
                            )
                            Text(
                                text = timetable.endOf(course.endSlot),
                                fontSize = 10.sp,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                course.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            Text(course.location, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NextCourseCard(current: Course?, next: Course?, timetable: Timetable) {
    val title = when {
        current != null -> "正在上课"
        next != null -> "下一节课"
        else -> "今日课程已结束"
    }
    val course = current ?: next
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HuebBlueLight
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 12.sp, color = HuebBlue)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = course?.name ?: "去操场走一圈吧",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1
                )
                Text(
                    text = course?.let { "${it.location} · ${timeRange(it, timetable)}" } ?: "本周暂无课程",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1
                )
            }
            Text(
                text = course?.let { timetable.startOf(it.startSlot) } ?: "",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = HuebBlue
            )
        }
    }
}

@Composable
private fun QuickGrid(
    onOpenLife: () -> Unit,
    onOpenOneCard: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenBathroom: () -> Unit,
    bathSummary: String,
    bathHint: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickCard("一卡通", "余额与校园码", "学校官方校园卡平台", Modifier.weight(1f), onOpenOneCard)
            QuickCard("快递", "驿站与自提柜", "取件信息在菜鸟", Modifier.weight(1f), onOpenLife)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickCard("浴室", bathSummary, bathHint, Modifier.weight(1f), onOpenBathroom)
            QuickCard("校园网", "去认证", "校外先连校园网", Modifier.weight(1f), onOpenAuth)
        }
    }
}

@Composable
private fun QuickCard(
    title: String,
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier,
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontSize = 12.sp, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1)
            Text(hint, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
        }
    }
}

private data class CampusEntry(val label: String, val action: () -> Unit)

@Composable
private fun EntryGrid(
    onOpenUrl: (String, String) -> Unit,
    onOpenLife: () -> Unit,
    onOpenOneCard: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenBathroom: () -> Unit
) {
    val profile = HuebProfile.profile
    val entries = listOf(
        CampusEntry("成绩查询") { onOpenUrl(profile.gradeUrl, "成绩查询") },
        CampusEntry("考试安排") { onOpenUrl(profile.examUrl, "考试安排") },
        CampusEntry("空教室") { onOpenUrl(profile.emptyRoomUrl, "空教室查询") },
        CampusEntry("校历") { onOpenCalendar() },
        CampusEntry("教务系统") { onOpenUrl(profile.jwxtHomeUrl, "教务系统") },
        CampusEntry("校园网") { onOpenUrl(profile.campusNetwork.authUrl, "校园网认证") },
        CampusEntry("一卡通") { onOpenOneCard() },
        CampusEntry("食堂") { onOpenLife() },
        CampusEntry("更多") { onOpenLife() }
    )
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp)) {
            Text("常用入口", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            entries.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { entry ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = entry.action)
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(HuebBlueLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = entry.label.take(1),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HuebBlue
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(entry.label, fontSize = 11.sp, color = TextPrimary, maxLines = 1)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun FooterNote(realData: Boolean) {
    Text(
        text = if (realData) {
            "非官方学生工具 · 课表来自教务系统 · 账号密码只留在本机"
        } else {
            "非官方学生工具 · 当前为示例课表 · 账号密码只留在本机"
        },
        fontSize = 11.sp,
        color = TextSecondary,
        modifier = Modifier.padding(top = 2.dp)
    )
}

private fun timeRange(course: Course, timetable: Timetable): String =
    timetable.timeRange(course.startSlot, course.endSlot)
