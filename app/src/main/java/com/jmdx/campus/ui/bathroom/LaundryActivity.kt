package com.jmdx.campus.ui.bathroom

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LaundryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { LaundryScreen(onBack = { finish() }) } }
    }
}

private fun buildingOf(name: String): String =
    Regex("""\d+号楼""").find(name)?.value ?: "其他楼"

private fun floorOf(name: String): String =
    Regex("""\d+层""").find(name)?.value ?: "其他楼层"

private fun deviceSortKey(name: String): Triple<Int, Int, Int> {
    fun number(pattern: String): Int =
        Regex(pattern).find(name)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
    return Triple(number("""(\d+)号楼"""), number("""(\d+)层"""), number("""(\d+)号机"""))
}

private fun naturalOrder(values: List<String>): List<String> {
    val sorted = values.filter { it != "全部" }.distinct().sortedWith(
        compareBy(
            { Regex("""\d+""").find(it)?.value?.toIntOrNull() ?: Int.MAX_VALUE },
            { it }
        )
    )
    return listOf("全部") + sorted
}

private fun nqtFrom(raw: String): String? {
    val fromUri = runCatching { Uri.parse(raw).getQueryParameter("NQT") }.getOrNull()
    if (!fromUri.isNullOrBlank()) return fromUri
    return raw.trim().takeIf { Regex("[0-9a-fA-F-]{16,}").matches(it) }
}

@Composable
private fun LaundryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var devices by remember { mutableStateOf<List<QiekjApi.QkDevice>>(emptyList()) }
    var skus by remember { mutableStateOf<List<QiekjApi.QkSku>>(emptyList()) }
    var selectedDevice by remember { mutableStateOf<QiekjApi.QkDevice?>(null) }
    var selectedSku by remember { mutableStateOf<QiekjApi.QkSku?>(null) }
    var buildings by remember { mutableStateOf(listOf("全部")) }
    var building by remember { mutableStateOf("全部") }
    var floors by remember { mutableStateOf(listOf("全部")) }
    var floor by remember { mutableStateOf("全部") }
    var loading by remember { mutableStateOf(true) }
    var skuLoading by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }

    fun rebuildFloors(forBuilding: String) {
        val filtered = devices.filter { forBuilding == "全部" || buildingOf(it.name) == forBuilding }
        floors = naturalOrder(filtered.map { floorOf(it.name) })
        floor = "全部"
    }

    fun loadSkus(device: QiekjApi.QkDevice) {
        selectedDevice = device
        selectedSku = null
        skus = emptyList()
        skuLoading = true
        message = ""
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            val result = runCatching { QiekjApi.listSkus(token, device.goodsId) }
            withContext(Dispatchers.Main) {
                result.onSuccess { skus = it }
                result.onFailure { message = it.message ?: "读取洗衣模式失败" }
                skuLoading = false
            }
        }
    }

    fun loadCampusDevices() {
        loading = true
        error = ""
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val shops = QiekjApi.laundryShops(token)
                shops.flatMap { QiekjApi.listLaundryDevices(token, it.shopId) }
                    .distinctBy { it.goodsId }
                    .sortedWith(compareBy({ deviceSortKey(it.name).first }, { deviceSortKey(it.name).second }, { deviceSortKey(it.name).third }))
            }
            withContext(Dispatchers.Main) {
                result.onSuccess {
                    devices = it
                    buildings = naturalOrder(it.map { device -> buildingOf(device.name) })
                    building = "全部"
                    rebuildFloors("全部")
                }.onFailure { error = it.message ?: "读取洗衣机列表失败" }
                loading = false
            }
        }
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        val nqt = nqtFrom(raw)
        if (nqt == null) {
            message = "不是胖乖洗衣机二维码"
            return@rememberLauncherForActivityResult
        }
        loading = true
        error = ""
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            val r = runCatching {
                val scan = QiekjApi.scanQr(token, nqt) ?: error("二维码解析失败")
                val detail = QiekjApi.deviceDetail(token, scan.goodsId)
                val name = scan.name.ifBlank { detail?.optString("name").orEmpty() }.ifBlank { "扫码洗衣机" }
                val busy = detail?.optInt("soldState", 10) == 2
                QiekjApi.QkDevice(scan.goodsId, name, if (busy) 20 else 10) to
                    QiekjApi.listSkus(token, scan.goodsId)
            }
            withContext(Dispatchers.Main) {
                r.onSuccess { pair ->
                    selectedDevice = pair.first
                    skus = pair.second
                    selectedSku = null
                    message = "已识别 ${pair.first.name}"
                    loading = false
                }.onFailure {
                    error = it.message ?: "扫码读取失败"
                    loading = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        token = withContext(Dispatchers.IO) { QiekjToken.read(context) }.orEmpty()
        if (token.isBlank()) {
            error = "没读到胖乖生活登录态，请先去浴室页登录"
            loading = false
            return@LaunchedEffect
        }
        loadCampusDevices()
    }

    fun startWash() {
        val sku = selectedSku ?: return
        if (running) return
        running = true
        message = ""
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            val result = runCatching { QiekjApi.startLaundry(token, sku.skuId).getOrThrow() }
            withContext(Dispatchers.Main) {
                result.onSuccess { message = "已提交启动请求，请到洗衣机确认" }
                result.onFailure { message = it.message ?: "启动失败" }
                running = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("洗衣", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            TextButton(onClick = {
                scanLauncher.launch(
                    ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt("扫描洗衣机二维码")
                        setBeepEnabled(false)
                    }
                )
            }) { Text("扫码", fontSize = 13.sp, color = HuebBlue) }
        }

        when {
            loading -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(color = HuebBlue)
                Spacer(Modifier.height(10.dp))
                Text("正在读取学府路校区洗衣机…", fontSize = 13.sp, color = TextSecondary)
            }
            error.isNotBlank() -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(error, fontSize = 13.sp, color = TextSecondary)
            }
            selectedDevice == null -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text("学府路校区", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                }
                item {
                    Text("楼号", fontSize = 11.sp, color = TextSecondary)
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        buildings.forEach { item ->
                            FilterChip(
                                selected = building == item,
                                onClick = {
                                    building = item
                                    rebuildFloors(item)
                                },
                                label = { Text(item, fontSize = 11.sp) }
                            )
                        }
                    }
                }
                if (building != "全部") {
                    item {
                        Text("楼层", fontSize = 11.sp, color = TextSecondary)
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            floors.forEach { item ->
                                FilterChip(
                                    selected = floor == item,
                                    onClick = { floor = item },
                                    label = { Text(item, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
                item {
                    Text("${building} · ${floor} · 选择设备", fontSize = 13.sp, color = TextSecondary)
                }
                items(
                    devices.filter {
                        (building == "全部" || buildingOf(it.name) == building) &&
                            (floor == "全部" || floorOf(it.name) == floor)
                    }
                ) { device ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { loadSkus(device) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                Text("点击选择洗衣模式", fontSize = 11.sp, color = TextSecondary)
                            }
                            Text(
                                if (device.status == 10) "空闲" else "使用中",
                                fontSize = 12.sp,
                                color = if (device.status == 10) HuebBlue else TextSecondary
                            )
                        }
                    }
                }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = HuebBlueLight)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(selectedDevice!!.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("胖乖生活 · 洗衣机", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }
                item { Text("选择洗衣模式", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary) }
                if (skuLoading) {
                    item { CircularProgressIndicator(color = HuebBlue, modifier = Modifier.padding(12.dp)) }
                } else {
                    items(skus) { sku ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { selectedSku = sku },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (selectedSku?.skuId == sku.skuId) HuebBlueLight else Color.White
                            )
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(sku.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    if (sku.feature.isNotBlank()) Text(sku.feature, fontSize = 11.sp, color = TextSecondary)
                                }
                                Text("¥${sku.price}", fontSize = 13.sp, color = HuebBlue)
                            }
                        }
                    }
                }
                item {
                    Button(
                        onClick = { startWash() },
                        enabled = selectedSku != null && !running,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Text(if (running) "正在启动…" else "启动洗衣", fontSize = 15.sp)
                    }
                }
                if (message.isNotBlank()) {
                    item { Text(message, fontSize = 12.sp, color = TextSecondary) }
                }
                item {
                    TextButton(onClick = { selectedDevice = null; selectedSku = null; skus = emptyList() }) {
                        Text("换一台洗衣机", fontSize = 12.sp, color = HuebBlue)
                    }
                }
            }
        }
    }
}
