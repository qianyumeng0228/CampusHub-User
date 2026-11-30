package com.jmdx.campus.ui.courier

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.jmdx.campus.data.courier.CourierApi
import com.jmdx.campus.data.courier.CourierAccessibilityService
import com.jmdx.campus.data.courier.CourierApiException
import com.jmdx.campus.data.courier.CourierAuthException
import com.jmdx.campus.data.courier.CourierIdentity
import com.jmdx.campus.data.courier.CourierNotificationListener
import com.jmdx.campus.data.courier.CourierParcel
import com.jmdx.campus.data.courier.CourierParser
import com.jmdx.campus.data.courier.CourierPlatform
import com.jmdx.campus.data.courier.CourierSmsReader
import com.jmdx.campus.data.courier.CourierSmsReceiver
import com.jmdx.campus.data.courier.CourierStore
import com.jmdx.campus.data.courier.IdentityKind
import com.jmdx.campus.data.courier.ParcelStatus
import com.jmdx.campus.data.courier.PddNativeReader
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import com.journeyapps.barcodescanner.BarcodeEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class CourierActivity : ComponentActivity() {
    private val refreshTick = mutableStateOf(0)
    private var smsReceiverRegistered = false
    private val smsParcelReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == CourierSmsReceiver.ACTION_SMS_PARCEL) {
                refreshTick.value++
            }
        }
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                CourierScreen(refreshTick = refreshTick.value, onBack = { finish() })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!smsReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                smsParcelReceiver,
                IntentFilter(CourierSmsReceiver.ACTION_SMS_PARCEL),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            smsReceiverRegistered = true
        }
    }

    override fun onStop() {
        if (smsReceiverRegistered) {
            runCatching { unregisterReceiver(smsParcelReceiver) }
            smsReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // 从拼多多/淘宝返回时，无障碍或 WebView 可能已经写入身份码，刷新页面。
        refreshTick.value++
    }
}

private data class ParcelListRequest(
    val title: String,
    val platform: CourierPlatform? = null,
    val status: ParcelStatus? = null
)

@Composable
private fun CourierScreen(refreshTick: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CourierStore(context.applicationContext) }
    val api = remember { CourierApi(context.applicationContext) }
    val smsReader = remember { CourierSmsReader(context.applicationContext) }

    var parcels by remember { mutableStateOf(store.parcels()) }
    var identity by remember { mutableStateOf(store.identity(CourierPlatform.CAINIAO)) }
    var identities by remember { mutableStateOf(CourierPlatform.entries.associateWith { store.identity(it) }) }
    var listRequest by remember { mutableStateOf<ParcelListRequest?>(null) }

    BackHandler(enabled = listRequest != null) {
        listRequest = null
    }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showSettingsPage by remember { mutableStateOf(false) }
    var showHistoryPage by remember { mutableStateOf(false) }
    var editingParcel by remember { mutableStateOf<CourierParcel?>(null) }
    BackHandler(enabled = showSettingsPage) {
        showSettingsPage = false
    }
    BackHandler(enabled = showHistoryPage) {
        showHistoryPage = false
    }
    var showManual by remember { mutableStateOf(false) }
    var showFcAuth by remember { mutableStateOf(false) }
    var showJlbAuth by remember { mutableStateOf(false) }
    var showSfAuth by remember { mutableStateOf(false) }
    var identityPlatform by remember { mutableStateOf<CourierPlatform?>(null) }
    var pendingLogin by remember { mutableStateOf<CourierPlatform?>(null) }
    val loginLauncherRef = remember { mutableStateOf<ActivityResultLauncher<Intent>?>(null) }
    val harvestLauncherRef = remember { mutableStateOf<ActivityResultLauncher<Intent>?>(null) }
    val smsPermissionRef = remember { mutableStateOf<ActivityResultLauncher<Array<String>>?>(null) }

    fun reload() {
        parcels = store.parcels()
        identity = store.identity(CourierPlatform.CAINIAO)
        identities = CourierPlatform.entries.associateWith { store.identity(it) }
    }

    fun markParcelPicked(parcel: CourierParcel) {
        store.markPicked(parcel.id)
        reload()
    }

    fun saveParcel(edited: CourierParcel) {
        store.updateParcel(edited)
        reload()
        editingParcel = null
        Toast.makeText(context, "快递信息已保存", Toast.LENGTH_SHORT).show()
    }

    fun deleteParcelHistory(parcel: CourierParcel) {
        store.remove(parcel.id)
        reload()
        Toast.makeText(context, "已删除历史包裹", Toast.LENGTH_SHORT).show()
    }

    fun exportParcel(parcel: CourierParcel, showFullPhone: Boolean) {
        val exported = ParcelCardImage.share(context, parcel, showFullPhone)
        Toast.makeText(
            context,
            if (exported) "已生成包裹图片卡片" else "图片生成失败，请重试",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun openOfficial(platform: CourierPlatform) {
        val launch = platform.packageNames
            .mapNotNull { context.packageManager.getLaunchIntentForPackage(it) }
            .firstOrNull()
        if (launch != null) {
            runCatching { context.startActivity(launch) }
                .onFailure { Toast.makeText(context, "打开官方 App 失败", Toast.LENGTH_SHORT).show() }
            return
        }
        val url = when (platform) {
            CourierPlatform.SF -> "https://www.sf-express.com/chn/sc"
            CourierPlatform.JLB -> "https://www.jinlinbao.com"
            CourierPlatform.DEPPON -> "https://www.deppon.com"
            CourierPlatform.MAMA -> "https://www.yto.net.cn"
            CourierPlatform.TUEXI -> "https://www.zto.com"
            else -> "https://www.baidu.com/s?wd=" + Uri.encode(platform.title + " 官方")
        }
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    fun openJlbMiniapp() {
        // 海报二维码解出的经贸大学驿站入口：微信扫码会进近邻宝 H5，页面内可打开小程序。
        // 不复制旧 #小程序:// 短链；用官方 station_id 入口，避免跳到无关的校园代取广告。
        val stationUrl = "https://wechat.zkfc.cn/HomePage?wx_type=logis&station_id=1781"
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("近邻宝经贸大学驿站", stationUrl))
        val launch = context.packageManager.getLaunchIntentForPackage("com.tencent.mm")
        if (launch == null) {
            message = "未安装微信，无法打开近邻宝小程序"
            return
        }
        runCatching { context.startActivity(launch) }
            .onSuccess {
                Toast.makeText(context, "已复制近邻宝经贸大学驿站入口，粘贴到微信打开", Toast.LENGTH_SHORT).show()
            }
            .onFailure { message = "打开微信失败" }
    }

    fun launchLogin(platform: CourierPlatform) {
        val url = platform.loginUrl ?: return
        pendingLogin = platform
        val intent = Intent(context, CourierWebActivity::class.java).apply {
            putExtra(CourierWebActivity.EXTRA_MODE, CourierWebActivity.MODE_LOGIN)
            putExtra(CourierWebActivity.EXTRA_PLATFORM, platform.key)
            putExtra(CourierWebActivity.EXTRA_URL, url)
            putExtra(CourierWebActivity.EXTRA_TITLE, platform.loginTitle.ifBlank { "登录${platform.title}" })
        }
        loginLauncherRef.value?.launch(intent)
    }

    fun launchPddH5() {
        val intent = Intent(context, CourierWebActivity::class.java).apply {
            putExtra(CourierWebActivity.EXTRA_MODE, CourierWebActivity.MODE_PDD_H5)
            putExtra(CourierWebActivity.EXTRA_PLATFORM, CourierPlatform.PDD.key)
            putExtra(
                CourierWebActivity.EXTRA_URL,
                "https://m.pinduoduo.net/mdkd/package?tab=ID_CODE"
            )
            putExtra(CourierWebActivity.EXTRA_TITLE, "拼多多身份码 / 包裹")
            putExtra(CourierWebActivity.EXTRA_COOKIE, store.cookie(CourierPlatform.PDD))
        }
        harvestLauncherRef.value?.launch(intent)
    }

    fun launchJdIdentity() {
        val intent = Intent(context, CourierWebActivity::class.java).apply {
            putExtra(CourierWebActivity.EXTRA_MODE, CourierWebActivity.MODE_JD_IDENTITY)
            putExtra(CourierWebActivity.EXTRA_PLATFORM, CourierPlatform.JD.key)
            putExtra(
                CourierWebActivity.EXTRA_URL,
                "https://convenient-h5.jd.com/identityCode?channel=xueshengjirukou"
            )
            putExtra(CourierWebActivity.EXTRA_TITLE, "京东身份码")
            putExtra(CourierWebActivity.EXTRA_COOKIE, store.cookie(CourierPlatform.JD))
        }
        harvestLauncherRef.value?.launch(intent)
    }

    fun openAccessibilitySettings() {
        if (!CourierAccessibilityService.isEnabled(context)) {
            message = "先开启「校园通快递读屏」，再回到官方 App 页面"
            CourierAccessibilityService.openSettings(context)
        } else {
            message = "读屏已开启：淘宝/京东/拼多多/丰巢页面出现身份码或取件码后会自动读取"
        }
    }

    fun launchA11y(platform: CourierPlatform) {
        if (!CourierAccessibilityService.isEnabled(context)) {
            message = "先开启「校园通快递读屏」，再打开官方 App"
            CourierAccessibilityService.openSettings(context)
            return
        }
        openOfficial(platform)
        message = "已打开${platform.title}；身份码/取件码页面出现后会自动读取，读完返回校园通"
    }

    fun launchEnterprise() {
        runCatching {
            context.startActivity(Intent(context, CourierEnterpriseActivity::class.java))
        }.onFailure { message = "打开企业接口设置失败" }
    }

    fun launchHarvest(platform: CourierPlatform) {
        if (platform == CourierPlatform.PDD) {
            launchPddH5()
            return
        }
        val cookie = store.cookie(platform)
        if (cookie.isBlank()) {
            message = "先登录${platform.title}，再同步订单"
            launchLogin(platform)
            return
        }
        val url = platform.harvestUrl ?: return
        val intent = Intent(context, CourierWebActivity::class.java).apply {
            putExtra(CourierWebActivity.EXTRA_MODE, CourierWebActivity.MODE_HARVEST)
            putExtra(CourierWebActivity.EXTRA_PLATFORM, platform.key)
            putExtra(CourierWebActivity.EXTRA_URL, url)
            putExtra(CourierWebActivity.EXTRA_COOKIE, cookie)
            putExtra(CourierWebActivity.EXTRA_TITLE, "同步${platform.title}")
        }
        harvestLauncherRef.value?.launch(intent)
    }

    fun syncCainiao() {
        if (!store.hasCookie(CourierPlatform.CAINIAO)) {
            message = "菜鸟包裹用淘宝登录态，先登录淘宝"
            launchLogin(CourierPlatform.CAINIAO)
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { api.syncCainiao() } }
            busy = false
            result.onSuccess {
                reload()
                message = it.message
            }.onFailure {
                if (it is CourierAuthException) {
                    store.clearCookie(CourierPlatform.CAINIAO)
                    message = it.message ?: "淘宝登录态失效，请重新登录"
                } else {
                    message = it.message ?: "菜鸟同步失败"
                }
            }
        }
    }

    fun fetchTaobaoIdentity(kind: IdentityKind) {
        if (!store.hasCookie(CourierPlatform.CAINIAO)) {
            message = "淘宝身份码需要先登录淘宝"
            launchLogin(CourierPlatform.CAINIAO)
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { api.fetchIdentity(kind) } }
            busy = false
            result.onSuccess {
                store.saveIdentity(it)
                identity = it
                message = "已获取${if (kind == IdentityKind.TAOBAO) "淘宝" else "菜鸟"}身份码"
            }.onFailure {
                if (it is CourierAuthException) {
                    store.clearCookie(CourierPlatform.CAINIAO)
                    message = it.message ?: "淘宝登录态失效，请重新登录"
                } else {
                    message = it.message ?: "身份码获取失败"
                }
            }
        }
    }

    fun syncFengchao() {
        if (!store.hasFengchao()) {
            showFcAuth = true
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { api.syncFengchao() } }
            busy = false
            result.onSuccess {
                reload()
                message = it.message
            }.onFailure {
                if (it is CourierAuthException) showFcAuth = true
                message = it.message ?: "丰巢同步失败"
            }
        }
    }

    fun syncSf() {
        if (!store.hasSf()) {
            showSfAuth = true
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { api.syncSf() } }
            busy = false
            result.onSuccess {
                reload()
                message = it.message
            }.onFailure {
                if (it is CourierAuthException) {
                    store.clearSf()
                    showSfAuth = true
                }
                message = it.message ?: "顺丰同步失败"
            }
        }
    }

    fun syncJlb() {
        if (!store.hasJlb()) {
            showJlbAuth = true
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { api.syncJlb() } }
            busy = false
            result.onSuccess {
                reload()
                message = it.message
            }.onFailure {
                if (it is CourierAuthException) {
                    store.clearJlb()
                    showJlbAuth = true
                }
                message = it.message ?: "近邻宝同步失败"
            }
        }
    }

    fun openBox(parcel: CourierParcel) {
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    when (parcel.platform) {
                        CourierPlatform.FC -> api.openFengchaoBox(parcel)
                        CourierPlatform.JLB -> api.openJlbBox(parcel)
                        else -> throw CourierApiException("${parcel.platform.title}暂不支持一键开箱")
                    }
                }
            }
            busy = false
            result.onSuccess {
                message = it
                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            }
                .onFailure {
                    if (it is CourierAuthException && parcel.platform == CourierPlatform.JLB) {
                        store.clearJlb()
                        showJlbAuth = true
                    }
                    val text = it.message ?: "开箱失败"
                    message = text
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                }
        }
    }

    fun importSms() {
        val missing = buildList {
            if (!smsReader.hasPermission()) add(Manifest.permission.READ_SMS)
            if (!smsReader.hasReceivePermission()) add(Manifest.permission.RECEIVE_SMS)
        }
        if (missing.isNotEmpty()) {
            smsPermissionRef.value?.launch(missing.toTypedArray())
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { smsReader.importRecent(store) } }
            busy = false
            result.onSuccess { count ->
                store.smsEnabled = true
                reload()
                message = if (count > 0) "短信识别新增 $count 件" else "最近 90 天短信里没有新的取件码"
            }.onFailure { message = it.message ?: "读取短信失败" }
        }
    }

    val loginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val platform = pendingLogin ?: return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK) {
            message = "已取消登录"
            return@rememberLauncherForActivityResult
        }
        val cookie = result.data?.getStringExtra(CourierWebActivity.EXTRA_RESULT_COOKIE).orEmpty()
        if (cookie.isBlank()) {
            message = "没有读到登录态"
            return@rememberLauncherForActivityResult
        }
        store.saveCookie(platform, cookie)
        message = "${platform.title}登录完成，打开「设置」点「同步」读取数据"
        if (platform == CourierPlatform.CAINIAO) {
            scope.launch {
                busy = true
                val res = withContext(Dispatchers.IO) { runCatching { api.syncCainiao() } }
                busy = false
                res.onSuccess { reload(); message = it.message }
                    .onFailure { message = it.message ?: "菜鸟同步失败" }
            }
        }
        pendingLogin = null
    }

    val harvestLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data?.getStringExtra(CourierWebActivity.EXTRA_RESULT_MESSAGE).orEmpty()
            reload()
            message = text.ifBlank { "官方订单页同步完成" }
        }
    }

    fun readPddNative() {
        scope.launch {
            busy = true
            message = "正在打开拼多多 App 读取身份码…"
            val result = withContext(Dispatchers.IO) {
                runCatching { PddNativeReader.read(context) }
            }
            busy = false
            result.onSuccess { code ->
                val now = System.currentTimeMillis()
                store.saveIdentity(
                    CourierIdentity(
                        platform = CourierPlatform.PDD,
                        code = code,
                        expiresAt = now + 10 * 60 * 1000L,
                        source = "拼多多 App 身份码",
                        detail = "官方页面每 10 分钟自动更新"
                    )
                )
                identityPlatform = null
                reload()
                message = "拼多多身份码已读取"
            }.onFailure {
                message = it.message ?: "读取拼多多身份码失败"
            }
            withContext(Dispatchers.IO) { runCatching { PddNativeReader.bringToFront() } }
            runCatching {
                context.startActivity(
                    Intent(context, CourierActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                )
            }
        }
    }

    fun launchPddAccessibility() {
        if (!CourierAccessibilityService.isEnabled(context)) {
            message = "先开启「校园通快递读屏」，再点一次"
            CourierAccessibilityService.openSettings(context)
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(PddNativeReader.OPEN_URL)).apply {
            setPackage(CourierAccessibilityService.PDD_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure {
                message = "打开拼多多失败，请确认已安装拼多多 App"
                return@onFailure
            }
        identityPlatform = null
        message = "已打开拼多多取快递页；身份码页出现后会自动读取，读完返回校园通即可"
    }

    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val canRead = granted[Manifest.permission.READ_SMS] == true || smsReader.hasPermission()
        val canReceive = granted[Manifest.permission.RECEIVE_SMS] == true || smsReader.hasReceivePermission()
        if (canRead) {
            store.smsEnabled = canReceive
            scope.launch {
                val count = withContext(Dispatchers.IO) { runCatching { smsReader.importRecent(store) }.getOrDefault(0) }
                reload()
                message = when {
                    !canReceive -> "已识别历史短信；再开“接收短信”权限才能自动接收新短信"
                    count > 0 -> "短信识别新增 $count 件，之后收到快递短信会自动识别"
                    else -> "已开启短信实时识别，暂无新取件码"
                }
            }
        } else {
            message = "没有读取短信权限；可以用「粘贴取件通知」手动导入"
        }
    }

    SideEffect {
        loginLauncherRef.value = loginLauncher
        harvestLauncherRef.value = harvestLauncher
        smsPermissionRef.value = smsPermission
    }

    LaunchedEffect(refreshTick) {
        reload()
    }

    LaunchedEffect(Unit) {
        if (smsReader.hasPermission()) {
            val count = withContext(Dispatchers.IO) { runCatching { smsReader.importRecent(store) }.getOrDefault(0) }
            if (smsReader.hasReceivePermission()) store.smsEnabled = true
            if (count > 0) {
                reload()
                message = "已自动识别 $count 条短信取件信息"
            }
        }
        if (CourierNotificationListener.isEnabled(context)) store.notificationsEnabled = true
    }

    val allCounts = store.counts()

    val request = listRequest
    if (request != null) {
        ParcelListScreen(
            request = request,
            parcels = parcels,
            onBack = { listRequest = null },
            onEdit = { editingParcel = it },
            onExport = { parcel, fullPhone -> exportParcel(parcel, fullPhone) },
            onPicked = { markParcelPicked(it) },
            onOpenBox = { openBox(it) }
        )
    } else if (showHistoryPage) {
        HistoryScreen(
            onBack = { showHistoryPage = false },
            history = parcels.filter { it.status == ParcelStatus.PICKED },
            onEdit = { editingParcel = it },
            onExport = { parcel, fullPhone -> exportParcel(parcel, fullPhone) },
            onPicked = { markParcelPicked(it) },
            onOpenBox = { openBox(it) },
            onDelete = { deleteParcelHistory(it) }
        )
    } else if (showSettingsPage) {
        SettingsScreen(
            onBack = { showSettingsPage = false },
            store = store,
            smsReader = smsReader,
            onSms = { importSms() },
            onCainiao = { syncCainiao() },
            onIdentity = { kind -> fetchTaobaoIdentity(kind) },
            onJd = { launchHarvest(CourierPlatform.JD) },
            onJdIdentity = { launchJdIdentity() },
            onPdd = { launchPddH5() },
            onSf = { syncSf() },
            onFc = { syncFengchao() },
            onJlbMiniapp = { openJlbMiniapp() },
            onJlb = { syncJlb() },
            onNotification = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }.onFailure { message = "无法打开通知读取设置" }
            },
            onAccessibility = { openAccessibilitySettings() },
            onEnterprise = { launchEnterprise() },
            onOfficial = { platform -> openOfficial(platform) },
            busy = busy,
            message = message
        )
    } else {
        Box(Modifier.fillMaxSize().background(PageBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().background(Color.White)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Text("‹", fontSize = 26.sp, color = TextPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text("快递驿站", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                TextButton(onClick = { showManual = true }) { Text("粘贴", fontSize = 13.sp) }
                TextButton(onClick = { showSettingsPage = true }) { Text("设置", fontSize = 13.sp) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = HuebBlue)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    HeroCard(
                        waiting = allCounts.awaiting,
                        transit = allCounts.transit,
                        picked = allCounts.picked,
                        onOpen = { listRequest = ParcelListRequest("待取快递", null, ParcelStatus.AWAITING) },
                        onSettings = { showSettingsPage = true },
                        onPaste = { showManual = true }
                    )
                }
                if (!smsReader.hasReceivePermission()) {
                    item {
                        Card(
                            onClick = { importSms() },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = androidx.compose.foundation.BorderStroke(1.dp, HuebBlue.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("短信自动识别未开启", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    Text(
                                        "授权后，收到快递短信会自动识别取件码并入列表",
                                        fontSize = 10.sp, color = TextSecondary,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                                Text("开启", fontSize = 12.sp, color = HuebBlue)
                            }
                        }
                    }
                }
                if (message.isNotBlank()) {
                    item {
                        Surface(
                            color = HuebBlueLight,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                message,
                                fontSize = 12.sp,
                                color = HuebBlue,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
                item {
                    SectionTitle("身份码 / 取件码", "")
                    IdentityStrip(
                        identities = identities,
                        onOpen = { identityPlatform = it }
                    )
                }
                item {
                    SectionTitle("平台", "")
                    PlatformGrid(
                        parcels = parcels,
                        onOpen = { platform ->
                            listRequest = ParcelListRequest("${platform.title} · 包裹", platform)
                        },
                        onJlbMiniapp = { openJlbMiniapp() },
                        onSync = { platform ->
                            when (platform) {
                                CourierPlatform.CAINIAO -> syncCainiao()
                                CourierPlatform.SF -> syncSf()
                                CourierPlatform.FC -> syncFengchao()
                                CourierPlatform.JLB -> syncJlb()
                                CourierPlatform.JD, CourierPlatform.PDD -> launchHarvest(platform)
                                CourierPlatform.DEPPON, CourierPlatform.MAMA, CourierPlatform.TUEXI -> {
                                    message = "${platform.title}没有公开个人取件接口，已用短信/通知识别；也可开启读屏或打开官方 App 查看"
                                    openOfficial(platform)
                                }
                            }
                        }
                    )
                }
                item {
                    Card(
                        onClick = { showHistoryPage = true },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.width(4.dp).height(42.dp).background(HuebBlue)
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("历史包裹", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text(
                                    "已取 ${allCounts.picked} 件 · 搜索平台、物品、地点、取件码",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            Text("›", fontSize = 22.sp, color = HuebBlue)
                        }
                    }
                }
            }
        }
        }
    }

    if (showManual) {
        ManualDialog(
            onDismiss = { showManual = false },
            onAdd = { text ->
                val parcel = CourierParser.parseManual(text)
                if (parcel == null) {
                    message = "没识别到平台或取件码，请把官方通知原文完整粘进来"
                } else {
                    store.upsert(parcel)
                    reload()
                    showManual = false
                    message = "已自动识别为${parcel.platform.title}，取件信息已添加"
                }
            }
        )
    }

    if (showFcAuth) {
        FengchaoDialog(
            onDismiss = { showFcAuth = false },
            onDone = {
                showFcAuth = false
                reload()
                message = "丰巢登录完成"
                syncFengchao()
            }
        )
    }

    if (showSfAuth) {
        SfDialog(
            onDismiss = { showSfAuth = false },
            onDone = {
                showSfAuth = false
                reload()
                syncSf()
            }
        )
    }

    if (showJlbAuth) {
        JlbDialog(
            onDismiss = { showJlbAuth = false },
            onDone = {
                showJlbAuth = false
                reload()
                syncJlb()
            }
        )
    }

    identityPlatform?.let { platform ->
        IdentityDialog(
            activity = context.findActivity(),
            platform = platform,
            current = if (platform == CourierPlatform.CAINIAO) identity else store.identity(platform),
            onDismiss = { identityPlatform = null },
            onFetchTaobao = { kind -> fetchTaobaoIdentity(kind) },
            onFetchPddNative = { readPddNative() },
            onFetchPddAccessibility = { launchPddAccessibility() },
            onFetchPddWeb = { launchPddH5() },
            onFetchJdIdentity = { launchJdIdentity() },
            onFetchJlb = { identityPlatform = null; syncJlb() },
            onOpenJlbMiniapp = { openJlbMiniapp() },
            onOpenAccessibility = { launchA11y(platform) },
            onSaveManual = { code ->
                store.saveIdentity(
                    CourierIdentity(
                        platform = platform,
                        code = code,
                        source = "手动录入"
                    )
                )
                identityPlatform = null
                reload()
                message = "身份码已保存"
            }
        )
    }

    editingParcel?.let { parcel ->
        EditParcelDialog(
            parcel = parcel,
            onDismiss = { editingParcel = null },
            onSave = { saveParcel(it) }
        )
    }
}

@Composable
private fun HeroCard(
    waiting: Int,
    transit: Int,
    picked: Int,
    onOpen: () -> Unit,
    onSettings: () -> Unit,
    onPaste: () -> Unit
) {
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF173F7A), Color(0xFF2F80ED))))
            .padding(18.dp)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { onOpen() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("待取快递", color = Color(0xFFD6E6FF), fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$waiting", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Text(" 件", color = Color(0xFFD6E6FF), fontSize = 12.sp, modifier = Modifier.padding(bottom = 7.dp))
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("在途 $transit", color = Color(0xFFD6E6FF), fontSize = 11.sp)
                    Text("已取 $picked", color = Color(0xFFD6E6FF), fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
                }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = HuebBlue),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) { Text("设置", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = onPaste,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x66FFFFFF)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) { Text("粘贴通知", fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        if (subtitle.isNotBlank()) {
            Text(subtitle, fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun IdentityBarcode(
    code: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.FillWidth
) {
    if (code.isBlank()) return
    val bitmap = remember(code) {
        runCatching {
            BarcodeEncoder().encodeBitmap(code, BarcodeFormat.CODE_128, 900, 240)
        }.getOrNull()
    }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = "身份码条形码",
            contentScale = contentScale,
            modifier = modifier.background(Color.White)
        )
    }
}

@Composable
private fun BarcodePreview(code: String, onExpand: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).clickable(onClick = onExpand)
    ) {
        IdentityBarcode(
            code = code,
            modifier = Modifier.fillMaxWidth().height(72.dp)
        )
        Text(
            "点击条形码横屏放大",
            fontSize = 9.sp,
            color = HuebBlue,
            modifier = Modifier.padding(top = 3.dp)
        )
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

@Composable
private fun IdentityStrip(
    identities: Map<CourierPlatform, CourierIdentity?>,
    onOpen: (CourierPlatform) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 14.dp)
    ) {
        items(CourierPlatform.entries.toList(), key = { it.key }) { platform ->
            val item = identities[platform]
            val isTaobao = platform == CourierPlatform.CAINIAO
            val code = item?.code.orEmpty()
            Card(
                onClick = { onOpen(platform) },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                modifier = Modifier.width(170.dp).height(150.dp)
            ) {
                Column(Modifier.fillMaxSize().padding(12.dp)) {
                    Text(
                        if (isTaobao) "淘宝身份码" else "${platform.short}身份码",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        if (code.isNotBlank()) code else "未读取",
                        fontSize = 11.sp,
                        color = if (code.isNotBlank()) HuebBlue else TextSecondary,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = if (code.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    if (code.isNotBlank()) {
                        IdentityBarcode(
                            code = code,
                            modifier = Modifier.fillMaxWidth().height(38.dp).padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlatformGrid(
    parcels: List<CourierParcel>,
    onOpen: (CourierPlatform) -> Unit,
    onJlbMiniapp: () -> Unit,
    onSync: (CourierPlatform) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CourierPlatform.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { platform ->
                    PlatformCard(
                        platform = platform,
                        parcels = parcels.filter { it.platform == platform },
                        onClick = { onOpen(platform) },
                        onSync = { onSync(platform) },
                        onJlbMiniapp = if (platform == CourierPlatform.JLB) onJlbMiniapp else null,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlatformCard(
    platform: CourierPlatform,
    parcels: List<CourierParcel>,
    onClick: () -> Unit,
    onSync: () -> Unit,
    onJlbMiniapp: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val waiting = parcels.count { it.status == ParcelStatus.AWAITING }
    val transit = parcels.count { it.status == ParcelStatus.TRANSIT }
    val latest = parcels.firstOrNull { it.status == ParcelStatus.AWAITING }?.code.orEmpty()
    val brand = Color(platform.brand)
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
        modifier = modifier.height(168.dp)
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(22.dp).clip(RoundedCornerShape(2.dp)).background(brand))
                Text(
                    platform.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.padding(start = 7.dp)
                )
            }
            Row(Modifier.padding(top = 8.dp, start = 10.dp), verticalAlignment = Alignment.Bottom) {
                Text("$waiting", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = brand)
                Text(" 件待取", fontSize = 10.sp, color = TextSecondary, modifier = Modifier.padding(bottom = 3.dp))
                if (transit > 0) {
                    Text(" · 在途 $transit", fontSize = 10.sp, color = TextSecondary, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            Text(
                if (latest.isNotBlank()) "取件码 $latest" else "暂无取件码",
                fontSize = 10.sp,
                color = if (latest.isNotBlank()) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontFamily = if (latest.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
                modifier = Modifier.padding(top = 5.dp, start = 10.dp)
            )
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().height(56.dp)) {
                if (platform == CourierPlatform.JLB && onJlbMiniapp != null) {
                    Column(
                        Modifier.align(Alignment.BottomEnd),
                        horizontalAlignment = Alignment.End
                    ) {
                        TextButton(
                            onClick = onJlbMiniapp,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("微信小程序取件", fontSize = 10.sp, color = HuebBlue)
                        }
                        TextButton(
                            onClick = onSync,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("sessionId 同步", fontSize = 9.sp, color = TextSecondary)
                        }
                    }
                } else {
                    Row(
                        Modifier.align(Alignment.BottomEnd),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onSync,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("同步", fontSize = 10.sp, color = HuebBlue)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParcelListScreen(
    request: ParcelListRequest,
    parcels: List<CourierParcel>,
    onBack: () -> Unit,
    onEdit: (CourierParcel) -> Unit,
    onExport: (CourierParcel, Boolean) -> Unit,
    onPicked: (CourierParcel) -> Unit,
    onOpenBox: (CourierParcel) -> Unit
) {
    val platformParcels = parcels.filter {
        request.platform == null || it.platform == request.platform
    }
    val platformMode = request.platform != null && request.status == null
    val waiting = platformParcels.count { it.status == ParcelStatus.AWAITING }
    val transit = platformParcels.count { it.status == ParcelStatus.TRANSIT }
    val picked = platformParcels.count { it.status == ParcelStatus.PICKED }
    val initialStatus = when {
        waiting > 0 -> ParcelStatus.AWAITING
        transit > 0 -> ParcelStatus.TRANSIT
        picked > 0 -> ParcelStatus.PICKED
        else -> ParcelStatus.AWAITING
    }
    var selectedStatus by remember(request.platform, request.status) {
        mutableStateOf(initialStatus)
    }
    val filtered = if (platformMode) {
        platformParcels.filter { it.status == selectedStatus }
    } else {
        platformParcels.filter { request.status == null || it.status == request.status }
    }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().background(Color.White)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Text("‹", fontSize = 26.sp, color = TextPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text(request.title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    if (platformMode) {
                        "共 ${platformParcels.size} 件"
                    } else {
                        "共 ${filtered.size} 件 · 待取 ${filtered.count { it.status == ParcelStatus.AWAITING }} · 在途 ${filtered.count { it.status == ParcelStatus.TRANSIT }} · 已取 ${filtered.count { it.status == ParcelStatus.PICKED }}"
                    },
                    fontSize = 10.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        if (platformMode) {
            Row(
                Modifier.fillMaxWidth().background(Color.White)
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ParcelStatusTab(
                    label = "待取",
                    count = waiting,
                    selected = selectedStatus == ParcelStatus.AWAITING,
                    modifier = Modifier.weight(1f)
                ) { selectedStatus = ParcelStatus.AWAITING }
                ParcelStatusTab(
                    label = "在途",
                    count = transit,
                    selected = selectedStatus == ParcelStatus.TRANSIT,
                    modifier = Modifier.weight(1f)
                ) { selectedStatus = ParcelStatus.TRANSIT }
                ParcelStatusTab(
                    label = "已取",
                    count = picked,
                    selected = selectedStatus == ParcelStatus.PICKED,
                    modifier = Modifier.weight(1f)
                ) { selectedStatus = ParcelStatus.PICKED }
            }
        }

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        platformParcels.isEmpty() -> "暂无包裹"
                        platformMode -> "暂无${statusLabel(selectedStatus)}包裹"
                        else -> "暂无包裹"
                    },
                    fontSize = 14.sp,
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                filtered.groupBy { it.place.ifBlank { "未标注驿站" } }.forEach { (place, group) ->
                    item(key = "detail-place:$place") {
                        Text(
                            "$place · ${group.size} 件",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                    items(group, key = { "detail:${it.id}" }) { parcel ->
                        ParcelCard(
                            parcel = parcel,
                            onEdit = { onEdit(parcel) },
                            onExport = { fullPhone -> onExport(parcel, fullPhone) },
                            onPicked = { onPicked(parcel) },
                            onOpenBox = { onOpenBox(parcel) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ParcelStatusTab(
    label: String,
    count: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier
            .height(60.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) HuebBlueLight else Color(0xFFF4F6F9))
            .border(1.dp, if (selected) HuebBlue else DividerColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "$count",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) HuebBlue else TextPrimary
        )
        Text(
            label,
            fontSize = 11.sp,
            color = if (selected) HuebBlue else TextSecondary,
            modifier = Modifier.padding(top = 1.dp)
        )
    }
}

@Composable
private fun ParcelCard(
    parcel: CourierParcel,
    onEdit: () -> Unit,
    onExport: (Boolean) -> Unit,
    onPicked: () -> Unit,
    onOpenBox: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val brand = Color(parcel.platform.brand)
    var showFullPhone by remember(parcel.id) { mutableStateOf(false) }
    var dragOffset by remember(parcel.id) { mutableStateOf(0f) }
    val maxSwipe = with(LocalDensity.current) { 112.dp.toPx() }
    val deleteThreshold = with(LocalDensity.current) { 58.dp.toPx() }

    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
        if (onDelete != null) {
            Box(
                Modifier.matchParentSize()
                    .background(Color(0xFFE5484D))
                    .padding(end = 22.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text("删除", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
            modifier = Modifier.fillMaxWidth()
                .offset { IntOffset(dragOffset.roundToInt(), 0) }
                .pointerInput(parcel.id) {
                    if (onDelete != null) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (dragOffset <= -deleteThreshold) onDelete?.invoke()
                                dragOffset = 0f
                            },
                            onDragCancel = { dragOffset = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                dragOffset = (dragOffset + dragAmount).coerceIn(-maxSwipe, 0f)
                            }
                        )
                    }
                }
        ) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(4.dp).fillMaxHeight().background(brand))
                Column(Modifier.weight(1f).padding(horizontal = 13.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            parcel.brandDisplay,
                            fontSize = 13.sp,
                            color = brand,
                            fontWeight = FontWeight.Bold
                        )
                        ParcelStatusPill(
                            parcel.status,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        Text(formatTime(parcel.updatedAt), fontSize = 9.sp, color = TextSecondary)
                    }

                    Text("快递内容", fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 10.dp))
                    Text(
                        parcel.contentDisplay.ifBlank { "物品信息待补充" },
                        fontSize = 13.sp,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )

                    Row(
                        Modifier.fillMaxWidth().padding(top = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("发货地", fontSize = 9.sp, color = TextSecondary)
                            Text(
                                parcel.originDisplay.ifBlank { "待补充" },
                                fontSize = 11.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                        Text("→", fontSize = 13.sp, color = HuebBlue, modifier = Modifier.padding(top = 13.dp))
                        Column(Modifier.weight(1.45f)) {
                            Text("收货地", fontSize = 9.sp, color = TextSecondary)
                            Text(
                                parcel.destinationDisplay.ifBlank { "待补充" },
                                fontSize = 11.sp,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(top = 9.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("取件码", fontSize = 9.sp, color = TextSecondary)
                            Text(
                                parcel.code.ifBlank { "—" },
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (parcel.code.isNotBlank()) HuebBlue else TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                        if (parcel.mailNo.isNotBlank()) {
                            Text(
                                "运单 ${parcel.mailNo}",
                                fontSize = 9.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(top = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("电话", fontSize = 9.sp, color = TextSecondary)
                        Text(
                            when {
                                parcel.phoneNumber.isBlank() -> "未填写"
                                showFullPhone -> parcel.phoneNumber
                                else -> "尾号 ${parcel.phoneTail}"
                            },
                            fontSize = 11.sp,
                            color = if (parcel.phoneNumber.isBlank()) TextSecondary else TextPrimary,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                        if (parcel.phoneNumber.isNotBlank()) {
                            EyeGlyph(
                                revealed = showFullPhone,
                                onClick = { showFullPhone = !showFullPhone },
                                modifier = Modifier.padding(start = 3.dp)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (parcel.expireAt > 0) {
                            Text(
                                "到期 ${formatTime(parcel.expireAt)}",
                                fontSize = 9.sp,
                                color = if (parcel.expireAt <= System.currentTimeMillis()) Color(0xFFD93025) else TextSecondary
                            )
                        }
                    }

                    Box(
                        Modifier.fillMaxWidth().padding(top = 9.dp).height(1.dp).background(DividerColor)
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onEdit,
                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                        ) {
                            Text("编辑", fontSize = 11.sp)
                        }
                        TextButton(
                            onClick = { onExport(showFullPhone) },
                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                        ) {
                            Text("导出", fontSize = 11.sp)
                        }
                        if (parcel.status != ParcelStatus.PICKED &&
                            ((parcel.platform == CourierPlatform.FC &&
                                parcel.fcCabinet.isNotBlank() &&
                                parcel.source != "丰巢小程序") ||
                                (parcel.platform == CourierPlatform.JLB && parcel.orderId.isNotBlank()))
                        ) {
                            TextButton(
                                onClick = onOpenBox,
                                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                            ) {
                                Text(if (parcel.platform == CourierPlatform.JLB) "一键开箱" else "一键开柜", fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (parcel.status != ParcelStatus.PICKED) {
                            TextButton(
                                onClick = onPicked,
                                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                            ) {
                                Text("标记已取", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParcelStatusPill(status: ParcelStatus, modifier: Modifier = Modifier) {
    val (background, foreground) = when (status) {
        ParcelStatus.AWAITING -> HuebBlueLight to HuebBlue
        ParcelStatus.TRANSIT -> Color(0xFFFFF3E0) to Color(0xFFA96500)
        ParcelStatus.PICKED -> Color(0xFFF1F3F5) to TextSecondary
    }
    Surface(color = background, shape = RoundedCornerShape(50), modifier = modifier) {
        Text(
            statusLabel(status),
            fontSize = 9.sp,
            color = foreground,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun EyeGlyph(
    revealed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier.size(26.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(17.dp)) {
            val stroke = 1.2.dp.toPx()
            drawOval(
                color = TextSecondary,
                topLeft = Offset(1f, 3.5f),
                size = Size(size.width - 2f, size.height - 7f),
                style = Stroke(stroke)
            )
            drawCircle(
                color = TextSecondary,
                radius = size.minDimension * 0.18f,
                center = center
            )
            if (!revealed) {
                drawLine(
                    color = TextSecondary,
                    start = Offset(1f, size.height - 2f),
                    end = Offset(size.width - 1f, 2f),
                    strokeWidth = stroke
                )
            }
        }
    }
}


@Composable
private fun HistoryScreen(
    onBack: () -> Unit,
    history: List<CourierParcel>,
    onEdit: (CourierParcel) -> Unit,
    onExport: (CourierParcel, Boolean) -> Unit,
    onPicked: (CourierParcel) -> Unit,
    onOpenBox: (CourierParcel) -> Unit,
    onDelete: (CourierParcel) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<CourierParcel?>(null) }
    val filtered = remember(history, query) {
        val term = query.trim()
        val base = if (term.isBlank()) history else history.filter { it.matchesHistoryQuery(term) }
        base.sortedByDescending { it.updatedAt }
    }
    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().background(Color.White)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Text("‹", fontSize = 26.sp, color = TextPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text("历史包裹", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    "共 ${history.size} 件已取 · 左滑删除",
                    fontSize = 10.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("搜索平台、物品、地点、取件码，如菜鸟、笔记本", fontSize = 12.sp, color = TextSecondary) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    TextButton(onClick = { query = "" }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text("清空", fontSize = 11.sp, color = HuebBlue)
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp)
        )
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (history.isEmpty()) {
                                "还没有已取包裹。在包裹列表里点“标记已取”后，会出现在这里。"
                            } else {
                                "没有找到包含“${query.trim()}”的历史包裹。换个关键词试试。"
                            },
                            fontSize = 12.sp,
                            color = TextSecondary,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                if (query.isNotBlank()) {
                    item {
                        Text(
                            "“${query.trim()}” · 匹配 ${filtered.size} 件",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(start = 2.dp)
                        )
                    }
                }
                items(filtered, key = { it.id }) { parcel ->
                    ParcelCard(
                        parcel = parcel,
                        onEdit = { onEdit(parcel) },
                        onExport = { fullPhone -> onExport(parcel, fullPhone) },
                        onPicked = { onPicked(parcel) },
                        onOpenBox = { onOpenBox(parcel) },
                        onDelete = { pendingDelete = parcel }
                    )
                }
            }
        }
    }

    pendingDelete?.let { parcel ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除历史包裹") },
            text = {
                Text(
                    "删除后本机记录不可恢复。\n${parcel.brandDisplay}｜${parcel.contentDisplay.ifBlank { "未填写物品信息" }}"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(parcel)
                        pendingDelete = null
                    }
                ) {
                    Text("删除", color = Color(0xFFD93025))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消")
                }
            }
        )
    }
}

private fun CourierParcel.matchesHistoryQuery(query: String): Boolean {
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (terms.isEmpty()) return true
    val haystack = listOf(
        platform.title, platform.short, brandDisplay, contentDisplay, content, originCity,
        originDisplay, destination, destinationDisplay, phoneNumber, title, station, address,
        code, mailNo, company, source, orderId, raw, displayCode, statusLabel(status)
    ).joinToString(" ").lowercase()
    return terms.all { haystack.contains(it.lowercase()) }
}

@Composable
private fun EditParcelDialog(
    parcel: CourierParcel,
    onDismiss: () -> Unit,
    onSave: (CourierParcel) -> Unit
) {
    var brand by remember(parcel.id) {
        mutableStateOf(parcel.company.ifBlank { parcel.platform.title })
    }
    var content by remember(parcel.id) { mutableStateOf(parcel.contentDisplay) }
    var origin by remember(parcel.id) { mutableStateOf(parcel.originDisplay) }
    var destination by remember(parcel.id) { mutableStateOf(parcel.destinationDisplay) }
    var code by remember(parcel.id) { mutableStateOf(parcel.code) }
    var status by remember(parcel.id) { mutableStateOf(parcel.status) }
    var phone by remember(parcel.id) { mutableStateOf(parcel.phoneNumber) }
    val scroll = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("编辑快递信息", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(
                            "${parcel.platform.title} · 只保存在本机",
                            fontSize = 10.sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("关闭", fontSize = 12.sp) }
                }

                Column(
                    Modifier.fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(scroll)
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    EditTextField(
                        label = "快递品牌",
                        value = brand,
                        onValueChange = { brand = it },
                        placeholder = "例如：顺丰、京东、近邻宝"
                    )
                    EditTextField(
                        label = "快递内容",
                        value = content,
                        onValueChange = { content = it },
                        placeholder = "是什么东西，例如：笔记本、衣物、文件",
                        singleLine = false,
                        minLines = 2
                    )
                    EditTextField(
                        label = "发货地（城市）",
                        value = origin,
                        onValueChange = { origin = it },
                        placeholder = "例如：深圳、上海、广州"
                    )
                    EditTextField(
                        label = "收货地",
                        value = destination,
                        onValueChange = { destination = it },
                        placeholder = "例如：近邻宝7号柜A9、菜鸟驿站、京东小蜜蜂屋、顺丰快递屋"
                    )
                    EditTextField(
                        label = "取件码",
                        value = code,
                        onValueChange = { code = it },
                        placeholder = "例如：2508-7682"
                    )
                    Text("状态", fontSize = 11.sp, color = TextSecondary)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ParcelStatus.entries.forEach { option ->
                            val selected = status == option
                            Box(
                                Modifier.weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) HuebBlueLight else Color(0xFFF4F6F9))
                                    .border(
                                        1.dp,
                                        if (selected) HuebBlue else DividerColor,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { status = option },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    statusLabel(option),
                                    fontSize = 12.sp,
                                    color = if (selected) HuebBlue else TextSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                    EditTextField(
                        label = "电话号码（完整）",
                        value = phone,
                        onValueChange = { phone = it },
                        placeholder = "输入完整手机号，卡片默认只显示尾号",
                        keyboardType = KeyboardType.Phone
                    )
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", fontSize = 12.sp, color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            onSave(
                                parcel.copy(
                                    company = brand.trim(),
                                    content = content.trim(),
                                    originCity = origin.trim(),
                                    destination = destination.trim(),
                                    code = code.trim(),
                                    status = status,
                                    phone = phone.trim()
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = HuebBlue),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        Text("保存", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.sp) },
        placeholder = { Text(placeholder, fontSize = 11.sp, color = TextSecondary) },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = if (singleLine) 1 else 4,
        textStyle = TextStyle(fontSize = 13.sp, color = TextPrimary),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SettingsScreen(
    onBack: () -> Unit,
    store: CourierStore,
    smsReader: CourierSmsReader,
    onSms: () -> Unit,
    onCainiao: () -> Unit,
    onIdentity: (IdentityKind) -> Unit,
    onJd: () -> Unit,
    onJdIdentity: () -> Unit,
    onPdd: () -> Unit,
    onSf: () -> Unit,
    onFc: () -> Unit,
    onJlbMiniapp: () -> Unit,
    onJlb: () -> Unit,
    onNotification: () -> Unit,
    onAccessibility: () -> Unit,
    onEnterprise: () -> Unit,
    onOfficial: (CourierPlatform) -> Unit,
    busy: Boolean,
    message: String
) {
    val context = LocalContext.current
    val smsStatus = when {
        !smsReader.hasPermission() -> "未授权"
        smsReader.hasReceivePermission() -> "实时 + 最近 90 天"
        else -> "仅历史 · 点识别开实时"
    }
    Box(Modifier.fillMaxSize().background(PageBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().background(Color.White)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Text("‹", fontSize = 26.sp, color = TextPrimary)
                }
                Text("设置", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = HuebBlue)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (message.isNotBlank()) {
                    item {
                        Surface(
                            color = HuebBlueLight,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                message,
                                fontSize = 12.sp,
                                color = HuebBlue,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
                item { SectionTitle("识别与权限", "短信、通知与读屏") }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                            SyncRow("官方短信", smsStatus, "识别", onSms)
                            SettingsDivider()
                            SyncRow(
                                "系统通知",
                                if (CourierNotificationListener.isEnabled(context)) "已开启" else "未开启",
                                "设置",
                                onNotification
                            )
                            SettingsDivider()
                            SyncRow(
                                "无障碍读屏",
                                if (CourierAccessibilityService.isEnabled(context)) "已开启 · 淘宝/京东/拼多多/丰巢" else "未开启",
                                "设置",
                                onAccessibility
                            )
                        }
                    }
                }
                item { SectionTitle("平台同步", "登录状态与同步入口") }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                            SyncRow("菜鸟驿站", if (store.hasCookie(CourierPlatform.CAINIAO)) "已登录淘宝" else "未登录", "同步", onCainiao)
                            SettingsDivider()
                            SyncRow("淘宝身份码", "菜鸟驿站优先使用", "获取", { onIdentity(IdentityKind.TAOBAO) })
                            SettingsDivider()
                            SyncRow("菜鸟身份码", "部分站点可能不识别", "获取", { onIdentity(IdentityKind.CAINIAO) })
                            SettingsDivider()
                            SyncRow("京东快递", if (store.hasCookie(CourierPlatform.JD)) "已登录" else "未登录", "订单", onJd)
                            SettingsDivider()
                            SyncRow("京东身份码", "官方页面 · 每 20 分钟", "获取", onJdIdentity)
                            SettingsDivider()
                            SyncRow(
                                "多多驿站",
                                if (store.cookie(CourierPlatform.PDD).isNotBlank()) "官方 H5 已登录" else "官方 H5 · 登录一次",
                                "身份码/包裹",
                                onPdd
                            )
                            SettingsDivider()
                            SyncRow(
                                "丰巢",
                                if (store.hasFengchao()) {
                                    listOf("已登录", store.fcMobile()).filter { it.isNotBlank() }.joinToString(" ")
                                } else {
                                    "未登录 · 小程序 JWT"
                                },
                                if (store.hasFengchao()) "同步" else "登录",
                                onFc
                            )
                            SettingsDivider()
                            SyncRow(
                                "顺丰快递",
                                if (store.hasSf()) "已登录 ${store.sfMobile}" else "未登录 · 小程序 suuid · 运单/路由",
                                if (store.hasSf()) "同步" else "登录",
                                onSf
                            )
                            SettingsDivider()
                            SyncRow(
                                "近邻宝 · 微信小程序取件",
                                "复制小程序短链并打开微信，粘贴到聊天/搜索",
                                "打开微信",
                                onJlbMiniapp
                            )
                            SettingsDivider()
                            SyncRow(
                                "近邻宝 · sessionId 同步",
                                if (store.hasJlb()) "已登录小程序 · sessionId" else "未登录 · 仅高级用户",
                                if (store.hasJlb()) "同步" else "登录",
                                onJlb
                            )
                            SettingsDivider()
                            SyncRow("德邦快递", "短信/通知/读屏识别", "打开", { onOfficial(CourierPlatform.DEPPON) })
                            SettingsDivider()
                            SyncRow("妈妈驿站", "圆通短信/通知识别", "打开", { onOfficial(CourierPlatform.MAMA) })
                            SettingsDivider()
                            SyncRow("兔喜驿站", "中通短信/通知识别", "打开", { onOfficial(CourierPlatform.TUEXI) })
                        }
                    }
                }
                item { SectionTitle("企业接口", "快递100 / 快递鸟") }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                            SyncRow(
                                "企业接口增强",
                                if (store.hasEnterprise()) "已配置 ${store.enterpriseProvider}" else "快递100/快递鸟 · 未配置",
                                "配置/查询",
                                onEnterprise
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(DividerColor.copy(alpha = 0.45f)))
}

@Composable
private fun SyncRow(title: String, subtitle: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(action, fontSize = 12.sp, color = HuebBlue)
    }
}

@Composable
private fun ManualDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    val preview = remember(text) {
        if (text.isBlank()) null else CourierParser.parse(text)
    }
    val hasParcel = preview?.let {
        it.platform != null && (it.code.isNotBlank() || it.mailNo.isNotBlank())
    } == true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("粘贴取件通知", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "不用选平台。把短信、微信通知或 App 推送原文整段粘进来，自动识别快递平台和取件码。",
                    fontSize = 11.sp, color = TextSecondary, lineHeight = 17.sp
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clip.isNotBlank()) {
                            text = clip.trim().take(6000)
                        } else {
                            Toast.makeText(context, "剪贴板里没有文字", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text("从剪贴板粘贴通知", fontSize = 11.sp) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(6000) },
                    label = { Text("短信 / 通知原文") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                if (text.isNotBlank()) {
                    val platform = preview?.platform
                    val detail = preview?.let { it.code.ifBlank { it.mailNo } }.orEmpty()
                    Text(
                        when {
                            platform != null && detail.isNotBlank() -> "自动识别：${platform.title} · $detail"
                            platform != null -> "自动识别：${platform.title}，但没找到取件码/运单号"
                            else -> "暂未识别到平台，请确认粘贴的是完整快递通知"
                        },
                        fontSize = 11.sp,
                        color = if (hasParcel) HuebBlue else TextSecondary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(text) }, enabled = hasParcel) { Text("识别并添加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun FengchaoDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val api = remember { CourierApi(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var uid by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("粘贴丰巢小程序请求头里的 Authorization JWT；fc_uid 可留空自动解析") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("丰巢登录", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "使用丰巢小程序官方接口，查待取件、历史订单和柜机信息。JWT 约一年有效，只保存在本机。",
                    fontSize = 11.sp, color = TextSecondary, lineHeight = 17.sp
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it.trim().take(3000) },
                    label = { Text("Authorization JWT") },
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (text.isNotBlank()) {
                            token = text.trim()
                            status = "已从剪贴板粘贴"
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) { Text("从剪贴板粘贴 JWT", fontSize = 11.sp) }
                OutlinedTextField(
                    value = uid,
                    onValueChange = { uid = it.filter { c -> c.isDigit() }.take(24) },
                    label = { Text("fc_uid（可留空，自动解析）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                Text(status, fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && token.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        val r = withContext(Dispatchers.IO) {
                            runCatching { api.loginFengchaoJwt(token, uid) }
                        }
                        busy = false
                        r.onSuccess { onDone() }
                            .onFailure { status = it.message ?: "丰巢登录失败" }
                    }
                }
            ) { Text(if (busy) "验证中…" else "登录并同步") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun SfDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val api = remember { CourierApi(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var suuid by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("粘贴顺丰速运小程序请求头里的 suuid；手机号可留空，自动用账号绑定号") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("顺丰登录", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "使用顺丰速运小程序官方运单接口，查询名下运单、路由和取件码。suuid 只保存在本机。",
                    fontSize = 11.sp, color = TextSecondary, lineHeight = 17.sp
                )
                OutlinedTextField(
                    value = suuid,
                    onValueChange = { suuid = it.trim().take(64) },
                    label = { Text("小程序 suuid（32 位）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                )
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it.filter { c -> c.isDigit() }.take(11) },
                    label = { Text("绑定手机号（可留空）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                Text(status, fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && suuid.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        val r = withContext(Dispatchers.IO) {
                            runCatching { api.loginSf(suuid, mobile) }
                        }
                        busy = false
                        r.onSuccess {
                            status = it
                            onDone()
                        }.onFailure {
                            status = it.message ?: "顺丰登录失败"
                        }
                    }
                }
            ) { Text(if (busy) "登录中…" else "登录并同步") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun JlbDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val api = remember { CourierApi(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("粘贴登录后的 sessionId；普通取件请用微信小程序") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("近邻宝 sessionId 同步", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "这是高级/开发者入口：微信近邻宝小程序登录后，从本地存储取出 sessionId。它相当于登录态，只保存在本机，不上传。",
                    fontSize = 11.sp, color = TextSecondary, lineHeight = 17.sp
                )
                OutlinedTextField(
                    value = session,
                    onValueChange = { session = it.trim() },
                    label = { Text("sessionId") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (text.isNotBlank()) {
                            session = text.trim()
                            status = "已从剪贴板粘贴"
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text("从剪贴板粘贴", fontSize = 11.sp) }
                Text(status, fontSize = 10.sp, color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (session.isBlank()) {
                        status = "先填 sessionId"
                    } else {
                        scope.launch {
                            busy = true
                            val r = withContext(Dispatchers.IO) { runCatching { api.loginJlb(session) } }
                             busy = false
                            r.onSuccess { onDone() }
                                .onFailure { status = it.message ?: "近邻宝登录失败" }
                        }
                    }
                }
            ) { Text(if (busy) "验证中…" else "验证并同步") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun IdentityDialog(
    activity: Activity?,
    platform: CourierPlatform,
    current: CourierIdentity?,
    onDismiss: () -> Unit,
    onFetchTaobao: (IdentityKind) -> Unit,
    onFetchPddNative: () -> Unit,
    onFetchPddAccessibility: () -> Unit,
    onFetchPddWeb: () -> Unit,
    onFetchJdIdentity: () -> Unit,
    onFetchJlb: () -> Unit,
    onOpenJlbMiniapp: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onSaveManual: (String) -> Unit
) {
    var manual by remember { mutableStateOf(current?.code.orEmpty()) }
    fun expandBarcode(code: String) {
        val host = activity ?: return
        host.startActivity(BarcodeActivity.intent(host, code))
    }
    val isCainiao = platform == CourierPlatform.CAINIAO
    val isPdd = platform == CourierPlatform.PDD
    val isJd = platform == CourierPlatform.JD
    val isJlb = platform == CourierPlatform.JLB
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isCainiao -> "淘宝身份码"
                    isPdd -> "拼多多身份码"
                    isJd -> "京东身份码"
                    else -> "${platform.short}身份码"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                if (isCainiao) {
                    current?.let {
                        Text(it.code, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = HuebBlue, modifier = Modifier.padding(top = 12.dp))
                        BarcodePreview(code = it.code, onExpand = { expandBarcode(it.code) })
                        Text(
                            "来源 ${it.source} · " + if (it.expiresAt > 0) "有效期至 ${formatTime(it.expiresAt)}" else "未返回有效期",
                            fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onFetchTaobao(IdentityKind.TAOBAO) }, shape = RoundedCornerShape(10.dp)) {
                            Text("刷新淘宝身份码", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = { onFetchTaobao(IdentityKind.CAINIAO) }, shape = RoundedCornerShape(10.dp)) {
                            Text("菜鸟接口备用", fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenAccessibility,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text("打开淘宝 App 读屏（备用）", fontSize = 11.sp)
                    }
                } else if (isPdd) {
                    current?.let {
                        Text(it.code, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = HuebBlue, modifier = Modifier.padding(top = 12.dp))
                        BarcodePreview(code = it.code, onExpand = { expandBarcode(it.code) })
                        Text(
                            "来源 ${it.source} · " + if (it.expiresAt > 0) "有效期至 ${formatTime(it.expiresAt)}" else "未返回有效期",
                            fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Button(
                        onClick = { onFetchPddWeb() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Text("官方网页读取（身份码 + 包裹）", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { onFetchPddAccessibility() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text("无障碍读取（免 root，备用）", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { onFetchPddNative() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text("root 读取（已 root 时备用）", fontSize = 11.sp)
                    }
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it.trim() },
                        label = { Text("也可手动粘贴身份码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    )
                } else if (isJd) {
                    current?.let {
                        Text(it.code, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = HuebBlue, modifier = Modifier.padding(top = 12.dp))
                        BarcodePreview(code = it.code, onExpand = { expandBarcode(it.code) })
                        Text(
                            "来源 ${it.source} · " + if (it.expiresAt > 0) "有效期至 ${formatTime(it.expiresAt)}" else "未返回有效期",
                            fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Button(
                        onClick = { onFetchJdIdentity() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Text("读取京东身份码", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = onOpenAccessibility,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text("打开京东 App 读屏（备用）", fontSize = 11.sp)
                    }
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it.trim() },
                        label = { Text("也可手动粘贴身份码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    )
                } else if (isJlb) {
                    current?.let {
                        Text(it.code, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = HuebBlue, modifier = Modifier.padding(top = 12.dp))
                        BarcodePreview(code = it.code, onExpand = { expandBarcode(it.code) })
                        Text(
                            "来源 ${it.source}" + if (it.detail.isNotBlank()) " · ${it.detail}" else "",
                            fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Button(
                        onClick = onOpenJlbMiniapp,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Text("微信小程序取件", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = onFetchJlb,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text("sessionId 同步（身份码 + 待取件）", fontSize = 11.sp)
                    }
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it.trim() },
                        label = { Text("也可手动粘贴身份码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    )
                } else {
                    if (platform == CourierPlatform.FC) {
                        OutlinedButton(
                            onClick = onOpenAccessibility,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) {
                            Text("打开丰巢 App 读屏（取件码）", fontSize = 11.sp)
                        }
                    }
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it.trim() },
                        label = { Text("身份码 / 取件码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    )
                }
            }
        },
        confirmButton = {
            if (isCainiao) {
                TextButton(onClick = onDismiss) { Text("关闭") }
            } else {
                TextButton(
                    onClick = { if (manual.isNotBlank()) onSaveManual(manual) else onDismiss() }
                ) {
                    Text(if (manual.isNotBlank()) "保存" else "关闭")
                }
            }
        },
        dismissButton = if (isCainiao) null else {
            { TextButton(onClick = onDismiss) { Text("取消") } }
        }
    )
}

private fun statusLabel(status: ParcelStatus): String = when (status) {
    ParcelStatus.AWAITING -> "待取"
    ParcelStatus.TRANSIT -> "在途"
    ParcelStatus.PICKED -> "已取"
}

private fun formatTime(millis: Long): String {
    if (millis <= 0) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(millis))
}
