package com.jmdx.campus.ui.schedule

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.NumberPicker
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jmdx.campus.R
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.core.model.TimeSlot
import com.jmdx.campus.core.model.Timetable
import com.jmdx.campus.data.reminder.CourseReminderScheduler
import com.jmdx.campus.data.settings.ScheduleSettings
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.ScheduleBackgrounds
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import com.jmdx.campus.ui.widget.TodayCoursesWidget
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sectionGray = Color(0xFF9AA1AC)
private val pillBlueBg = Color(0xFFE8F0FE)
private val fieldGray = Color(0xFFF3F4F6)

private val dayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

private enum class SettingsPage { MAIN, TIME, BACKGROUND, ADVICE }

/**
 * 课程表设置，按小爱课程表「课程表设置」的分组复刻：
 * 基本设置 / 特色功能 / 导入导出 / 其他设置。
 */
@Composable
fun ScheduleSettingsScreen(
    settings: ScheduleSettings,
    timetable: Timetable,
    semesterStart: LocalDate,
    currentWeek: Int,
    courses: List<Course>,
    week: Int,
    onDismiss: () -> Unit,
    onSettingsChange: (ScheduleSettings) -> Unit,
    onTimetableChange: (Timetable) -> Unit,
    onSemesterStartChange: (LocalDate) -> Unit,
    onStartNewSemester: () -> Unit,
    onOpenJwxtLogin: () -> Unit
) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(SettingsPage.MAIN) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }
    var showTotalWeeks by remember { mutableStateOf(false) }
    var showCounts by remember { mutableStateOf(false) }
    var showStartDay by remember { mutableStateOf(false) }
    var showDegree by remember { mutableStateOf(false) }
    var showNewSemester by remember { mutableStateOf(false) }
    var editingSession by remember { mutableStateOf<TimeSlot?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { saved: Boolean ->
        Toast.makeText(
            context,
            if (saved) "照片已保存到相册；拍照识别暂未接入，请先用「教务网站导入」"
            else "已取消拍照",
            Toast.LENGTH_LONG
        ).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = page == SettingsPage.MAIN
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFFF7F8FA)) {
            BackHandler(enabled = page != SettingsPage.MAIN) { page = SettingsPage.MAIN }
            Column(Modifier.fillMaxSize()) {
                when (page) {
                    SettingsPage.MAIN -> SettingsTopBar("课程表设置", onDismiss) {
                        LazyColumn(
                            Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)
                        ) {
                            item { SectionLabel("基本设置") }
                            item {
                                SettingsRow(
                                    title = "开始上课时间",
                                    subtitle = "课表开始的第一天，不是开学时间",
                                    value = semesterStart.format(
                                        DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.CHINA)
                                    ),
                                    onClick = { showDatePicker = true }
                                )
                            }
                            item {
                                SettingsRow(
                                    title = "当前的周数",
                                    subtitle = "开学到现在几周，便于我们确定单双周",
                                    value = if (currentWeek <= 0) "假期中" else "第 $currentWeek 周",
                                    onClick = { showWeekPicker = true }
                                )
                            }
                            item {
                                SettingsRow(
                                    title = "本学期总周数",
                                    subtitle = "请选择本学期总共多少周",
                                    value = "${settings.totalWeeks}",
                                    onClick = { showTotalWeeks = true }
                                )
                            }
                            item {
                                SettingsToggleRow(
                                    title = "是否显示周末",
                                    subtitle = "如果周末有课程，可打开该设置",
                                    checked = settings.showWeekend,
                                    onChange = { onSettingsChange(settings.copy(showWeekend = it)) }
                                )
                            }
                            item {
                                SettingsToggleRow(
                                    title = "是否显示非本周课程",
                                    subtitle = "开启后单双周课程都可以看见哦",
                                    checked = settings.showOtherWeeks,
                                    onChange = { onSettingsChange(settings.copy(showOtherWeeks = it)) }
                                )
                            }
                            item {
                                SettingsRow(
                                    title = "课表节数设置",
                                    subtitle = "设置课程节数",
                                    value = "上午 ${settings.morningCount} · 下午 ${settings.afternoonCount} · 晚上 ${settings.eveningCount}",
                                    onClick = { showCounts = true }
                                )
                            }
                            item {
                                SettingsRow(
                                    title = "课表时间设置",
                                    subtitle = "设置课程节数，调整每节课时间",
                                    value = "",
                                    onClick = { page = SettingsPage.TIME }
                                )
                            }
                            item {
                                SettingsRow(
                                    title = "设置每周起始日",
                                    subtitle = "周日也可以作为一周的起始啦",
                                    value = if (settings.weekStartsSunday) "周日" else "周一",
                                    onClick = { showStartDay = true }
                                )
                            }
                            item { SectionDivider() }
                            item { SectionLabel("特色功能") }
                            item {
                                SettingsRow(
                                    title = "设置课程背景",
                                    subtitle = "换种风格，换种心情",
                                    value = ScheduleBackgrounds.name(settings.themeIndex),
                                    onClick = { page = SettingsPage.BACKGROUND }
                                )
                            }
                            item {
                                SettingsRow(
                                    title = "课程提醒",
                                    subtitle = "支持课前提醒、次日课程提醒",
                                    value = "",
                                    onClick = { page = SettingsPage.ADVICE }
                                )
                            }
                            item {
                                SettingsActionRow(
                                    title = "添加桌面小部件",
                                    subtitle = "可在桌面快速查看当日课程",
                                    action = "添加",
                                    onAction = {
                                        val manager = AppWidgetManager.getInstance(context)
                                        val provider = ComponentName(context, TodayCoursesWidget::class.java)
                                        if (manager.isRequestPinAppWidgetSupported) {
                                            val callback = android.app.PendingIntent.getBroadcast(
                                                context, 0,
                                                Intent(context, TodayCoursesWidget::class.java)
                                                    .putExtra("from_pin", true),
                                                android.app.PendingIntent.FLAG_IMMUTABLE
                                                    or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                            )
                                            manager.requestPinAppWidget(provider, null, callback)
                                        } else {
                                            Toast.makeText(context, "当前桌面不支持固定小部件，请到桌面小部件列表里添加", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                )
                            }
                            item {
                                SettingsActionRow(
                                    title = "添加桌面快捷方式",
                                    subtitle = "",
                                    action = "添加",
                                    onAction = {
                                        val shortcutManager =
                                            context.getSystemService(android.content.pm.ShortcutManager::class.java)
                                        if (shortcutManager != null && shortcutManager.isRequestPinShortcutSupported) {
                                            val shortcut = android.content.pm.ShortcutInfo.Builder(
                                                context, "schedule_shortcut"
                                            )
                                                .setShortLabel("课表")
                                                .setLongLabel("经贸校园通 · 课表")
                                                .setIcon(
                                                    android.graphics.drawable.Icon.createWithResource(
                                                        context,
                                                        android.R.drawable.ic_menu_my_calendar
                                                    )
                                                )
                                                .setIntent(
                                                    Intent(context, com.jmdx.campus.MainActivity::class.java)
                                                        .setAction(Intent.ACTION_VIEW)
                                                        .putExtra("tab", 1)
                                                )
                                                .build()
                                            shortcutManager.requestPinShortcut(shortcut, null)
                                        } else {
                                            Toast.makeText(context, "当前桌面不支持添加快捷方式", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                            item {
                                SettingsToggleRow(
                                    title = "语音播报课程详情",
                                    subtitle = "首页「语音播报」按钮朗读今天的课程、时间和地点",
                                    checked = settings.voiceDetails,
                                    onChange = { onSettingsChange(settings.copy(voiceDetails = it)) }
                                )
                            }
                            item { SectionDivider() }
                            item { SectionLabel("导入导出") }
                            item {
                                SettingsActionRow(
                                    title = "拍照导入",
                                    subtitle = "咔嚓一下轻松导入，智能编辑结果",
                                    action = "拍照",
                                    onAction = {
                                        val uri = newPhotoUri(context)
                                        if (uri != null) {
                                            cameraLauncher.launch(uri)
                                        } else {
                                            Toast.makeText(context, "没有可用的相机", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                            item {
                                SettingsActionRow(
                                    title = "教务网站导入",
                                    subtitle = "从河北经贸教务系统拉取本学期课表",
                                    action = "导入",
                                    onAction = onOpenJwxtLogin
                                )
                            }
                            item {
                                SettingsActionRow(
                                    title = "分享课表",
                                    subtitle = "支持分享到微信、QQ",
                                    action = "分享",
                                    onAction = { shareTimetable(context, courses, week, timetable) }
                                )
                            }
                            item { SectionDivider() }
                            item { SectionLabel("其他设置") }
                            item {
                                SettingsRow(
                                    title = "选择学历",
                                    subtitle = "本科/专科",
                                    value = settings.degree,
                                    onClick = { showDegree = true }
                                )
                            }
                            item {
                                SettingsRow(
                                    title = "开始新学期",
                                    subtitle = "点击将创建新的课表并设置当前周为第一周",
                                    value = "",
                                    onClick = { showNewSemester = true }
                                )
                            }
                        }
                    }

                    SettingsPage.TIME -> CourseTimeSettingsScreen(
                        timetable = timetable,
                        equalDuration = settings.equalDuration,
                        onEqualDurationChange = { onSettingsChange(settings.copy(equalDuration = it)) },
                        onBack = { page = SettingsPage.MAIN },
                        onSessionClick = { editingSession = it },
                        onResetAll = { onTimetableChange(Timetable.HUEB_DEFAULT) }
                    )

                    SettingsPage.BACKGROUND -> BackgroundThemeScreen(
                        selected = settings.themeIndex,
                        onSelect = { onSettingsChange(settings.copy(themeIndex = it)) },
                        onBack = { page = SettingsPage.MAIN }
                    )

                    SettingsPage.ADVICE -> CourseAdviceScreen(
                        settings = settings,
                        onSettingsChange = onSettingsChange,
                        onBack = { page = SettingsPage.MAIN },
                        onOpenMyTimetable = onDismiss
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        SemesterStartPicker(
            initial = semesterStart,
            onDismiss = { showDatePicker = false },
            onConfirm = {
                onSemesterStartChange(it)
                showDatePicker = false
            }
        )
    }

    if (showWeekPicker) {
        WheelDialog(
            title = "当前的周数",
            options = (1..settings.totalWeeks).map { "第 $it 周" },
            selectedIndex = (currentWeek - 1).coerceIn(0, settings.totalWeeks - 1),
            onDismiss = { showWeekPicker = false },
            onConfirm = {
                onSettingsChange(settings.copy(currentWeekOverride = it + 1))
                showWeekPicker = false
            }
        )
    }

    if (showTotalWeeks) {
        WheelDialog(
            title = "本学期总周数",
            options = (1..ScheduleSettings.MAX_TOTAL_WEEKS).map { "$it" },
            selectedIndex = settings.totalWeeks - 1,
            onDismiss = { showTotalWeeks = false },
            onConfirm = {
                onSettingsChange(settings.copy(totalWeeks = it + 1))
                showTotalWeeks = false
            }
        )
    }

    if (showCounts) {
        CountsDialog(
            morning = settings.morningCount,
            afternoon = settings.afternoonCount,
            evening = settings.eveningCount,
            onDismiss = { showCounts = false },
            onConfirm = { m, a, e ->
                onSettingsChange(
                    settings.copy(
                        morningCount = m,
                        afternoonCount = a,
                        eveningCount = e
                    )
                )
                showCounts = false
            }
        )
    }

    if (showStartDay) {
        WheelDialog(
            title = "一周起始日",
            options = listOf("周一", "周日"),
            selectedIndex = if (settings.weekStartsSunday) 1 else 0,
            onDismiss = { showStartDay = false },
            onConfirm = {
                onSettingsChange(settings.copy(weekStartsSunday = it == 1))
                showStartDay = false
            }
        )
    }

    if (showDegree) {
        WheelDialog(
            title = "选择学历",
            options = listOf("本科", "专科"),
            selectedIndex = if (settings.degree == "专科") 1 else 0,
            onDismiss = { showDegree = false },
            onConfirm = {
                onSettingsChange(settings.copy(degree = if (it == 1) "专科" else "本科"))
                showDegree = false
            }
        )
    }

    if (showNewSemester) {
        Dialog(onDismissRequest = { showNewSemester = false }) {
            Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
                Column(Modifier.padding(22.dp)) {
                    Text(
                        "开始新学期",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        "本学期已结束，是否创建新学期课表？",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 20.dp),
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                            color = fieldGray,
                            onClick = { showNewSemester = false }
                        ) { Box(contentAlignment = Alignment.Center) { Text("放弃", color = TextSecondary) } }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                            color = HuebBlue,
                            onClick = {
                                onStartNewSemester()
                                showNewSemester = false
                                onDismiss()
                            }
                        ) { Box(contentAlignment = Alignment.Center) { Text("继续", color = Color.White) } }
                    }
                }
            }
        }
    }

    editingSession?.let { session ->
        TimeEditDialog(
            session = session,
            onDismiss = { editingSession = null },
            onSave = { start, end ->
                onTimetableChange(
                    if (settings.equalDuration) {
                        applyEqualDuration(timetable, session.index, start, end)
                    } else {
                        timetable.withStart(session.index, start).withEnd(session.index, end)
                    }
                )
                editingSession = null
            },
            onResetAll = {
                onTimetableChange(Timetable.HUEB_DEFAULT)
                editingSession = null
            }
        )
    }
}

@Composable
private fun SettingsTopBar(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }
            Text(
                title,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
            Spacer(Modifier.width(48.dp))
        }
        content()
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 12.dp),
        fontSize = 13.sp,
        color = sectionGray
    )
}

@Composable
private fun SectionDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .height(0.5.dp)
            .background(DividerColor)
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
        if (value.isNotBlank()) {
            Text(value, fontSize = 13.sp, color = TextSecondary)
            Spacer(Modifier.width(2.dp))
        }
        Icon(
            Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = Color(0xFFC4C9D1),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
        MiniSwitch(checked = checked, onChange = onChange)
    }
}

/** 自绘开关：Material3 的 Switch 在这个尺寸下 thumb 会溢出，干脆自己画。 */
@Composable
private fun MiniSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .width(44.dp)
            .height(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) HuebBlue else Color(0xFFD9DDE3))
            .clickable { onChange(!checked) },
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .padding(horizontal = 2.dp)
                .size(20.dp)
                .background(Color.White, CircleShape)
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    action: String,
    onAction: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = pillBlueBg,
            onClick = onAction
        ) {
            Text(
                action,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                fontSize = 13.sp,
                color = HuebBlue
            )
        }
    }
}

/** 课程时间设置页：按上午 / 下午 / 晚上列出所有大节，点一下改时间。 */
@Composable
private fun CourseTimeSettingsScreen(
    timetable: Timetable,
    equalDuration: Boolean,
    onEqualDurationChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSessionClick: (TimeSlot) -> Unit,
    onResetAll: () -> Unit
) {
    val sessions = timetable.sessions
    val groups = listOf(
        "上午" to sessions.filter { it.start < "12:00" },
        "下午" to sessions.filter { it.start >= "12:00" && it.start < "19:00" },
        "晚上" to sessions.filter { it.start >= "19:00" }
    )
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "关闭", tint = TextPrimary)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Check, contentDescription = "完成", tint = TextPrimary)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 96.dp)
        ) {
            Text(
                "课程时间设置",
                modifier = Modifier.padding(start = 22.dp, top = 8.dp),
                fontSize = 26.sp,
                color = TextPrimary
            )
            SettingsToggleRow(
                title = "每节课时长相同",
                subtitle = "支持一键设置：改一节，后面的节按同样时长顺延",
                checked = equalDuration,
                onChange = onEqualDurationChange
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .height(0.5.dp)
                    .background(DividerColor)
            )
            groups.forEach { (label, group) ->
                Text(
                    label,
                    modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 4.dp),
                    fontSize = 13.sp,
                    color = sectionGray
                )
                group.forEach { slot ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSessionClick(slot) }
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "第${chineseNumber(slot.index)}节",
                            modifier = Modifier.weight(1f),
                            fontSize = 16.sp,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text("${slot.start}-${slot.end}", fontSize = 13.sp, color = TextSecondary)
                        Icon(
                            Icons.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Color(0xFFC4C9D1),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Text(
                "恢复学校默认作息",
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onResetAll() }
                    .padding(vertical = 18.dp),
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun BackgroundThemeScreen(selected: Int, onSelect: (Int) -> Unit, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }
            Text(
                "设置课程背景",
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
            Spacer(Modifier.width(48.dp))
        }
        LazyColumn(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 22.dp, end = 22.dp, top = 8.dp, bottom = 96.dp
            )
        ) {
            item {
                Text("默认", fontSize = 13.sp, color = sectionGray, modifier = Modifier.padding(vertical = 8.dp))
            }
            item {
                ThemeCard(0, selected, onSelect, height = 200.dp)
            }
            item {
                Text(
                    "浅色主题",
                    fontSize = 13.sp,
                    color = sectionGray,
                    modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
                )
            }
            items(count = ScheduleBackgrounds.all.size - 1) { index ->
                ThemeCard(index + 1, selected, onSelect, height = 150.dp)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ThemeCard(index: Int, selected: Int, onSelect: (Int) -> Unit, height: androidx.compose.ui.unit.Dp) {
    val brush = ScheduleBackgrounds.brush(index)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .border(
                width = if (selected == index) 2.dp else 0.5.dp,
                color = if (selected == index) HuebBlue else DividerColor,
                shape = RoundedCornerShape(10.dp)
            )
            .background(brush, RoundedCornerShape(10.dp))
            .clickable { onSelect(index) }
    ) {
        Text(
            ScheduleBackgrounds.name(index),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            fontSize = 14.sp,
            color = TextPrimary.copy(alpha = 0.75f)
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .size(22.dp)
                .background(
                    if (selected == index) HuebBlue else Color.White.copy(alpha = 0.8f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected == index) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(Color.White, CircleShape)
                )
            }
        }
    }
}

/** 课程建议页（课程提醒点进来）。 */
@Composable
private fun CourseAdviceScreen(
    settings: ScheduleSettings,
    onSettingsChange: (ScheduleSettings) -> Unit,
    onBack: () -> Unit,
    onOpenMyTimetable: () -> Unit
) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }
            Spacer(Modifier.width(48.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 96.dp)
        ) {
            Text("课程建议", fontSize = 26.sp, color = TextPrimary, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF2F8DF5), Color(0xFF6AA9FF))
                        ),
                        RoundedCornerShape(16.dp)
                    )
                    .padding(18.dp)
            ) {
                Column {
                    Box(
                        Modifier
                            .size(38.dp)
                            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                    )
                    Text(
                        "课程建议",
                        modifier = Modifier.padding(top = 14.dp),
                        fontSize = 17.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "提供及时的课程信息和操作建议，如上课静音等。经贸校园通帮忙，课前不慌",
                        modifier = Modifier.padding(top = 6.dp),
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.9f),
                        lineHeight = 19.sp
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                SettingsToggleRow(
                    title = "开启建议",
                    subtitle = "",
                    checked = settings.adviceEnabled,
                    onChange = { onSettingsChange(settings.copy(adviceEnabled = it)) }
                )
            }
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                Column {
                    SettingsToggleRow(
                        title = "下节课建议",
                        subtitle = "上课前 20 分钟发通知，带上课程、时间和教室",
                        checked = settings.nextClassAdvice,
                        onChange = { onSettingsChange(settings.copy(nextClassAdvice = it)) }
                    )
                    SettingsToggleRow(
                        title = "次日课程建议",
                        subtitle = "当天 21:00 汇总第二天的课程，方便定闹钟",
                        checked = settings.tomorrowAdvice,
                        onChange = { onSettingsChange(settings.copy(tomorrowAdvice = it)) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "提醒由本机定时发出，不上传课表；每次打开应用会自动续排未来 3 天。",
                fontSize = 11.sp,
                color = TextSecondary
            )
            TextButton(
                onClick = { CourseReminderScheduler.sendTestNotification(context) },
                contentPadding = PaddingValues(horizontal = 0.dp)
            ) {
                Text("发一条测试提醒", fontSize = 12.sp, color = HuebBlue)
            }
            Spacer(Modifier.height(18.dp))
            Text("课程信息", fontSize = 13.sp, color = sectionGray, modifier = Modifier.padding(bottom = 8.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                SettingsRow(
                    title = "我的课程表",
                    subtitle = "",
                    value = "${settings.totalWeeks} 周",
                    onClick = onOpenMyTimetable
                )
            }
        }
    }
}

/** 底部滚轮弹窗，样式照着小爱的白色圆角面板。 */
@Composable
private fun WheelDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var selected by remember(title) { mutableStateOf(selectedIndex.coerceIn(0, options.lastIndex)) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true)
    ) {
        Box(Modifier.fillMaxSize()) {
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
                        .padding(top = 22.dp, bottom = 100.dp)
                ) {
                    Text(
                        title,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        fontSize = 18.sp,
                        color = TextPrimary
                    )
                    LazyColumn(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .height(220.dp),
                        state = rememberLazyListState(
                            initialFirstVisibleItemIndex = (selected - 2).coerceAtLeast(0)
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(count = options.size) { index ->
                            Text(
                                options[index],
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selected = index }
                                    .padding(vertical = 12.dp),
                                textAlign = TextAlign.Center,
                                fontSize = if (selected == index) 21.sp else 16.sp,
                                fontWeight = if (selected == index) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected == index) HuebBlue else Color(0xFFB7BCC4)
                            )
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                            color = fieldGray,
                            onClick = onDismiss
                        ) { Box(contentAlignment = Alignment.Center) { Text("取消", color = TextSecondary) } }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                            color = HuebBlue,
                            onClick = { onConfirm(selected) }
                        ) { Box(contentAlignment = Alignment.Center) { Text("确定", color = Color.White) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountsDialog(
    morning: Int,
    afternoon: Int,
    evening: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int, Int) -> Unit
) {
    var m by remember { mutableStateOf(morning) }
    var a by remember { mutableStateOf(afternoon) }
    var e by remember { mutableStateOf(evening) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true)
    ) {
        Box(Modifier.fillMaxSize()) {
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
                        .padding(top = 22.dp, bottom = 100.dp)
                ) {
                    Text(
                        "课表节数设置",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        fontSize = 18.sp,
                        color = TextPrimary
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 30.dp, vertical = 12.dp)
                    ) {
                        CountColumn("上午", 1..5, m, { m = it }, Modifier.weight(1f))
                        CountColumn("下午", 0..5, a, { a = it }, Modifier.weight(1f))
                        CountColumn("晚上", 0..4, e, { e = it }, Modifier.weight(1f))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                            color = fieldGray,
                            onClick = onDismiss
                        ) { Box(contentAlignment = Alignment.Center) { Text("取消", color = TextSecondary) } }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                            color = HuebBlue,
                            onClick = { onConfirm(m, a, e) }
                        ) { Box(contentAlignment = Alignment.Center) { Text("确定", color = Color.White) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountColumn(
    label: String,
    range: IntRange,
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(bottom = 4.dp))
        range.forEach { number ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clickable { onChange(number) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "$number",
                    textAlign = TextAlign.Center,
                    fontSize = if (value == number) 22.sp else 16.sp,
                    color = if (value == number) HuebBlue else Color(0xFFB7BCC4),
                    fontWeight = if (value == number) FontWeight.Medium else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun SemesterStartPicker(initial: LocalDate, onDismiss: () -> Unit, onConfirm: (LocalDate) -> Unit) {
    var year by remember { mutableIntStateOf(initial.year) }
    var month by remember { mutableIntStateOf(initial.monthValue) }
    var day by remember { mutableIntStateOf(initial.dayOfMonth) }
    val maxDay = remember(year, month) { YearMonth.of(year, month).lengthOfMonth() }
    LaunchedEffect(maxDay) { if (day > maxDay) day = maxDay }
    val thisYear = LocalDate.now().year

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true)
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onDismiss() }
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { },
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = Color.White
            ) {
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 100.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("选择开始上课时间", fontSize = 16.sp, color = TextPrimary)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WheelColumn(2020, thisYear + 3, year, { "$it" }, { year = it }, Modifier.weight(1f))
                        WheelColumn(1, 12, month, { "${it}月" }, { month = it }, Modifier.weight(1f))
                        WheelColumn(1, maxDay, day, { "${it}日" }, { day = it }, Modifier.weight(1f))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                            color = fieldGray,
                            onClick = onDismiss
                        ) { Box(contentAlignment = Alignment.Center) { Text("取消", color = TextSecondary) } }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                            color = HuebBlue,
                            onClick = { onConfirm(LocalDate.of(year, month, day)) }
                        ) { Box(contentAlignment = Alignment.Center) { Text("确定", color = Color.White) } }
                    }
                }
            }
        }
    }
}

/** 仿小米课表的滚轮列：NumberPicker 包一层，选中值走外部状态。 */
@Composable
private fun WheelColumn(
    min: Int,
    max: Int,
    value: Int,
    format: (Int) -> String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier.height(150.dp),
        factory = { ctx ->
            NumberPicker(ctx).apply {
                this.minValue = min
                this.maxValue = max
                wrapSelectorWheel = true
                descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
                displayedValues = Array(max - min + 1) { format(it + min) }
                this.value = value.coerceIn(min, max)
                setOnValueChangedListener { _, _, newVal -> if (newVal != value) onChange(newVal) }
            }
        },
        update = { picker ->
            picker.minValue = min
            picker.maxValue = max
            val labels = Array(max - min + 1) { format(it + min) }
            if (picker.displayedValues?.toList() != labels.toList()) {
                picker.displayedValues = null
                picker.displayedValues = labels
            }
            val target = value.coerceIn(min, max)
            if (picker.value != target) picker.value = target
        }
    )
}

private fun chineseNumber(index: Int): String = when (index) {
    1 -> "一"; 2 -> "二"; 3 -> "三"; 4 -> "四"; 5 -> "五"
    6 -> "六"; 7 -> "七"; 8 -> "八"; 9 -> "九"; 10 -> "十"
    else -> "$index"
}

/** 每节课时长相同时：改一节后，同段后面的节按同样时长、10 分钟课间顺延。 */
private fun applyEqualDuration(
    timetable: Timetable,
    index: Int,
    start: String,
    end: String
): Timetable {
    val periodOf = { startTime: String ->
        when {
            startTime < "12:00" -> 0
            startTime < "19:00" -> 1
            else -> 2
        }
    }
    val target = timetable.sessions.firstOrNull { it.index == index } ?: return timetable
    val duration = minutes(end) - minutes(start)
    if (duration <= 0) return timetable
    var result = timetable.withStart(index, start).withEnd(index, end)
    val period = periodOf(target.start)
    var previousEnd = end
    var nextIndex = index + 1
    while (true) {
        val session = result.sessions.firstOrNull { it.index == nextIndex } ?: break
        if (periodOf(session.start) != period) break
        val newStart = addMinutes(previousEnd, 10)
        val newEnd = addMinutes(newStart, duration)
        result = result.withStart(nextIndex, newStart).withEnd(nextIndex, newEnd)
        previousEnd = newEnd
        nextIndex += 1
    }
    return result
}

private fun minutes(value: String): Int {
    val parts = value.split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return hour * 60 + minute
}

private fun addMinutes(value: String, delta: Int): String {
    val total = (minutes(value) + delta).coerceIn(0, 24 * 60 - 1)
    return String.format(Locale.CHINA, "%02d:%02d", total / 60, total % 60)
}

/** 拍照导入：先占一个 MediaStore 图片 Uri，再把相机写进去，不需要额外存储权限。 */
private fun newPhotoUri(context: Context): Uri? = runCatching {
    val values = ContentValues().apply {
        put(
            MediaStore.Images.Media.DISPLAY_NAME,
            "timetable_${System.currentTimeMillis()}.jpg"
        )
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
    }
    context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
}.getOrNull()

/** 分享课表：拼成一段文字，走系统分享面板（微信 / QQ 都能选）。 */
fun shareTimetable(context: Context, courses: List<Course>, week: Int, timetable: Timetable) {
    val active = courses.filter { it.isActive(week) }.sortedWith(
        compareBy({ it.dayOfWeek }, { it.startSlot })
    )
    val builder = StringBuilder("【经贸校园通】第 $week 周课表\n")
    if (active.isEmpty()) {
        builder.append("本周没有课\n")
    } else {
        active.forEach { course ->
            val day = dayNames.getOrElse(course.dayOfWeek - 1) { "" }
            val time = timetable.timeRange(course.startSlot, course.endSlot)
            builder.append("$day $time ${course.name}")
            if (course.location.isNotBlank()) builder.append(" @${course.location}")
            builder.append("\n")
        }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, builder.toString())
    }
    context.startActivity(Intent.createChooser(intent, "分享课表"))
}
