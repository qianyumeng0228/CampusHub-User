package com.jmdx.campus.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.core.model.Timetable
import com.jmdx.campus.core.time.WeekCalculator
import com.jmdx.campus.data.course.CourseRepository
import com.jmdx.campus.data.course.CourseStore
import com.jmdx.campus.data.course.JwxtSession
import com.jmdx.campus.data.profile.HuebProfile
import com.jmdx.campus.data.reminder.CourseReminderScheduler
import com.jmdx.campus.data.settings.ScheduleSettings
import com.jmdx.campus.data.settings.SettingsStore
import com.jmdx.campus.ui.calendar.AcademicCalendarDialog
import com.jmdx.campus.ui.card.OneCardActivity
import com.jmdx.campus.ui.home.HomeScreen
import com.jmdx.campus.data.webvpn.CampusWebVpn
import com.jmdx.campus.ui.library.LibraryActivity
import com.jmdx.campus.ui.library.WebVpnWebActivity
import com.jmdx.campus.ui.life.LifeScreen
import com.jmdx.campus.ui.courier.CourierActivity
import com.jmdx.campus.ui.login.JwxtLoginActivity
import com.jmdx.campus.ui.profile.ProfileScreen
import com.jmdx.campus.ui.schedule.ScheduleScreen
import com.jmdx.campus.ui.tools.ToolsScreen
import com.jmdx.campus.ui.water.WaterCardActivity
import com.jmdx.campus.ui.web.JwxtWebActivity
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@Composable
fun CampusApp(initialTab: Int = 0) {
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    val store = remember { CourseStore(context) }
    val repository = remember { CourseRepository(store) }

    var semesterStart by remember {
        mutableStateOf(
            runCatching { LocalDate.parse(settings.semesterStart) }
                .getOrDefault(LocalDate.parse(HuebProfile.SEMESTER_START))
        )
    }
    var scheduleSettings by remember { mutableStateOf(settings.loadScheduleSettings()) }

    val autoWeek = remember(semesterStart) { WeekCalculator.currentWeek(semesterStart) }
    val week = if (scheduleSettings.currentWeekOverride > 0) {
        scheduleSettings.currentWeekOverride
    } else {
        autoWeek
    }
    val scope = rememberCoroutineScope()

    var timetable by remember {
        mutableStateOf(Timetable.fromJson(settings.timetableJson) ?: Timetable.HUEB_DEFAULT)
    }

    var courses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 4)) }
    var dataVersion by remember { mutableIntStateOf(0) }
    var showCalendar by remember { mutableStateOf(false) }

    val openWeb: (String, String) -> Unit = { url, title ->
        val target = if (CampusWebVpn.isJwxt(url)) CampusWebVpn.mapJwxt(url) else url
        if (CampusWebVpn.isWebVpn(target)) {
            context.startActivity(WebVpnWebActivity.intent(context, target, title))
        } else {
            context.startActivity(JwxtWebActivity.intent(context, target, title))
        }
    }

    val openOneCard: () -> Unit = {
        context.startActivity(OneCardActivity.intent(context))
    }

    val openLibrary: () -> Unit = {
        context.startActivity(LibraryActivity.intent(context))
    }

    val loginLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            dataVersion += 1
            selectedTab = 1
        }
    }

    LaunchedEffect(week, dataVersion) {
        courses = repository.allCourses()
    }

    LaunchedEffect(courses, scheduleSettings, semesterStart, timetable) {
        if (courses.isNotEmpty()) {
            CourseReminderScheduler.refresh(
                context = context,
                courses = courses,
                timetable = timetable,
                settings = scheduleSettings,
                semesterStart = semesterStart
            )
        }
    }

    val loggedIn = remember(dataVersion) { JwxtSession.isLoggedIn() }
    val syncedCount = remember(dataVersion) { repository.courseCount() }
    val semesterLabel = remember(dataVersion) { store.semesterLabel() }
    val studentLabel = remember(dataVersion) { store.studentLabel() }
    val lastSync = remember(dataVersion) { store.lastSyncText() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { CampusBottomBar(selectedTab) { selectedTab = it } }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> HomeScreen(
                    week = week,
                    courses = courses,
                    realData = syncedCount > 0,
                    timetable = timetable,
                    settings = scheduleSettings,
                    semesterStart = semesterStart,
                    onOpenUrl = openWeb,
                    onOpenLife = { selectedTab = 2 },
                    onOpenOneCard = openOneCard,
                    onOpenCalendar = { showCalendar = true },
                    onOpenBathroom = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.bathroom.BathroomActivity::class.java))
                    }
                )
                1 -> ScheduleScreen(
                    timetable = timetable,
                    week = week,
                    courses = courses,
                    semesterStart = semesterStart,
                    settings = scheduleSettings,
                    onTimetableChange = { newTimetable ->
                        timetable = newTimetable
                        settings.timetableJson = newTimetable.toJson()
                    },
                    onSettingsChange = { newSettings ->
                        scheduleSettings = newSettings
                        settings.saveScheduleSettings(newSettings)
                    },
                    onSemesterStartChange = { date ->
                        semesterStart = date
                        settings.semesterStart = date.toString()
                    },
                    onStartNewSemester = {
                        val today = LocalDate.now()
                            .with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                        semesterStart = today
                        settings.semesterStart = today.toString()
                        val reset = scheduleSettings.copy(currentWeekOverride = 1)
                        scheduleSettings = reset
                        settings.saveScheduleSettings(reset)
                    },
                    onOpenJwxtLogin = {
                        loginLauncher.launch(
                            Intent(context, JwxtLoginActivity::class.java)
                        )
                    },
                    onSaveCourse = { course, originId ->
                        scope.launch {
                            repository.upsertCustom(course)
                            if (originId != null) repository.hideSynced(originId)
                            dataVersion += 1
                        }
                    },
                    onDeleteCustom = { id ->
                        scope.launch {
                            repository.deleteCustom(id)
                            dataVersion += 1
                        }
                    },
                    onHideSynced = { id ->
                        scope.launch {
                            repository.hideSynced(id)
                            dataVersion += 1
                        }
                    }
                )
                2 -> LifeScreen(
                    onOpenUrl = openWeb,
                    onOpenWaterCard = {
                        context.startActivity(Intent(context, WaterCardActivity::class.java))
                    },
                    onOpenOneCard = openOneCard,
                    onOpenLibrary = openLibrary,
                    onOpenCourier = {
                        context.startActivity(Intent(context, CourierActivity::class.java))
                    },
                    onOpenBathroom = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.bathroom.BathroomActivity::class.java))
                    },
                    onOpenLaundry = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.bathroom.LaundryActivity::class.java))
                    },
                    onOpenBodyTest = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.bodytest.BodyTestActivity::class.java))
                    },
                    onOpenCampusRun = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.run.CampusRunActivity::class.java))
                    },
                    onOpenSeat = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.seat.SeatActivity::class.java))
                    }
                )
                3 -> ToolsScreen(onOpenLibrary = openLibrary)
                else -> ProfileScreen(
                    loggedIn = loggedIn,
                    courseCount = syncedCount,
                    semesterLabel = semesterLabel,
                    studentLabel = studentLabel,
                    lastSync = lastSync,
                    onOpenLogin = {
                        loginLauncher.launch(
                            Intent(context, JwxtLoginActivity::class.java)
                        )
                    },
                    onOpenUrl = openWeb,
                    onOpenGpa = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.gpa.GpaActivity::class.java))
                    },
                    onOpenBathroom = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.bathroom.BathroomActivity::class.java))
                    },
                    onOpenCookieBackup = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.cookie.CookieBackupActivity::class.java))
                    },
                    onOpenAccount = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.account.AccountActivity::class.java))
                    },
                    onOpenMembership = {
                        context.startActivity(Intent(context, com.jmdx.campus.ui.membership.MembershipActivity::class.java))
                    }
                )
            }
        }
    }

    if (showCalendar) {
        AcademicCalendarDialog(
            semesterStart = semesterStart,
            totalWeeks = scheduleSettings.totalWeeks,
            currentWeek = week,
            onDismiss = { showCalendar = false }
        )
    }
}

@Composable
private fun CampusBottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("首页", "课表", "生活", "工具", "我的")
    Surface(color = Color.White, tonalElevation = 0.dp, shadowElevation = 8.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(58.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            labels.forEachIndexed { index, label ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected == index) MaterialTheme.colorScheme.primary
                                else Color.Transparent
                            )
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected == index) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
