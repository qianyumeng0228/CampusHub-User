package com.jmdx.campus.ui.run

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.stailin.StailinAccount
import com.jmdx.campus.data.stailin.StailinApi
import com.jmdx.campus.data.stailin.StailinAuthApi
import com.jmdx.campus.data.stailin.StailinAutoRunner
import com.jmdx.campus.data.stailin.StailinDashboard
import com.jmdx.campus.data.stailin.StailinHistoryItem
import com.jmdx.campus.data.stailin.StailinLine
import com.jmdx.campus.data.stailin.StailinQrSession
import com.jmdx.campus.data.stailin.StailinStore
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class CampusRunActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            CampusTheme {
                CampusRunScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun CampusRunScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var token by remember { mutableStateOf(StailinStore.token(context)) }
    var draft by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var dashboard by remember { mutableStateOf<StailinDashboard?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var authSession by remember { mutableStateOf<StailinQrSession?>(null) }
    var authLoading by remember { mutableStateOf(false) }
    var authStatus by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf<String?>(null) }
    var autoRunning by remember { mutableStateOf(false) }
    var autoMessage by remember { mutableStateOf("") }
    var autoJob by remember { mutableStateOf<Job?>(null) }
    var accounts by remember { mutableStateOf(StailinStore.accounts(context)) }
    var showAccounts by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun startAuth(clearExisting: Boolean = false) {
        if (authLoading) return
        if (clearExisting) {
            StailinStore.clearToken(context)
            token = ""
        }
        authError = null
        authSession = null
        authLoading = true
        authStatus = "正在生成二维码…"
        scope.launch {
            val result = withContext(Dispatchers.IO) { StailinAuthApi.createSession() }
            result.onSuccess { session ->
                authSession = session
                authLoading = false
                authStatus = "等待微信扫码"
            }.onFailure {
                authLoading = false
                authStatus = ""
                authError = it.message ?: "生成二维码失败"
            }
        }
    }

    fun cancelAuth() {
        authSession = null
        authLoading = false
        authStatus = ""
        authError = null
    }

    LaunchedEffect(authSession?.sessionId) {
        val session = authSession ?: return@LaunchedEffect
        while (true) {
            delay(2_000)
            val result = withContext(Dispatchers.IO) { StailinAuthApi.pollSession(session.sessionId) }
            val state = result.getOrNull()
            if (state == null) {
                authSession = null
                authLoading = false
                authStatus = ""
                authError = result.exceptionOrNull()?.message ?: "扫码服务连接失败"
                return@LaunchedEffect
            }
            when (state.status) {
                "pending" -> authStatus = "等待微信扫码"
                "scanned", "authorized", "confirmed" -> authStatus = "已扫码，请在微信中确认"
                "done" -> {
                    val newToken = state.token.orEmpty().trim()
                    if (!newToken.matches(Regex("[0-9a-fA-F]{32}"))) {
                        authSession = null
                        authLoading = false
                        authStatus = ""
                        authError = "服务端返回的 token 格式不正确"
                        return@LaunchedEffect
                    }
                    StailinStore.saveToken(context, newToken)
                    token = newToken
                    authSession = null
                    authLoading = false
                    authStatus = ""
                    authError = null
                    refreshKey += 1
                    Toast.makeText(context, "微信授权成功", Toast.LENGTH_SHORT).show()
                    return@LaunchedEffect
                }
                "expired", "cancelled" -> {
                    authSession = null
                    authLoading = false
                    authStatus = ""
                    authError = "二维码已过期，请重新生成"
                    return@LaunchedEffect
                }
                "error" -> {
                    authSession = null
                    authLoading = false
                    authStatus = ""
                    authError = state.error ?: "微信授权失败"
                    return@LaunchedEffect
                }
                else -> authStatus = "等待微信扫码"
            }
        }
    }

    LaunchedEffect(token, refreshKey) {
        if (token.isBlank()) {
            dashboard = null
            loading = false
            error = null
            return@LaunchedEffect
        }
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) { StailinApi.fetchDashboard(token) }
        result.onSuccess {
            dashboard = it
            it.user?.let { user ->
                StailinStore.upsertAccount(
                    context,
                    StailinAccount(
                        token = token,
                        name = user.name,
                        studentId = user.studentId,
                        stationName = user.stationName,
                    )
                )
                accounts = StailinStore.accounts(context)
            }
        }.onFailure {
            error = it.message ?: "读取校园跑数据失败"
        }
        loading = false
    }

    fun saveToken() {
        val cleaned = draft.trim()
        if (!cleaned.matches(Regex("[0-9a-fA-F]{32}"))) {
            Toast.makeText(context, "token 应为 32 位十六进制字符串", Toast.LENGTH_SHORT).show()
            return
        }
        StailinStore.saveToken(context, cleaned)
        token = cleaned
        editing = false
        refreshKey += 1
    }

    fun logoutCurrentAccount() {
        autoJob?.cancel()
        autoJob = null
        autoRunning = false
        autoMessage = ""
        StailinStore.removeAccount(context, token)
        accounts = StailinStore.accounts(context)
        token = StailinStore.token(context)
        draft = ""
        editing = false
        dashboard = null
        error = null
        refreshKey += 1
        if (token.isBlank()) startAuth(clearExisting = true)
    }

    fun selectAccount(account: StailinAccount) {
        autoJob?.cancel()
        autoJob = null
        autoRunning = false
        StailinStore.setActive(context, account.token)
        token = account.token
        dashboard = null
        error = null
        refreshKey += 1
        showAccounts = false
    }

    fun startAutoRun() {
        if (autoRunning) return
        val currentToken = token.ifBlank { StailinStore.token(context) }
        if (currentToken.isBlank()) {
            Toast.makeText(context, "先完成微信扫码授权", Toast.LENGTH_SHORT).show()
            return
        }
        val snapshot = dashboard
        if (snapshot == null) {
            Toast.makeText(context, "数据还没加载完，稍后再试", Toast.LENGTH_SHORT).show()
            return
        }
        autoRunning = true
        autoMessage = "正在准备今日路线…"
        autoJob = scope.launch {
            try {
                var line = snapshot.line
                if (line == null) {
                    autoMessage = "今日没有路线，正在生成…"
                    val generated = withContext(Dispatchers.IO) {
                        StailinApi.generateLine(currentToken, snapshot.centerLat, snapshot.centerLng)
                    }
                    if (generated.isFailure) {
                        autoMessage = "生成路线失败：${generated.exceptionOrNull()?.message ?: "未知错误"}"
                        return@launch
                    }
                    delay(1_200)
                    val refreshed = withContext(Dispatchers.IO) { StailinApi.fetchDashboard(currentToken) }
                    val newDashboard = refreshed.getOrNull()
                    if (newDashboard == null) {
                        autoMessage = "读取路线失败：${refreshed.exceptionOrNull()?.message ?: "未知错误"}"
                        return@launch
                    }
                    dashboard = newDashboard
                    line = newDashboard.line
                }
                if (line == null) {
                    autoMessage = "服务端没有返回今日路线"
                    return@launch
                }

                val result = StailinAutoRunner.run(
                    currentToken,
                    line,
                    speedMinKmh = 7.0,
                    speedMaxKmh = 12.0,
                    minPaceMinPerKm = snapshot.minPace,
                    maxPaceMinPerKm = snapshot.maxPace
                ) { progress ->
                    autoMessage = progress.message
                    if (progress.checked) {
                        val currentDashboard = dashboard
                        val currentLine = currentDashboard?.line
                        if (currentDashboard != null && currentLine != null) {
                            val updatedPoints = currentLine.points.mapIndexed { index, point ->
                                if (index == progress.current - 1) point.copy(done = true) else point
                            }
                            dashboard = currentDashboard.copy(
                                line = currentLine.copy(
                                    clockIn = (currentLine.clockIn + 1).coerceAtMost(currentLine.clockInTotal),
                                    points = updatedPoints
                                )
                            )
                        }
                    }
                }
                if (result.isSuccess) {
                    autoMessage = "已完成自动打卡，正在刷新…"
                    val refreshed = withContext(Dispatchers.IO) { StailinApi.fetchDashboard(currentToken) }
                    refreshed.onSuccess { dashboard = it }
                    Toast.makeText(context, "今日路线自动打卡完成", Toast.LENGTH_SHORT).show()
                } else {
                    autoMessage = "自动打卡失败：${result.exceptionOrNull()?.message ?: "未知错误"}"
                }
            } finally {
                autoRunning = false
            }
        }
    }

    fun cancelAutoRun() {
        autoJob?.cancel()
        autoJob = null
        autoRunning = false
        autoMessage = "已取消自动打卡"
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(PageBackground)
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(Color.White)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) {
                Text("←", fontSize = 22.sp, color = HuebBlue)
            }
            Column(Modifier.weight(1f)) {
                Text("校园跑", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text("河北经贸大学 · 斯泰麟运动", fontSize = 11.sp, color = TextSecondary)
            }
            if (token.isNotBlank() && !editing) {
                TextButton(onClick = { refreshKey += 1 }) {
                    Text("刷新", fontSize = 12.sp, color = HuebBlue)
                }
                TextButton(onClick = { showAccounts = true }) {
                    Text("账号", fontSize = 12.sp, color = TextSecondary)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (authLoading || authSession != null || authError != null) {
                item {
                    QrAuthCard(
                        session = authSession,
                        loading = authLoading,
                        status = authStatus,
                        error = authError,
                        onRetry = { startAuth() },
                        onCancel = { cancelAuth() }
                    )
                }
            } else if (editing) {
                item {
                    TokenCard(
                        tokenExists = token.isNotBlank(),
                        draft = draft,
                        onDraftChange = { draft = it },
                        onSave = { saveToken() },
                        onPaste = {
                            val text = clipboardText(context)
                            if (text.isBlank()) {
                                Toast.makeText(context, "剪贴板里没有文字", Toast.LENGTH_SHORT).show()
                            } else {
                                draft = text
                            }
                        },
                        onCancel = {
                            editing = false
                            draft = ""
                        },
                        onOpenMiniProgram = { openStailin(context) }
                    )
                }
            } else if (token.isBlank()) {
                item {
                    GuestCard(
                        onStartAuth = { startAuth() },
                        onOpenMiniProgram = { openStailin(context) },
                        onAdvanced = { editing = true }
                    )
                }
            } else {
                item {
                    RunHeaderCard(
                        name = dashboard?.user?.name,
                        studentId = dashboard?.user?.studentId,
                        stationName = dashboard?.user?.stationName
                    )
                }

                if (loading) {
                    item { LoadingCard() }
                }

                error?.let { message ->
                    item {
                        ErrorCard(
                            message = message,
                            onRetry = { refreshKey += 1 },
                            onScanAuth = { startAuth(clearExisting = true) },
                            onEditToken = {
                                draft = ""
                                editing = true
                            },
                            onOpenMiniProgram = { openStailin(context) }
                        )
                    }
                }

                dashboard?.user?.let { user ->
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricCard("累计里程", String.format(Locale.US, "%.1f km", user.totalKm), Modifier.weight(1f))
                            MetricCard("跑步次数", "${user.runCount} 次", Modifier.weight(1f))
                            MetricCard("运动天数", "${user.activeDays} 天", Modifier.weight(1f))
                        }
                    }
                }

                if (!loading && dashboard != null) {
                    item {
                        TodayLineCard(
                            line = dashboard?.line,
                            onOpenMiniProgram = { openStailin(context) }
                        )
                    }
                    item {
                        AutoRunCard(
                            line = dashboard?.line,
                            running = autoRunning,
                            message = autoMessage,
                            onStart = { startAutoRun() },
                            onCancel = { cancelAutoRun() }
                        )
                    }
                    item {
                        HistoryCard(dashboard?.history.orEmpty())
                    }
                }

                item {
                    MiniProgramCard(onOpenMiniProgram = { openStailin(context) })
                }

                item {
                    Text(
                        "数据来自斯泰麟运动服务端。自动打卡按今日路线的真实点位顺序逐个提交，使用当前微信授权账号；跑步与打卡结果以服务端为准。",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }

    if (showAccounts) {
        AccountSwitcherDialog(
            accounts = accounts,
            activeToken = token,
            onSelect = { selectAccount(it) },
            onAdd = {
                showAccounts = false
                startAuth(clearExisting = false)
            },
            onLogout = {
                showAccounts = false
                logoutCurrentAccount()
            },
            onDismiss = { showAccounts = false },
        )
    }
}

@Composable
private fun AccountSwitcherDialog(
    accounts: List<StailinAccount>,
    activeToken: String,
    onSelect: (StailinAccount) -> Unit,
    onAdd: () -> Unit,
    onLogout: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("账号管理", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (accounts.isEmpty()) {
                    Text("还没有已登录账号", fontSize = 13.sp, color = TextSecondary)
                } else {
                    accounts.forEach { account ->
                        val active = account.token == activeToken
                        TextButton(
                            onClick = { onSelect(account) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    (account.name.ifBlank { "未命名账号" }) + if (active) "（当前）" else "",
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) HuebBlue else TextPrimary
                                )
                                Text(
                                    account.studentId.ifBlank { "斯泰麟运动账号" },
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAdd) { Text("添加账号", color = HuebBlue) }
        },
        dismissButton = {
            TextButton(onClick = onLogout) { Text("退出当前账号", color = Color(0xFFB3261E)) }
        }
    )
}

@Composable
private fun GuestCard(
    onStartAuth: () -> Unit,
    onOpenMiniProgram: () -> Unit,
    onAdvanced: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("微信扫码授权", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(7.dp))
            Text(
                "不用找 token。点下方按钮生成二维码，用微信扫码并在小程序里确认后，本机自动保存登录态，之后可查看数据并一键跑完今日路线。",
                fontSize = 13.sp,
                color = TextSecondary,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onStartAuth,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = HuebBlue)
            ) {
                Text("微信扫码授权", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "二维码 5 分钟内有效；授权后可查看今日路线、最近记录，并按路线自动打卡。",
                fontSize = 11.sp,
                color = TextSecondary,
                lineHeight = 17.sp
            )
            TextButton(onClick = onOpenMiniProgram, modifier = Modifier.padding(top = 2.dp)) {
                Text("打开微信小程序", fontSize = 12.sp, color = HuebBlue)
            }
            TextButton(onClick = onAdvanced) {
                Text("高级：导入开发者 token", fontSize = 12.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun QrAuthCard(
    session: StailinQrSession?,
    loading: Boolean,
    status: String,
    error: String?,
    onRetry: () -> Unit,
    onCancel: () -> Unit
) {
    val qr = remember(session?.imageBase64) {
        session?.imageBase64?.let(::decodeQrBitmap)
    }
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("微信扫码授权", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                "用微信扫描下方二维码，并在「斯泰麟运动」小程序里确认登录。二维码 5 分钟内有效。",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(14.dp))

            when {
                loading -> {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp, color = HuebBlue)
                    Spacer(Modifier.height(10.dp))
                    Text("正在生成二维码…", fontSize = 13.sp, color = TextSecondary)
                }
                session != null && qr != null -> {
                    Image(
                        bitmap = qr,
                        contentDescription = "斯泰麟运动微信授权二维码",
                        modifier = Modifier.size(220.dp),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        status.ifBlank { "等待微信扫码" },
                        fontSize = 13.sp,
                        color = if (status.startsWith("已扫码")) HuebBlue else TextSecondary,
                        fontWeight = if (status.startsWith("已扫码")) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
                session != null -> {
                    Text("二维码图片解析失败", fontSize = 13.sp, color = Color(0xFF9A3412))
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onRetry, shape = RoundedCornerShape(22.dp)) {
                        Text("重新生成二维码", fontSize = 13.sp)
                    }
                }
                error != null -> {
                    Text(error, fontSize = 13.sp, color = Color(0xFF9A3412), lineHeight = 19.sp)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onRetry, shape = RoundedCornerShape(22.dp)) {
                        Text("重新生成二维码", fontSize = 13.sp)
                    }
                }
                else -> {
                    Text("正在准备扫码会话…", fontSize = 13.sp, color = TextSecondary)
                }
            }

            Spacer(Modifier.height(2.dp))
            TextButton(onClick = onCancel) {
                Text("取消", fontSize = 12.sp, color = TextSecondary)
            }
        }
    }
}

private fun decodeQrBitmap(dataUri: String): ImageBitmap? {
    val raw = dataUri.substringAfter("base64,", dataUri)
    val bytes = runCatching { Base64.decode(raw, Base64.DEFAULT) }.getOrNull() ?: return null
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    return bitmap.asImageBitmap()
}

@Composable
private fun RunHeaderCard(name: String?, studentId: String?, stationName: String?) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        name?.takeIf { it.isNotBlank() } ?: "校园跑",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        if (studentId.isNullOrBlank()) {
                            stationName?.takeIf { it.isNotBlank() } ?: "河北经贸大学"
                        } else {
                            "${stationName?.takeIf { it.isNotBlank() } ?: "河北经贸大学"} · 学号 ${maskId(studentId)}"
                        },
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                Box(
                    Modifier
                        .background(HuebBlueLight, RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("已授权", fontSize = 11.sp, color = HuebBlue, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "数据来自「斯泰麟运动」小程序；今日路线、打卡点和历史记录以服务端为准。",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Text(label, fontSize = 11.sp, color = TextSecondary)
            Spacer(Modifier.height(5.dp))
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = HuebBlue)
        }
    }
}

@Composable
private fun TodayLineCard(line: StailinLine?, onOpenMiniProgram: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("今日路线", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(Modifier.weight(1f))
                if (line != null) {
                    Text(
                        "打卡 ${line.clockIn}/${line.clockInTotal}",
                        fontSize = 11.sp,
                        color = if (line.clockIn > 0) HuebBlue else TextSecondary
                    )
                }
            }

            if (line == null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "今天还没有生成跑步路线。可以到斯泰麟运动小程序里开始一次校园跑，或点下方「生成路线并自动跑完」。",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    lineHeight = 18.sp
                )
                TextButton(onClick = onOpenMiniProgram, modifier = Modifier.padding(top = 2.dp)) {
                    Text("去小程序开始校园跑 ›", fontSize = 12.sp, color = HuebBlue)
                }
                return@Column
            }

            Spacer(Modifier.height(5.dp))
            Text(
                "全程 ${formatDistance(line.totalMeters)} · ${line.points.size} 个打卡点",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(8.dp))

            line.points.forEachIndexed { index, point ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(24.dp)
                            .background(if (point.done) HuebBlueLight else Color(0xFFF2F3F5), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${index + 1}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (point.done) HuebBlue else TextSecondary
                        )
                    }
                    Spacer(Modifier.size(9.dp))
                    Text(
                        point.name.ifBlank { "打卡点 ${index + 1}" },
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (point.done) "已打卡" else "待打卡",
                        fontSize = 11.sp,
                        color = if (point.done) HuebBlue else TextSecondary
                    )
                }
            }

            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(DividerColor))
            TextButton(
                onClick = onOpenMiniProgram,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp)
            ) {
                Text("去斯泰麟运动继续跑步 ›", fontSize = 13.sp, color = HuebBlue, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AutoRunCard(
    line: StailinLine?,
    running: Boolean,
    message: String,
    onStart: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("自动打卡", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(Modifier.weight(1f))
                Text("7–12 km/h", fontSize = 11.sp, color = HuebBlue)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (line == null) {
                    "今日还没有路线。点下方按钮按组织中心坐标生成路线，随后逐个打卡。"
                } else {
                    "全程 ${formatDistance(line.totalMeters)} · ${line.points.size} 个点 · 预计 ${String.format(Locale.US, "%.0f", line.totalMeters / 1000.0 / 12.0 * 60.0)}–${String.format(Locale.US, "%.0f", line.totalMeters / 1000.0 / 7.0 * 60.0)} 分钟"
                },
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(10.dp))

            if (running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = HuebBlue)
                    Spacer(Modifier.size(10.dp))
                    Text(message.ifBlank { "正在打卡…" }, fontSize = 12.sp, color = TextPrimary)
                }
                TextButton(onClick = onCancel, modifier = Modifier.padding(top = 2.dp)) {
                    Text("取消自动打卡", fontSize = 12.sp, color = TextSecondary)
                }
            } else {
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = HuebBlue)
                ) {
                    Text(
                        if (line == null) "生成路线并自动跑完" else "一键跑完今日路线",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(message, fontSize = 11.sp, color = TextSecondary, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "速度在 7–12 km/h 内随机波动，按每个打卡点的真实坐标逐个提交；页面保持打开，屏幕不会自动熄灭。",
                    fontSize = 10.sp,
                    color = TextSecondary,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun HistoryCard(history: List<StailinHistoryItem>) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("最近跑步", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            if (history.isEmpty()) {
                Text("还没有跑步记录。完成一次校园跑后会显示在这里。", fontSize = 12.sp, color = TextSecondary)
            } else {
                history.forEachIndexed { index, item ->
                    if (index > 0) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(DividerColor))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                formatDistance(if (item.completedMeters > 0) item.completedMeters else item.totalMeters),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary
                            )
                            Text(
                                item.createTime ?: item.startTime ?: "时间未知",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                if (item.state == 100) "已完成" else "进行中",
                                fontSize = 11.sp,
                                color = if (item.state == 100) HuebBlue else TextSecondary
                            )
                            if (item.clockInTotal > 0) {
                                Text("打卡 ${item.clockIn}/${item.clockInTotal}", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniProgramCard(onOpenMiniProgram: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = HuebBlueLight)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("斯泰麟运动", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(5.dp))
            Text(
                "校园跑由学校接入的「斯泰麟运动」小程序提供服务。自动打卡使用当前账号完成今日路线；完整轨迹和跑步详情仍在微信小程序内查看。",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onOpenMiniProgram,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = HuebBlue)
            ) {
                Text("打开微信小程序", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }
    }
}

@Composable
private fun TokenCard(
    tokenExists: Boolean,
    draft: String,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
    onOpenMiniProgram: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("开发者登录态（可选）", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(7.dp))
            Text(
                "只有开发者调试时才需要手动导入 token。普通用户走微信扫码授权；token 只保存在本机，不会写进安装包。",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("32 位 token") },
                placeholder = { Text("粘贴 token.txt 内容") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(22.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = HuebBlue)
                ) {
                    Text("保存并读取", fontSize = 13.sp, color = Color.White)
                }
                TextButton(onClick = onPaste, modifier = Modifier.weight(1f)) {
                    Text("从剪贴板粘贴", fontSize = 12.sp, color = HuebBlue)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = onOpenMiniProgram) {
                    Text("打开小程序", fontSize = 12.sp, color = HuebBlue)
                }
                if (tokenExists) {
                    TextButton(onClick = onCancel) {
                        Text("取消", fontSize = 12.sp, color = TextSecondary)
                    }
                }
            }
            if (tokenExists) {
                Text(
                    "当前已有保存的 token，保存新 token 会立即替换。",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = HuebBlue)
            Spacer(Modifier.size(10.dp))
            Text("正在读取斯泰麟运动数据…", fontSize = 13.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun ErrorCard(
    message: String,
    onRetry: () -> Unit,
    onScanAuth: () -> Unit,
    onEditToken: () -> Unit,
    onOpenMiniProgram: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7F5))
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("读取失败", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF9A3412))
            Spacer(Modifier.height(5.dp))
            Text(message, fontSize = 12.sp, color = TextSecondary, lineHeight = 18.sp)
            Spacer(Modifier.height(4.dp))
            Row {
                TextButton(onClick = onRetry) { Text("重试", fontSize = 12.sp, color = HuebBlue) }
                TextButton(onClick = onScanAuth) { Text("重新扫码", fontSize = 12.sp, color = HuebBlue) }
                TextButton(onClick = onEditToken) { Text("更换 token", fontSize = 12.sp, color = HuebBlue) }
                TextButton(onClick = onOpenMiniProgram) { Text("打开小程序", fontSize = 12.sp, color = HuebBlue) }
            }
        }
    }
}

private fun clipboardText(context: Context): String {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return manager.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
}

private fun formatDistance(meters: Double): String {
    if (meters <= 0) return "0 m"
    return if (meters < 1000) {
        "${meters.toInt()} m"
    } else {
        String.format(Locale.US, "%.2f km", meters / 1000.0)
    }
}

private fun maskId(id: String): String {
    if (id.length <= 4) return id
    return if (id.length <= 8) {
        id.take(2) + "…" + id.takeLast(2)
    } else {
        id.take(4) + "…" + id.takeLast(4)
    }
}

/** 打开微信主界面；小程序口令复制到剪贴板，避免失效 scheme 触发微信安全警告。 */
private fun openStailin(context: Context) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("斯泰麟运动", StailinStore.MINI_SHARE_TEXT))

    val launch = context.packageManager.getLaunchIntentForPackage("com.tencent.mm")
    val launched = if (launch != null) {
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launch) }.isSuccess
    } else {
        false
    }
    Toast.makeText(
        context,
        if (launched) "已复制小程序口令并打开微信：搜索「斯泰麟运动」，或把口令粘贴到文件传输助手后点开" else "小程序口令已复制，请打开微信搜索「斯泰麟运动」",
        Toast.LENGTH_LONG
    ).show()
}
