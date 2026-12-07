package com.jmdx.campus.ui.bathroom

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.qiekj.QiekjApi
import com.jmdx.campus.data.qiekj.QiekjToken
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BathroomActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                BathroomScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
fun BathroomScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var token by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<List<QiekjApi.QkDevice>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var balance by remember { mutableStateOf<QiekjApi.QkBalance?>(null) }
    var error by remember { mutableStateOf("") }
    var reloadKey by remember { mutableStateOf(0) }

    var selected by remember { mutableStateOf<QiekjApi.QkDevice?>(null) }
    var skus by remember { mutableStateOf<List<QiekjApi.QkSku>>(emptyList()) }
    var skuLoading by remember { mutableStateOf(false) }
    var selectedPosition by remember { mutableStateOf("") }

    var runningSku by remember { mutableStateOf<String?>(null) }
    var runningMsgId by remember { mutableStateOf("") }
    var runningText by remember { mutableStateOf("") }
    var orderNo by remember { mutableStateOf("") }

    var showTokenDialog by remember { mutableStateOf(false) }
    var tokenInput by remember { mutableStateOf("") }

    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }
    var loginMsg by remember { mutableStateOf("") }

    LaunchedEffect(reloadKey) {
        loading = true
        error = ""
        val t = withContext(Dispatchers.IO) { QiekjToken.read(context) }
        if (t.isNullOrBlank()) {
            error = "没读到胖乖登录态"
            showTokenDialog = true
            loading = false
            return@LaunchedEffect
        }
        token = t
        val list = withContext(Dispatchers.IO) {
            runCatching { QiekjApi.listShowerDevices(t) }.getOrElse { emptyList() }
        }
        devices = list
        balance = withContext(Dispatchers.IO) {
            runCatching { QiekjApi.fetchBalance(t) }.getOrNull()
        }
        if (list.isEmpty()) error = "没拉到淋浴设备，登录态可能过期"
        loading = false
    }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    LaunchedEffect(runningSku) {
        val msgId = runningMsgId
        if (runningSku == null || msgId.isBlank()) return@LaunchedEffect
        val t = token ?: return@LaunchedEffect
        var tries = 0
        while (tries < 40) {
            delay(2000)
            tries++
            val s = withContext(Dispatchers.IO) {
                runCatching { QiekjApi.syncShower(t, msgId) }.getOrNull()
            }
            if (s != null && s.workStatus == 2) {
                runningText = "已连通，正在出水…"
                break
            }
            runningText = "正在连接设备…（$tries）"
        }
    }

    Box(Modifier.fillMaxSize().background(PageBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
                Text("浴室", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                TextButton(onClick = { reloadKey++ }) { Text("刷新", fontSize = 13.sp, color = HuebBlue) }
                TextButton(onClick = { tokenInput = token.orEmpty(); showTokenDialog = true }) {
                    Text("Token", fontSize = 13.sp, color = TextSecondary)
                }
            }

            // 通用小票余额 + 充值
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = HuebBlue)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("通用小票余额", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
                        val yuan = ((balance?.tokenCoin ?: 0) / 100.0)
                        Text(
                            String.format("%.2f 元", yuan),
                            fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White
                        )
                        Text(
                            "积分 ${balance?.integral ?: 0}（可抵 ${balance?.integralAmount?.ifBlank { "0" } ?: "0"} 元）",
                            fontSize = 10.sp, color = Color.White.copy(alpha = 0.75f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "明细",
                            fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier
                                .clickable {
                                    context.startActivity(
                                        android.content.Intent(context, QiekjLogsActivity::class.java)
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                        TextButton(onClick = {
                            context.startActivity(
                                android.content.Intent(context, QiekjPayActivity::class.java)
                            )
                        }) {
                            Box(
                                Modifier
                                    .background(Color.White, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text("充值", fontSize = 14.sp, color = HuebBlue, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = HuebBlue)
                }
                error.isNotBlank() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, fontSize = 13.sp, color = TextSecondary)
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it.filter { ch -> ch.isDigit() }.take(11) },
                            singleLine = true,
                            label = { Text("胖乖手机号") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = codeInput,
                                onValueChange = { codeInput = it.filter { ch -> ch.isDigit() }.take(6) },
                                singleLine = true,
                                label = { Text("验证码") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                enabled = countdown == 0 && phoneInput.length == 11,
                                onClick = {
                                    loginMsg = ""
                                    kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
                                        val r = runCatching { QiekjApi.sendLoginCode(phoneInput) }
                                        withContext(Dispatchers.Main) {
                                            val j = r.getOrNull()
                                            val ok = j != null && j.optInt("code", -1) == 0
                                            loginMsg = if (ok) "验证码已发送" else "发送失败：${j?.optString("msg") ?: "网络错误"}"
                                            if (ok) countdown = 60
                                        }
                                    }
                                }
                            ) { Text(if (countdown > 0) "${countdown}s" else "获取验证码", fontSize = 13.sp, color = HuebBlue) }
                        }
                        if (loginMsg.isNotBlank()) {
                            Text(loginMsg, fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(top = 6.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            enabled = phoneInput.length == 11 && codeInput.length >= 4,
                            onClick = {
                                loginMsg = "登录中…"
                                kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
                                    val t = runCatching { QiekjApi.loginBySms(phoneInput, codeInput) }.getOrNull()
                                    withContext(Dispatchers.Main) {
                                        if (t.isNullOrBlank()) {
                                            loginMsg = "登录失败，检查验证码"
                                        } else {
                                            QiekjToken.save(context, t)
                                            loginMsg = "登录成功"
                                            reloadKey++
                                        }
                                    }
                                }
                            }
                        ) {
                            Box(
                                Modifier.background(HuebBlue, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 28.dp, vertical = 10.dp)
                            ) { Text("登录", fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.SemiBold) }
                        }
                        TextButton(onClick = { tokenInput = token.orEmpty(); showTokenDialog = true }) {
                            Text("手动填 Token", fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                }
                else -> {
                    val totalCount = devices.size
                    val busyCount = devices.count { it.status == 20 }
                    val freeCount = totalCount - busyCount
                    val usageRate = if (totalCount > 0) busyCount * 100.0 / totalCount else 0.0
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "空闲 $freeCount",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2E9E5B)
                        )
                        Text("  ·  ", fontSize = 12.sp, color = TextSecondary)
                        Text(
                            "使用中 $busyCount",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFD14343)
                        )
                        Text("  ·  ", fontSize = 12.sp, color = TextSecondary)
                        Text("共 $totalCount", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text("  ·  ", fontSize = 12.sp, color = TextSecondary)
                        Text(
                            "使用率 ${String.format("%.1f", usageRate)}%",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HuebBlue
                        )
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(devices) { d ->
                            val busy = d.status == 20
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (busy) Color(0xFFFFE0E0) else HuebBlueLight
                                ),
                                modifier = Modifier.clickable {
                                    if (busy) return@clickable
                                    selected = d
                                    skus = emptyList()
                                    skuLoading = true
                                }
                            ) {
                                Column(Modifier.padding(horizontal = 6.dp, vertical = 10.dp).fillMaxWidth()) {
                                    Text(d.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                    Text(if (busy) "使用中" else "空闲", fontSize = 10.sp, color = if (busy) Color.Red else TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selected != null) {
            val d = selected!!
            LaunchedEffect(d.goodsId) {
                val t = token ?: return@LaunchedEffect
                skuLoading = true
                selectedPosition = ""
                val detail = withContext(Dispatchers.IO) {
                    runCatching { QiekjApi.deviceDetail(t, d.goodsId) }.getOrNull()
                }
                selectedPosition = QiekjApi.positionLabel(detail?.optString("positionId").orEmpty())
                skus = withContext(Dispatchers.IO) {
                    runCatching { QiekjApi.listSkus(t, d.goodsId) }.getOrElse { emptyList() }
                }
                skuLoading = false
            }
            AlertDialog(
                onDismissRequest = { selected = null },
                title = {
                    Text(
                        buildString {
                            append(d.name); append(" 号")
                            if (selectedPosition.isNotBlank()) { append(" · "); append(selectedPosition) }
                            append(" · 选择出水口")
                        },
                        fontSize = 16.sp
                    )
                },
                text = {
                    when {
                        skuLoading -> Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = HuebBlue)
                        }
                        skus.isEmpty() -> Text("没有可用出水口（token 需为胖乖 App 内真实登录态）", fontSize = 12.sp, color = TextSecondary)
                        else -> LazyColumn {
                            items(skus) { s ->
                                Column(
                                    Modifier.fillMaxWidth().clickable {
                                        val t = token ?: return@clickable
                                        runningSku = s.skuId
                                        runningText = "正在开洗…"
                                        selected = null
                                        val ctx = context
                                        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
                                            val r = QiekjApi.startShower(t, s.skuId, d.goodsId)
                                            withContext(Dispatchers.Main) {
                                                r.onSuccess {
                                                    orderNo = it.orderNo
                                                    runningMsgId = it.msgId
                                                    runningText = "已开洗，等待出水…"
                                                }.onFailure {
                                                    runningSku = null
                                                    runningText = "开洗失败：${it.message}"
                                                }
                                            }
                                        }
                                    }.padding(vertical = 10.dp)
                                ) {
                                    Text("${s.feature}  ·  ${s.unit} 元/单位", fontSize = 14.sp, color = TextPrimary)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { selected = null }) { Text("取消", color = TextSecondary) } }
            )
        }

        if (runningSku != null) {
            Card(
                Modifier.fillMaxWidth().padding(14.dp).align(Alignment.BottomCenter),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = HuebBlue)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("淋浴进行中", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(runningText, fontSize = 12.sp, color = Color.White.copy(alpha = 0.9f))
                    if (orderNo.isNotBlank()) Text("订单号 $orderNo", fontSize = 10.sp, color = Color.White.copy(alpha = 0.7f))
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { runningSku = null; runningText = "" }) {
                        Text("结束显示", fontSize = 12.sp, color = Color.White)
                    }
                }
            }
        }

        if (showTokenDialog) {
            AlertDialog(
                onDismissRequest = { showTokenDialog = false },
                title = { Text("胖乖登录 Token", fontSize = 16.sp) },
                text = {
                    Column {
                        Text("32 位十六进制。可从胖乖 App 数据目录读取，或点「自动读取」用 root 读。", fontSize = 12.sp, color = TextSecondary)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it.trim() },
                            singleLine = true,
                            label = { Text("token") }
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (tokenInput.length == 32) {
                            QiekjToken.save(context, tokenInput)
                            showTokenDialog = false
                            reloadKey++
                        }
                    }) { Text("保存", color = HuebBlue) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showTokenDialog = false
                        reloadKey++
                    }) { Text("自动读取", color = TextSecondary) }
                }
            )
        }
    }
}
