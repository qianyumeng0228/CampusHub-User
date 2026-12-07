package com.jmdx.campus.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.core.model.TimeSlot
import com.jmdx.campus.core.model.Timetable
import com.jmdx.campus.data.settings.ScheduleSettings
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.ScheduleBackgrounds
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import com.jmdx.campus.ui.theme.courseColorOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

private val timeWidth = 38.dp
private val headerHeight = 46.dp
private val rowHeight = 72.dp
private val mealHeight = 22.dp
private val mealBg = Color(0xFFF4F5F7)

private val dayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/** 分隔条：第 afterRow 行之后插入一条，例如午休 / 晚饭。 */
private data class MealBand(val afterRow: Int, val label: String)

private fun isCustom(course: Course): Boolean = course.id.startsWith("c_")

private fun timeMinutes(value: String): Int {
    val parts = value.split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return hour * 60 + minute
}

/** 用相邻两节的空档推断分隔条：超过 45 分钟就算吃饭/休息。 */
private fun bandsOf(sessions: List<TimeSlot>): List<MealBand> =
    sessions.dropLast(1).mapIndexedNotNull { index, session ->
        val next = sessions[index + 1]
        if (timeMinutes(next.start) - timeMinutes(session.end) >= 45) {
            MealBand(
                afterRow = index + 1,
                label = if (next.start < "18:00") "午休" else "晚饭"
            )
        } else null
    }

/** 每一行顶部的位置，含分隔条高度；size = sessions.size + 1。 */
private fun rowTops(sessions: List<TimeSlot>, bands: List<MealBand>): List<Dp> {
    val result = ArrayList<Dp>(sessions.size + 1)
    var acc = 0.dp
    result.add(acc)
    sessions.forEachIndexed { index, _ ->
        acc += rowHeight
        if (bands.any { it.afterRow == index + 1 }) acc += mealHeight
        result.add(acc)
    }
    return result
}

@Composable
fun ScheduleScreen(
    timetable: Timetable,
    week: Int,
    courses: List<Course>,
    semesterStart: LocalDate,
    settings: ScheduleSettings,
    onTimetableChange: (Timetable) -> Unit,
    onSettingsChange: (ScheduleSettings) -> Unit,
    onSemesterStartChange: (LocalDate) -> Unit,
    onStartNewSemester: () -> Unit,
    onOpenJwxtLogin: () -> Unit,
    onSaveCourse: (Course, String?) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onHideSynced: (String) -> Unit
) {
    var displayWeek by remember { mutableIntStateOf(week) }
    var editingSession by remember { mutableStateOf<TimeSlot?>(null) }
    var editorDraft by remember { mutableStateOf<CourseDraft?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }

    LaunchedEffect(week, settings.totalWeeks) {
        displayWeek = week.coerceIn(1, settings.totalWeeks)
    }

    val verticalState = rememberScrollState()
    val sessions = timetable.sessions
    val visibleSessions = remember(sessions, settings) {
        val morning = sessions.filter { it.start < "12:00" }.take(settings.morningCount)
        val afternoon = sessions
            .filter { it.start >= "12:00" && it.start < "19:00" }
            .take(settings.afternoonCount)
        val evening = sessions.filter { it.start >= "19:00" }.take(settings.eveningCount)
        morning + afternoon + evening
    }
    val bands = remember(visibleSessions) { bandsOf(visibleSessions) }
    val tops = remember(visibleSessions, bands) { rowTops(visibleSessions, bands) }
    val bodyHeight = tops.lastOrNull() ?: 0.dp

    val dayOrder = remember(settings.weekStartsSunday, settings.showWeekend) {
        val base = if (settings.weekStartsSunday) listOf(7, 1, 2, 3, 4, 5, 6) else (1..7).toList()
        base.filter { settings.showWeekend || it <= 5 }
    }
    val weekStart = remember(semesterStart, settings.weekStartsSunday) {
        semesterStart.with(
            TemporalAdjusters.previousOrSame(
                if (settings.weekStartsSunday) DayOfWeek.SUNDAY else DayOfWeek.MONDAY
            )
        )
    }

    val swipeThreshold = with(LocalDensity.current) { 56.dp.toPx() }
    var dragTotal by remember { mutableFloatStateOf(0f) }

    val themeBrush = ScheduleBackgrounds.brush(settings.themeIndex)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showWeekPicker = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "第 $displayWeek 周",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "选择周次",
                        tint = TextSecondary,
                        modifier = Modifier
                            .padding(start = 2.dp)
                            .size(18.dp)
                    )
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(40.dp),
                    shape = CircleShape,
                    color = Color.Transparent,
                    onClick = { showSettings = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = "课程表设置",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            val weekCourses = courses.filter { it.isActive(displayWeek) }
            if (weekCourses.isEmpty() && courses.isNotEmpty()) {
                val range = courses.flatMap { it.weeks }.sorted().let { it.first() to it.last() }
                Text(
                    text = if (settings.showOtherWeeks) {
                        "本周没有课 · 浅色是其他周的课程"
                    } else {
                        "本周没有课 · 本学期课程安排在第 ${range.first}–${range.second} 周"
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color.White
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(themeBrush)
                    )
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(verticalState)
                            .pointerInput(displayWeek, settings.totalWeeks) {
                                detectHorizontalDragGestures(
                                    onDragStart = { dragTotal = 0f },
                                    onHorizontalDrag = { _, amount -> dragTotal += amount },
                                    onDragEnd = {
                                        if (abs(dragTotal) > swipeThreshold) {
                                            if (dragTotal < 0) {
                                                if (displayWeek < settings.totalWeeks) displayWeek += 1
                                            } else {
                                                if (displayWeek > 1) displayWeek -= 1
                                            }
                                        }
                                        dragTotal = 0f
                                    },
                                    onDragCancel = { dragTotal = 0f }
                                )
                            }
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(headerHeight)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.width(timeWidth))
                            dayOrder.forEachIndexed { position, day ->
                                val date = weekStart
                                    .plusWeeks((displayWeek - 1).toLong())
                                    .plusDays(position.toLong())
                                val isToday = date == LocalDate.now()
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        dayNames[day - 1],
                                        fontSize = 11.sp,
                                        fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isToday) HuebBlue else TextPrimary
                                    )
                                    Text(
                                        "${date.monthValue}/${date.dayOfMonth}",
                                        fontSize = 9.sp,
                                        color = if (isToday) HuebBlue else TextSecondary
                                    )
                                }
                            }
                        }

                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(bodyHeight)
                        ) {
                            Row(Modifier.fillMaxSize()) {
                                TimeColumn(
                                    sessions = visibleSessions,
                                    bands = bands,
                                    onClick = { editingSession = it }
                                )
                                dayOrder.forEach { day ->
                                    DayBody(
                                        day = day,
                                        courses = courses,
                                        week = displayWeek,
                                        sessions = visibleSessions,
                                        tops = tops,
                                        bands = bands,
                                        showOtherWeeks = settings.showOtherWeeks,
                                        modifier = Modifier.weight(1f),
                                        onEmptyCellClick = { row ->
                                            visibleSessions.getOrNull(row - 1)?.let { slot ->
                                                editorDraft = CourseDraft(
                                                    dayOfWeek = day,
                                                    startSlot = slot.slots.first,
                                                    endSlot = slot.slots.last,
                                                    colorIndex = (day + row) % 8
                                                )
                                            }
                                        },
                                        onCourseClick = { course ->
                                            editorDraft = CourseDraft(
                                                id = if (isCustom(course)) course.id else null,
                                                syncedOriginId = if (isCustom(course)) null else course.id,
                                                name = course.name,
                                                teacher = course.teacher,
                                                location = course.location,
                                                dayOfWeek = course.dayOfWeek,
                                                startSlot = course.startSlot,
                                                endSlot = course.endSlot,
                                                weeks = course.weeks,
                                                colorIndex = if (isCustom(course)) course.colorIndex
                                                else Math.floorMod(course.name.hashCode(), 8)
                                            )
                                        }
                                    )
                                }
                            }

                            bands.forEach { band ->
                                Box(
                                    Modifier
                                        .offset(y = tops[band.afterRow - 1] + rowHeight)
                                        .fillMaxWidth()
                                        .height(mealHeight)
                                        .background(mealBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(band.label, fontSize = 10.sp, color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 16.dp)
                .size(52.dp),
            shape = CircleShape,
            color = HuebBlue,
            shadowElevation = 6.dp,
            onClick = {
                editorDraft = CourseDraft(
                    dayOfWeek = LocalDate.now().dayOfWeek.value,
                    startSlot = visibleSessions.firstOrNull()?.slots?.first ?: 1,
                    endSlot = visibleSessions.firstOrNull()?.slots?.last ?: 2,
                    colorIndex = 0
                )
            }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("+", fontSize = 24.sp, color = Color.White)
            }
        }
    }

    if (showWeekPicker) {
        WeekPickerDialog(
            totalWeeks = settings.totalWeeks,
            current = displayWeek,
            onDismiss = { showWeekPicker = false },
            onSelect = {
                displayWeek = it
                showWeekPicker = false
            }
        )
    }

    if (showSettings) {
        ScheduleSettingsScreen(
            settings = settings,
            timetable = timetable,
            semesterStart = semesterStart,
            currentWeek = if (settings.currentWeekOverride > 0) settings.currentWeekOverride else week,
            courses = courses,
            week = displayWeek,
            onDismiss = { showSettings = false },
            onSettingsChange = onSettingsChange,
            onTimetableChange = onTimetableChange,
            onSemesterStartChange = onSemesterStartChange,
            onStartNewSemester = onStartNewSemester,
            onOpenJwxtLogin = onOpenJwxtLogin
        )
    }

    editingSession?.let { session ->
        TimeEditDialog(
            session = session,
            onDismiss = { editingSession = null },
            onSave = { start, end ->
                onTimetableChange(timetable.withStart(session.index, start).withEnd(session.index, end))
                editingSession = null
            },
            onResetAll = {
                onTimetableChange(Timetable.HUEB_DEFAULT)
                editingSession = null
            }
        )
    }

    editorDraft?.let { draft ->
        CourseEditorScreen(
            draft = draft,
            timetableSessions = sessions,
            onDismiss = { editorDraft = null },
            onSave = { course, originId ->
                onSaveCourse(course, originId)
                editorDraft = null
            },
            onDelete = { target ->
                if (target.id != null) onDeleteCustom(target.id)
                if (target.syncedOriginId != null) onHideSynced(target.syncedOriginId)
                editorDraft = null
            }
        )
    }
}

@Composable
private fun TimeColumn(
    sessions: List<TimeSlot>,
    bands: List<MealBand>,
    onClick: (TimeSlot) -> Unit
) {
    Column(Modifier.width(timeWidth)) {
        sessions.forEachIndexed { index, session ->
            Column(
                modifier = Modifier
                    .height(rowHeight)
                    .fillMaxWidth()
                    .clickable { onClick(session) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(session.start, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                Text(session.end, fontSize = 8.sp, color = TextSecondary)
            }
            if (bands.any { it.afterRow == index + 1 }) {
                Box(Modifier.height(mealHeight))
            }
        }
    }
}

@Composable
private fun DayBody(
    day: Int,
    courses: List<Course>,
    week: Int,
    sessions: List<TimeSlot>,
    tops: List<Dp>,
    bands: List<MealBand>,
    showOtherWeeks: Boolean,
    modifier: Modifier = Modifier,
    onEmptyCellClick: (Int) -> Unit,
    onCourseClick: (Course) -> Unit
) {
    val dayCourses = courses.filter {
        it.dayOfWeek == day && (it.isActive(week) || showOtherWeeks)
    }
    Box(modifier.height(tops.lastOrNull() ?: 0.dp)) {
        Column(Modifier.fillMaxSize()) {
            sessions.forEachIndexed { index, _ ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .border(0.5.dp, DividerColor)
                        .clickable { onEmptyCellClick(index + 1) }
                )
                if (bands.any { it.afterRow == index + 1 }) {
                    Box(Modifier.height(mealHeight))
                }
            }
        }
        dayCourses.forEach { course ->
            val startIndex = sessions.indexOfFirst { course.startSlot in it.slots }
            val endIndex = sessions.indexOfFirst { course.endSlot in it.slots }
            if (startIndex < 0 || endIndex < 0) return@forEach
            val first = minOf(startIndex, endIndex)
            val last = maxOf(startIndex, endIndex)
            val topOffset = tops[first]
            val blockHeight = tops[last + 1] - tops[first]
            val colors = if (isCustom(course)) courseColorOf(course.colorIndex)
            else courseColorOf(course.name.hashCode())
            val active = course.isActive(week)

            Box(
                Modifier
                    .offset(y = topOffset)
                    .padding(1.5.dp)
                    .fillMaxWidth()
                    .height(blockHeight - 3.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.bg.copy(alpha = if (active) 1f else 0.45f))
                    .clickable { onCourseClick(course) }
            ) {
                Column(Modifier.padding(horizontal = 3.dp, vertical = 4.dp)) {
                    Text(
                        text = course.name,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        color = colors.fg.copy(alpha = if (active) 1f else 0.6f),
                        fontWeight = FontWeight.Medium,
                        maxLines = if (last - first >= 1) 4 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (course.location.isNotBlank()) {
                        Text(
                            text = "@${course.location}",
                            fontSize = 8.sp,
                            lineHeight = 9.5.sp,
                            color = colors.fg.copy(alpha = if (active) 0.8f else 0.5f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!active) {
                        Text(
                            text = "非本周",
                            fontSize = 7.5.sp,
                            color = colors.fg.copy(alpha = 0.55f)
                        )
                    }
                }
            }
        }
    }
}

/** 点顶部「第 X 周」弹出的周次选择。 */
@Composable
private fun WeekPickerDialog(
    totalWeeks: Int,
    current: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true)
    ) {
        Box(Modifier.fillMaxSize()) {
            // 点面板外的空白处就退出
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onDismiss() }
            )
            Surface(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { },
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = Color.White
            ) {
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 100.dp)
                ) {
                    Text(
                        "选择第几周",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                    Spacer8()
                    (1..totalWeeks).chunked(5).forEach { rowWeeks ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowWeeks.forEach { weekNumber ->
                                val selected = weekNumber == current
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .padding(vertical = 4.dp)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) HuebBlue else Color(0xFFF3F4F6)
                                        )
                                        .clickable { onSelect(weekNumber) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "$weekNumber",
                                        fontSize = 15.sp,
                                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                        color = if (selected) Color.White else TextPrimary
                                    )
                                }
                            }
                            repeat(5 - rowWeeks.size) {
                                Box(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Spacer8() {
    Box(Modifier.height(8.dp))
}
