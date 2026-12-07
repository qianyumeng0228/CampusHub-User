package com.jmdx.campus.ui.courier

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.courier.CourierEnterpriseApi
import com.jmdx.campus.data.courier.CourierPlatform
import com.jmdx.campus.data.courier.CourierStore
import com.jmdx.campus.data.courier.EnterpriseProvider
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 企业接口增强：只做“运单号 + 手机号 → 取件码”的单次查询。
 * 服务端订阅/回调不在这个页面里，避免误导用户以为不填 key 也能查。
 */
class CourierEnterpriseActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                EnterpriseScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun EnterpriseScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { CourierStore(context.applicationContext) }
    val api = remember { CourierEnterpriseApi(context.applicationContext) }
    val scope = rememberCoroutineScope()

    var provider by remember {
        mutableStateOf(
            EnterpriseProvider.fromKey(store.enterpriseProvider) ?: EnterpriseProvider.KUAIDI100
        )
    }
    var key by remember { mutableStateOf(store.enterpriseKey) }
    var secret by remember { mutableStateOf(store.enterpriseSecret) }
    var customer by remember { mutableStateOf(store.enterpriseCustomer) }
    var callback by remember { mutableStateOf(store.enterpriseCallback) }
    var platform by remember { mutableStateOf(CourierPlatform.MAMA) }
    var carrierCode by remember { mutableStateOf(CourierPlatform.MAMA.enterpriseCarrier) }
    var trackingNo by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(platform) {
        carrierCode = platform.enterpriseCarrier
    }

    fun persistConfig() {
        store.enterpriseProvider = provider.key
        store.enterpriseKey = key.trim()
        store.enterpriseSecret = secret.trim()
        store.enterpriseCustomer = customer.trim()
        store.enterpriseCallback = callback.trim()
    }

    fun saveConfig() {
        persistConfig()
        message = if (store.hasEnterprise()) {
            "企业接口配置已保存"
        } else {
            "配置不完整：请补齐 key/secret 或 EBusinessID/AppKey"
        }
    }

    fun query() {
        persistConfig()
        if (!store.hasEnterprise()) {
            message = "先补齐企业接口配置"
            return
        }
        scope.launch {
            busy = true
            message = "正在查询 ${platform.title} 取件码…"
            val result = withContext(Dispatchers.IO) {
                runCatching { api.query(platform, trackingNo, phone, carrierCode) }
            }
            busy = false
            result.onSuccess {
                message = "${it.message} · 新增 ${it.added} · 更新 ${it.updated}"
            }.onFailure {
                message = it.message ?: "企业接口查询失败"
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().background(Color.White)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Text("‹", fontSize = 26.sp, color = TextPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text("企业接口增强", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("快递100 / 快递鸟 · 按单查询取件码", fontSize = 11.sp, color = TextSecondary)
            }
        }

        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("1. 企业账号", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(
                            "取件码接口是 B 端能力，需要企业账号并按单计费。App 不内置 key，也不发默认请求。",
                            fontSize = 10.sp, color = TextSecondary, lineHeight = 16.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(EnterpriseProvider.entries.toList(), key = { it.key }) { p ->
                                FilterChip(
                                    selected = provider == p,
                                    onClick = { provider = p },
                                    label = { Text(p.title, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HuebBlue,
                                        selectedLabelColor = Color.White,
                                        containerColor = Color.White,
                                        labelColor = TextSecondary
                                    )
                                )
                            }
                        }
                        Text(provider.subtitle, fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 6.dp))
                        if (provider == EnterpriseProvider.KUAIDI100) {
                            OutlinedTextField(
                                value = key,
                                onValueChange = { key = it.trim() },
                                label = { Text("key（企业授权码）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 9.dp)
                            )
                            OutlinedTextField(
                                value = secret,
                                onValueChange = { secret = it.trim() },
                                label = { Text("secret") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 7.dp)
                            )
                            OutlinedTextField(
                                value = callback,
                                onValueChange = { callback = it.trim() },
                                label = { Text("服务端回调地址（可选）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 7.dp)
                            )
                        } else {
                            OutlinedTextField(
                                value = customer,
                                onValueChange = { customer = it.trim() },
                                label = { Text("EBusinessID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 9.dp)
                            )
                            OutlinedTextField(
                                value = key,
                                onValueChange = { key = it.trim() },
                                label = { Text("AppKey") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 7.dp)
                            )
                        }
                        Button(
                            onClick = { saveConfig() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) { Text("保存配置", fontSize = 12.sp) }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DividerColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("2. 查取件码", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(
                            "先选平台，再填运单号和收件手机号。返回的码会直接写进快递首页，不上传。",
                            fontSize = 10.sp, color = TextSecondary, lineHeight = 16.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(
                                CourierPlatform.entries.filter { it.enterpriseCarrier.isNotBlank() }.toList(),
                                key = { it.key }
                            ) { p ->
                                FilterChip(
                                    selected = platform == p,
                                    onClick = { platform = p },
                                    label = { Text(p.short, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HuebBlue,
                                        selectedLabelColor = Color.White,
                                        containerColor = Color.White,
                                        labelColor = TextSecondary
                                    )
                                )
                            }
                        }
                        Text(
                            "平台只决定结果归到哪一类；快递公司编码要和运单实际承运商一致。",
                            fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 6.dp)
                        )
                        OutlinedTextField(
                            value = carrierCode,
                            onValueChange = { carrierCode = it.trim().lowercase().take(24) },
                            label = { Text("快递公司编码") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 9.dp)
                        )
                        Text(
                            "常用：yuantong / zhongtong / yunda / shentong / jd / shunfeng / debangkuaidi / danniao",
                            fontSize = 9.sp, color = TextSecondary, modifier = Modifier.padding(top = 3.dp)
                        )
                        OutlinedTextField(
                            value = trackingNo,
                            onValueChange = { trackingNo = it.trim().take(32) },
                            label = { Text("运单号") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 9.dp)
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
                            label = { Text("收件手机号") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth().padding(top = 7.dp)
                        )
                        Button(
                            onClick = { query() },
                            enabled = !busy && trackingNo.isNotBlank() && phone.length == 11,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) { Text(if (busy) "查询中…" else "查询并入库", fontSize = 12.sp) }
                        if (busy) {
                            CircularProgressIndicator(
                                color = HuebBlue,
                                modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally)
                            )
                        }
                    }
                }
            }

            if (message.isNotBlank()) {
                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = HuebBlueLight),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(message, fontSize = 11.sp, color = HuebBlue, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            item {
                Text(
                    "说明：本页只做单次查询，不代替服务端订阅/回调；企业接口的覆盖品牌、计费和开通状态以快递100/快递鸟后台为准。" +
                        "没有企业账号时，继续用短信、通知、无障碍和官方页面取码。",
                    fontSize = 10.sp, color = TextSecondary, lineHeight = 16.sp
                )
            }
        }
    }
}
