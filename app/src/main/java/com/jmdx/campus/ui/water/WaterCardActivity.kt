package com.jmdx.campus.ui.water

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.water.ShehuitongApi
import com.jmdx.campus.data.water.WaterAuthException
import com.jmdx.campus.data.water.WaterOrder
import com.jmdx.campus.data.water.WaterPurse
import com.jmdx.campus.data.water.WaterTrade
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.util.Locale

class WaterCardActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                WaterCardScreen(onBack = { finish() })
            }
        }
    }
}

private const val OFFICIAL_URL = "https://ur.alipay.com/_63i1NtERPn8FhmIAq7EfIi"
private const val ALIPAY_SCHEME =
    "alipays://platformapi/startapp?appId=2021003173640824" +
        "&page=packages%2FpagesA%2Fpages%2Ftabbar%2Findex%2Findex"

@Composable
private fun WaterCardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember { ShehuitongApi(context.applicationContext) }

    var loggedIn by remember { mutableStateOf(api.hasSession()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var countdown by remember { mutableIntStateOf(0) }

    var purse by remember { mutableStateOf<WaterPurse?>(null) }
    var orders by remember { mutableStateOf<List<WaterOrder>>(emptyList()) }
    var showBind by remember { mutableStateOf(false) }
    var cardNo by remember { mutableStateOf("") }

    var trade by remember { mutableStateOf<WaterTrade?>(null) }
    var selectedQuote by remember { mutableIntStateOf(1) }
    var dialogMessage by remember { mutableStateOf("") }
    var showManualInput by remember { mutableStateOf(false) }
    var manualCode by remember { mutableStateOf("") }

    fun describeError(e: Throwable): String = e.message ?: "网络请求失败"

    fun resetToLogin(text: String) {
        api.logout()
        loggedIn = false
        purse = null
        orders = emptyList()
        showBind = false
        message = text
    }

    fun loadOrders() {
        scope.launch {
            runCatching { api.listOrders() }
                .onSuccess { orders = it }
                .onFailure {
                    if (it is WaterAuthException) resetToLogin(describeError(it))
                }
        }
    }

    fun refreshHome() {
        scope.launch {
            busy = true
            message = ""
            runCatching { api.getHome() }
                .onSuccess { home ->
                    loggedIn = true
                    purse = home.purse
                    loadOrders()
                }
                .onFailure {
                    if (it is WaterAuthException) resetToLogin(describeError(it))
                    else message = describeError(it)
                }
            busy = false
        }
    }

    fun handleScan(raw: String) {
        val index = extractScanIndex(raw)
        if (index.isNullOrBlank()) {
            dialogMessage = "二维码里没有找到设备编号，请对准设备上的二维码重扫"
            return
        }
        scope.launch {
            busy = true
            dialogMessage = ""
            message = ""
            runCatching {
                api.scan(index)
                api.getTradePage()
            }.onSuccess {
                trade = it
                selectedQuote = it.options.firstOrNull { option -> option.enabled }?.num
                    ?: it.options.firstOrNull()?.num
                    ?: 1
            }.onFailure {
                if (it is WaterAuthException) resetToLogin(describeError(it))
                else dialogMessage = describeError(it)
            }
            busy = false
        }
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val content = result.contents
        if (content.isNullOrBlank()) {
            message = "已取消扫码"
        } else {
            handleScan(content)
        }
    }

    fun openScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("对准饮水机上的二维码")
            setBeepEnabled(false)
            setOrientationLocked(false)
        }
        runCatching { scanLauncher.launch(options) }
            .onFailure {
                showManualInput = true
                message = "相机扫码不可用，请手动输入二维码内容"
            }
    }

    fun confirmTrade() {
        val current = trade ?: return
        val option = current.options.firstOrNull { it.num == selectedQuote }
        val price = if (current.fixed) current.amount else option?.price ?: 0.0
        if (!current.subTradeUsable) {
            dialogMessage = "这台设备不支持钱包余额支付，请到支付宝「社慧通校园」小程序扫码"
            return
        }
        if (!current.fixed && (option == null || !option.enabled)) {
            dialogMessage = "这个档位当前不可用，请换一个"
            return
        }
        if (current.purse != null && current.purse.balance < price) {
            dialogMessage = "钱包余额不足（需要 ¥${String.format(Locale.CHINA, "%.2f", price)}），请先去官方小程序充值"
            return
        }
        scope.launch {
            busy = true
            dialogMessage = ""
            runCatching {
                val pay = api.payTrade(current, option?.num ?: 0, 0)
                api.verifyAndStart(pay, current.fixed)
            }.onSuccess {
                trade = null
                message = if (current.fixed) {
                    "下单成功，设备已开始出水"
                } else {
                    "已启动 ${current.posName.ifBlank { "设备" }}，开始出水"
                }
                refreshHome()
            }.onFailure {
                if (it is WaterAuthException) resetToLogin(describeError(it))
                else dialogMessage = describeError(it)
            }
            busy = false
        }
    }

    fun doLogin() {
        if (phone.length != 11) {
            message = "请输入 11 位手机号"
            return
        }
        if (code.isBlank()) {
            message = "请输入短信验证码"
            return
        }
        scope.launch {
            busy = true
            message = ""
            runCatching { api.login(phone, code) }
                .onSuccess {
                    loggedIn = true
                    refreshHome()
                }
                .onFailure { message = describeError(it) }
            busy = false
        }
    }

    fun sendCode() {
        if (phone.length != 11) {
            message = "请输入 11 位手机号"
            return
        }
        scope.launch {
            busy = true
            message = ""
            runCatching { api.sendSmsCode(phone) }
                .onSuccess {
                    countdown = 60
                    message = "验证码已发送，留意短信"
                }
                .onFailure { message = describeError(it) }
            busy = false
        }
    }

    fun submitBind() {
        if (cardNo.isBlank()) {
            message = "请输入水卡号"
            return
        }
        scope.launch {
            busy = true
            message = ""
            runCatching { api.bindCard(cardNo) }
                .onSuccess {
                    purse = it.purse
                    showBind = false
                    cardNo = ""
                    message = "水卡绑定成功"
                    loadOrders()
                }
                .onFailure {
                    if (it is WaterAuthException) resetToLogin(describeError(it))
                    else message = describeError(it)
                }
            busy = false
        }
    }

    fun openOfficial() {
        Toast.makeText(
            context,
            "正在打开支付宝里的「社慧通校园」小程序，充值请点「余额充值」",
            Toast.LENGTH_SHORT
        ).show()
        val opened = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ALIPAY_SCHEME)))
        }.isSuccess
        if (!opened) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_URL)))
            }.onFailure {
                Toast.makeText(context, "没有找到支付宝，请手动搜索「社慧通校园」", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    LaunchedEffect(Unit) {
        if (api.hasSession()) refreshHome()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6FA))
    ) {
        Surface(color = Color.White) {
            Column(Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = TextPrimary
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("社慧通校园", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text("开水房 · 宿舍饮水机", fontSize = 11.sp, color = TextSecondary)
                    }
                    TextButton(onClick = { openOfficial() }) { Text("官方入口", fontSize = 12.sp) }
                }
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = HuebBlue)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!loggedIn) {
                item {
                    LoginCard(
                        phone = phone,
                        code = code,
                        countdown = countdown,
                        busy = busy,
                        onPhoneChange = { phone = it.filter(Char::isDigit).take(11) },
                        onCodeChange = { code = it.filter(Char::isDigit).take(6) },
                        onSendCode = { sendCode() },
                        onLogin = { doLogin() },
                        onOfficial = { openOfficial() }
                    )
                }
            } else if (purse == null) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Text("正在读取钱包", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "登录成功，但服务端还没返回钱包数据。点下面重试；如果提示没有钱包，请先去官方小程序扫设备码注册。",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { refreshHome() },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
                            ) { Text("重新读取") }
                        }
                    }
                }
            } else {
                item {
                    PurseCard(purse = purse!!)
                }
                item {
                    Button(
                        onClick = { openScanner() },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
                    ) {
                        Text(if (busy) "处理中…" else "扫码接水", fontSize = 16.sp)
                    }
                }
                item {
                    TextButton(
                        onClick = { showManualInput = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("扫不出来？手动输入二维码内容", fontSize = 11.sp, color = TextSecondary)
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { refreshHome() },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("刷新余额") }
                        Button(
                            onClick = { openOfficial() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
                        ) { Text("去支付宝充值") }
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showBind = !showBind },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text(if (purse!!.haveCard) "更换水卡" else "绑定水卡") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    message = ""
                                    runCatching { api.listOrders("purseMove") }
                                        .onSuccess {
                                            orders = it
                                            message = "已切换到钱包流水"
                                        }
                                        .onFailure {
                                            if (it is WaterAuthException) resetToLogin(describeError(it))
                                            else message = describeError(it)
                                        }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("钱包流水") }
                    }
                }
                if (showBind) {
                    item {
                        BindCard(
                            cardNo = cardNo,
                            busy = busy,
                            onCardNoChange = { cardNo = it.filter(Char::isDigit).take(20) },
                            onSubmit = { submitBind() },
                            onOfficial = { openOfficial() }
                        )
                    }
                }
                item {
                    Text("最近用水", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                }
                if (orders.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White)
                        ) {
                            Text(
                                "还没有查到用水记录。刷水卡或扫码用水后，点「刷新余额」再试。",
                                modifier = Modifier.padding(14.dp),
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    items(orders, key = { it.tradeNum.ifBlank { it.createDate + it.tradeAmount } }) { order ->
                        OrderCard(order)
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TextButton(onClick = { resetToLogin("已退出社慧通校园账号") }) {
                            Text("退出登录", fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                }
            }

            if (message.isNotBlank()) {
                item {
                    Text(
                        text = message,
                        fontSize = 12.sp,
                        color = if (message.contains("失败") || message.contains("错误") ||
                            message.contains("失效") || message.contains("没有")
                        ) Color(0xFFD14343) else HuebBlue,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                Text(
                    "余额和流水来自「社慧通校园」（安徽康能尔 puwise.com）客户端接口，非学校官方开放接口；" +
                        "学校或社慧通升级后可能失效，以支付宝「社慧通校园」小程序里的数据为准。手机号和 Cookie 只存在本机。",
                    fontSize = 10.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }

    trade?.let { current ->
        ScanTradeDialog(
            trade = current,
            selectedQuote = selectedQuote,
            busy = busy,
            message = dialogMessage,
            onSelect = { selectedQuote = it },
            onConfirm = { confirmTrade() },
            onDismiss = {
                if (!busy) {
                    trade = null
                    dialogMessage = ""
                }
            },
            onOfficial = { openOfficial() }
        )
    }

    if (showManualInput) {
        ManualScanDialog(
            value = manualCode,
            onValueChange = { manualCode = it },
            onConfirm = {
                showManualInput = false
                handleScan(manualCode)
            },
            onDismiss = { showManualInput = false }
        )
    }
}

@Composable
private fun LoginCard(
    phone: String,
    code: String,
    countdown: Int,
    busy: Boolean,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onLogin: () -> Unit,
    onOfficial: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("登录社慧通校园", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "用手机号收短信验证码登录，读取你在河北经贸大学的钱包、余额和用水流水。",
                fontSize = 11.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = onPhoneChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("手机号") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next)
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = code,
                    onValueChange = onCodeChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("短信验证码") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onLogin() })
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onSendCode,
                    enabled = !busy && countdown == 0,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (countdown > 0) "${countdown}s" else "获取验证码", fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onLogin,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
            ) {
                Text(if (busy) "登录中…" else "登录并读取水卡")
            }
            TextButton(onClick = onOfficial, modifier = Modifier.fillMaxWidth()) {
                Text("不登录，直接打开社慧通校园小程序", fontSize = 11.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun BindCard(
    cardNo: String,
    busy: Boolean,
    onCardNoChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onOfficial: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("绑定实体水卡", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "输入水卡正面印刷的卡号。卡号和密码由社慧通后台校验，本应用不保存密码。",
                fontSize = 11.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = cardNo,
                onValueChange = onCardNoChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("水卡号（卡面数字）") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onSubmit,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
            ) { Text(if (busy) "绑定中…" else "确认绑定") }
            TextButton(onClick = onOfficial, modifier = Modifier.fillMaxWidth()) {
                Text("不知道卡号？先去社慧通校园小程序查看", fontSize = 11.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun ScanTradeDialog(
    trade: WaterTrade,
    selectedQuote: Int,
    busy: Boolean,
    message: String,
    onSelect: (Int) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onOfficial: () -> Unit
) {
    val option = trade.options.firstOrNull { it.num == selectedQuote }
    val price = if (trade.fixed) trade.amount else option?.price ?: 0.0
    val enough = trade.purse?.let { it.balance >= price } ?: true
    val canPay = trade.subTradeUsable &&
        (trade.fixed || trade.options.any { it.num == selectedQuote && it.enabled }) &&
        enough

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                trade.posName.ifBlank { "扫码接水" },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        },
        text = {
            Column {
                Text(
                    "钱包余额 ¥" + String.format(Locale.CHINA, "%.2f", trade.purse?.balance ?: 0.0) +
                        " · 本单 ¥" + String.format(Locale.CHINA, "%.2f", price),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                if (trade.fixed) {
                    Text("固定价设备，确认后直接开始出水", fontSize = 12.sp, color = TextPrimary)
                } else {
                    trade.options.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedQuote == item.num,
                                onClick = { onSelect(item.num) },
                                enabled = item.enabled && !busy
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.name.ifBlank { "档位 ${item.num}" },
                                    fontSize = 13.sp,
                                    color = if (item.enabled) TextPrimary else TextSecondary
                                )
                                if (item.desc.isNotBlank()) {
                                    Text(item.desc, fontSize = 10.sp, color = TextSecondary)
                                }
                            }
                            Text(
                                "¥" + String.format(Locale.CHINA, "%.2f", item.price),
                                fontSize = 13.sp,
                                color = TextPrimary
                            )
                        }
                    }
                }
                if (!trade.subTradeUsable) {
                    Text(
                        "该设备暂不支持钱包余额支付，请用支付宝小程序扫码。",
                        fontSize = 11.sp,
                        color = Color(0xFFD14343)
                    )
                } else if (!enough) {
                    Text(
                        "余额不足，先去官方小程序充值再扫。",
                        fontSize = 11.sp,
                        color = Color(0xFFD14343)
                    )
                }
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(message, fontSize = 11.sp, color = Color(0xFFD14343))
                }
                TextButton(onClick = onOfficial, enabled = !busy) {
                    Text("余额不足？去支付宝小程序充值", fontSize = 11.sp, color = HuebBlue)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = canPay && !busy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
            ) {
                Text(if (busy) "启动中…" else "确认接水", fontSize = 13.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消", fontSize = 12.sp) }
        }
    )
}

@Composable
private fun ManualScanDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动输入设备码", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(
                    "相机不能用时，粘贴二维码链接，或输入链接里 ?i= 后面的编号。",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("二维码内容 / 设备编号") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = value.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun PurseCard(purse: WaterPurse) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = HuebBlue)
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                purse.siteName.ifBlank { "河北经贸大学" },
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.82f)
            )
            Spacer(Modifier.height(6.dp))
            Text("水卡余额", fontSize = 12.sp, color = Color.White.copy(alpha = 0.78f))
            Spacer(Modifier.height(4.dp))
            Text(
                "¥ " + String.format(Locale.CHINA, "%.2f", purse.balance),
                fontSize = 36.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Spacer(Modifier.height(8.dp))
            Text(
                buildString {
                    if (purse.name.isNotBlank()) {
                        append(purse.name)
                        append(" · ")
                    }
                    if (purse.haveCard && purse.cardNum.isNotBlank()) {
                        append("卡号 ")
                        append(purse.cardNum)
                    } else {
                        append("尚未绑定实体卡")
                    }
                },
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.9f)
            )
            if (purse.subsidy > 0.0) {
                Text(
                    "补贴余额 ¥" + String.format(Locale.CHINA, "%.2f", purse.subsidy),
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "钱包 " + purse.serial,
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
private fun OrderCard(order: WaterOrder) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    order.posName.ifBlank { order.tradeType.ifBlank { "饮水" } },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    buildString {
                        append(formatDate(order.createDate))
                        if (order.tradeMedium.isNotBlank()) append(" · ${order.tradeMedium}")
                        val status = order.state.ifBlank { order.tradeStatus }
                        if (status.isNotBlank()) append(" · $status")
                    },
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
            Text(
                "-¥" + String.format(Locale.CHINA, "%.2f", order.tradeAmount),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }
    }
}

private fun formatDate(raw: String): String {
    if (raw.isBlank()) return ""
    return raw.replace("T", " ").take(16)
}

/** 设备码兼容 ?i=xxx、/s/xxx 和直接给的 index。 */
private fun extractScanIndex(raw: String): String? {
    val text = raw.trim()
    if (text.isBlank()) return null
    runCatching {
        Regex("[?&]i=([^&]+)").find(text)?.groupValues?.get(1)?.let {
            return URLDecoder.decode(it, "UTF-8")
        }
        Regex("/s/([^/?#]+)").find(text)?.groupValues?.get(1)?.let {
            return URLDecoder.decode(it, "UTF-8")
        }
    }
    if (Regex("^[A-Za-z0-9_-]{6,}$").matches(text)) return text
    return null
}
