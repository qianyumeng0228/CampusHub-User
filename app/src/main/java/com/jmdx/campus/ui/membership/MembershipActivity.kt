package com.jmdx.campus.ui.membership

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.account.AccountApi
import com.jmdx.campus.data.account.AccountStore
import com.jmdx.campus.ui.account.AccountActivity
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

class MembershipActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { MembershipScreen(onBack = { finish() }) } }
    }
}

@Composable
private fun MembershipScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = AccountStore.token(context)
    var plan by remember { mutableStateOf(AccountStore.plan(context)) }
    var active by remember { mutableStateOf(AccountStore.active(context)) }
    var daysLeft by remember { mutableStateOf(0) }
    var trialUsed by remember { mutableStateOf(false) }
    var plans by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(token.isNotBlank()) }
    var busy by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    fun applyResult(result: JSONObject) {
        plan = result.optString("plan", plan)
        active = result.optBoolean("active", active)
        daysLeft = result.optInt("daysLeft", 0)
        trialUsed = result.optBoolean("trialUsed", trialUsed)
        AccountStore.updateMembership(context, plan, active, result.optLong("expiresAt", 0L))
    }

    LaunchedEffect(Unit) {
        if (token.isBlank()) {
            loading = false
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            runCatching { AccountApi.membership(token) to AccountApi.plans() }
        }
        result.onSuccess {
            applyResult(it.first)
            val arr = it.second.optJSONArray("plans") ?: org.json.JSONArray()
            plans = (0 until arr.length()).map { i -> arr.getJSONObject(i) }
        }.onFailure { message = it.message ?: "读取会员信息失败" }
        loading = false
    }

    fun startTrial() {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { AccountApi.startTrial(token) } }
            busy = false
            result.onSuccess {
                applyResult(it)
                message = if (it.optBoolean("active")) "已领取 7 天校园会员" else it.optString("error", "领取失败")
            }.onFailure { message = it.message ?: "领取失败" }
        }
    }

    fun redeem() {
        if (busy || code.isBlank()) return
        busy = true
        message = ""
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { AccountApi.redeem(token, code.trim()) } }
            busy = false
            result.onSuccess {
                applyResult(it)
                message = if (it.optBoolean("active")) "会员已开通" else it.optString("error", "兑换失败")
                code = ""
            }.onFailure { message = it.message ?: "兑换失败" }
        }
    }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("会员中心", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        }

        if (token.isBlank()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("请先登录校园通账号", fontSize = 15.sp, color = TextPrimary)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { context.startActivity(Intent(context, AccountActivity::class.java)) }) {
                    Text("去登录")
                }
            }
            return@Column
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = if (active) HuebBlue else HuebBlueLight)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (active) "校园会员" else "普通用户",
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        color = if (active) Color.White else HuebBlue
                    )
                    Text(
                        if (active) "有效期剩余 $daysLeft 天" else "开通会员解锁更多校园服务权益",
                        fontSize = 12.sp,
                        color = if (active) Color.White.copy(alpha = 0.85f) else TextSecondary
                    )
                }
            }

            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("会员权益", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text("· 校园跑自动打卡记录与路线优化", fontSize = 13.sp, color = TextSecondary)
                    Text("· 洗衣/浴室设备状态提醒", fontSize = 13.sp, color = TextSecondary)
                    Text("· 课表、成绩云端同步与多端恢复", fontSize = 13.sp, color = TextSecondary)
                    Text("· 会员专属标识", fontSize = 13.sp, color = TextSecondary)
                }
            }

            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("会员套餐", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    if (plans.isEmpty()) {
                        PlanRow("校园会员 · 月卡", "¥1.00 / 30 天")
                        PlanRow("校园会员 · 年卡", "¥6.00 / 365 天")
                        PlanRow("校园会员 · 终身卡", "¥16.00 / 长期")
                    } else {
                        plans.forEach { item ->
                            val days = item.optInt("days")
                            val period = if (days >= 36500) "长期" else "$days 天"
                            PlanRow(
                                "校园会员 · " + item.optString("name"),
                                String.format(Locale.US, "¥%.2f / %s", item.optInt("price_cents") / 100.0, period)
                            )
                        }
                    }
                    Text("支付通道接入后可购买；当前支持会员码兑换。", fontSize = 11.sp, color = TextSecondary)
                }
            }

            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("会员码兑换", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.trim() },
                        singleLine = true,
                        label = { Text("输入会员码") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { redeem() }, enabled = !busy && code.isNotBlank(), modifier = Modifier.weight(1f)) {
                            Text("兑换", fontSize = 14.sp)
                        }
                        if (!active && !trialUsed) {
                            TextButton(onClick = { startTrial() }, enabled = !busy) {
                                Text("领取 7 天体验", fontSize = 12.sp, color = HuebBlue)
                            }
                        }
                    }
                }
            }

            if (busy) CircularProgressIndicator(color = HuebBlue, modifier = Modifier.align(Alignment.CenterHorizontally))
            if (message.isNotBlank()) Text(message, fontSize = 12.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun PlanRow(name: String, price: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, fontSize = 13.sp, color = TextPrimary, modifier = Modifier.weight(1f))
        Text(price, fontSize = 13.sp, color = HuebBlue, fontWeight = FontWeight.SemiBold)
    }
}
