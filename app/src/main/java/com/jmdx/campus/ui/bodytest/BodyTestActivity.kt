package com.jmdx.campus.ui.bodytest

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.bodytest.BodyTestApi
import com.jmdx.campus.data.bodytest.BodyTestCloudApi
import com.jmdx.campus.data.bodytest.BodyTestData
import com.jmdx.campus.data.bodytest.BodyTestStore
import com.jmdx.campus.data.bodytest.BodyTestYear
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 体测成绩：动呗学生健康助手（青少年健康服务平台）。
 *
 * 该平台登录强制走微信 OAuth（appid wx8013ec0962d06dd9）+ 关注公众号，
 * 会话只存在于微信内置浏览器，任何原生 App 都拿不到 sessionId，接口直连一律 A0230。
 * 所以这里做落地页：一键把授权地址交给微信内置浏览器打开，回来即可查成绩。
 */
class BodyTestActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val extraSession = intent.getStringExtra("session_id")?.trim().orEmpty()
        if (extraSession.isNotEmpty()) BodyTestStore.save(this, extraSession)
        val deviceId = BodyTestCloudApi.deviceId(this)
        var session = BodyTestStore.get(this)
        if (session.isEmpty() && !BodyTestStore.isLoggedOut(this)) {
            Thread {
                val cloudSession = BodyTestCloudApi.fetchSession(deviceId)
                if (!cloudSession.isNullOrBlank()) {
                    BodyTestStore.save(this, cloudSession)
                    runOnUiThread { recreate() }
                }
            }.start()
        }
        setContent {
            CampusTheme {
                if (session.isNotEmpty()) {
                    BodyTestScoresScreen(
                        session = session,
                        onBack = { finish() },
                        onLogout = {
                            BodyTestStore.clear(this)
                            Thread { BodyTestCloudApi.clearSession(deviceId) }.start()
                            recreate()
                        }
                    )
                } else {
                    BodyTestScreen(
                        onBack = { finish() },
                        onQrLogin = {
                            startActivity(Intent(this, BodyTestQrActivity::class.java))
                        },
                        onScanImport = {
                            startActivity(Intent(this, BodyTestScanActivity::class.java))
                        }
                    )
                }
            }
        }
    }
}

/**
 * 用 dabiaole 这套 appid：redirect_uri 走 http，不会触发 school-wx 那张证书在微信里报错。
 * wx8013ec0962d06dd9 + https://school-wx... 的组合在微信里会弹「网站证书有问题」。
 */
private const val PLAIN_ENTRY = "http://weixin.dabiaole.cn/wx_student/u_index.html"

private const val OAUTH_URL =
    "https://open.weixin.qq.com/connect/oauth2/authorize?appid=wx26687cc9303f90f1" +
        "&redirect_uri=http%3A%2F%2Fweixin.dabiaole.cn%2Fwx_student%2Fu_index.html" +
        "&response_type=code&scope=snsapi_userinfo#wechat_redirect"

@Composable
private fun BodyTestScreen(onBack: () -> Unit, onQrLogin: () -> Unit, onScanImport: () -> Unit) {
    val context = LocalContext.current

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("体测成绩", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text("动呗 · 学生健康助手", Modifier.padding(end = 12.dp), fontSize = 11.sp, color = TextSecondary)
        }

        Card(
            Modifier.fillMaxWidth().padding(14.dp),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("河北经贸大学体测平台", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(
                    "学校用的是「动呗学生健康助手」（青少年健康服务平台）。" +
                        "平台登录强制走微信授权并关注公众号，成绩数据只对微信会话开放，" +
                        "所以必须用微信打开。",
                    fontSize = 13.sp, color = TextSecondary, lineHeight = 20.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "点下面按钮会复制平台默认入口（http，不走证书）并拉起微信，粘到任意聊天点开即可授权。",
                    fontSize = 13.sp, color = TextSecondary, lineHeight = 20.sp
                )
            }
        }

        Card(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("扫码登录（自动获取 session）", onClick = onQrLogin)
                PrimaryButton("扫一扫导入会话", onClick = onScanImport)
                PrimaryButton("复制链接并打开微信") {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("体测查询", PLAIN_ENTRY))
                    val ok = openWeChat(context)
                    Toast.makeText(
                        context,
                        if (ok) "链接已复制，粘贴到微信任意聊天里点开即可授权" else "没装微信",
                        Toast.LENGTH_LONG
                    ).show()
                }
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("体测查询", OAUTH_URL))
                    Toast.makeText(context, "授权链接已复制，微信里粘贴打开", Toast.LENGTH_SHORT).show()
                }) {
                    Text("复制授权链接", fontSize = 13.sp, color = HuebBlue)
                }
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("体测入口", PLAIN_ENTRY))
                    Toast.makeText(context, "备用入口已复制（http，无证书问题）", Toast.LENGTH_SHORT).show()
                }) {
                    Text("复制备用入口（http）", fontSize = 13.sp, color = HuebBlue)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "流程：微信授权 → 关注「青少年健康服务平台」公众号 → 绑定手机号 → 绑定学号 → 体测成绩",
            Modifier.padding(horizontal = 20.dp),
            fontSize = 11.sp, color = TextSecondary, lineHeight = 17.sp
        )
    }
}

@Composable
private fun BodyTestScoresScreen(session: String, onBack: () -> Unit, onLogout: () -> Unit) {
    val context = LocalContext.current
    var data by remember { mutableStateOf<BodyTestData?>(null) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(session) {
        try {
            data = withContext(Dispatchers.IO) { BodyTestApi.fetch(session) }
        } catch (e: Exception) {
            error = e.message ?: "体测数据读取失败"
        }
    }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("体测成绩", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text("已登录", Modifier.padding(end = 4.dp), fontSize = 11.sp, color = HuebBlue)
            TextButton(onClick = onLogout) {
                Text("退出登录", fontSize = 12.sp, color = Color(0xFFB3261E))
            }
        }

        when {
            error.isNotEmpty() -> Column(Modifier.padding(20.dp)) {
                Text("读取失败：$error", fontSize = 14.sp, color = Color(0xFFB3261E))
                TextButton(onClick = onLogout) { Text("退出登录并重新扫码", color = HuebBlue) }
            }
            data == null -> Column(
                Modifier.fillMaxWidth().padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = HuebBlue)
                Spacer(Modifier.height(12.dp))
                Text("正在读取体测成绩…", fontSize = 13.sp, color = TextSecondary)
            }
            else -> Column(
                Modifier.fillMaxWidth().padding(14.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val d = data!!
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(d.student.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("${d.student.schoolName} · ${d.student.studentNo}", fontSize = 13.sp, color = TextSecondary)
                    }
                }
                if (d.years.isEmpty()) {
                    Text("暂无已出分的体测记录", fontSize = 13.sp, color = TextSecondary)
                }
                d.years.forEach { BodyTestYearCard(it) }
            }
        }
    }
}

@Composable
private fun BodyTestYearCard(year: BodyTestYear) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${year.year} 学年 · ${year.gradeName}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text("${year.totalScore} 分 · ${year.level}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = HuebBlue)
            }
            ScoreRow("身高/体重/BMI", "${year.height} cm / ${year.weight} kg / ${year.bmi}")
            ScoreRow("肺活量", "${year.vitalCapacity} ml")
            ScoreRow("50m / 坐位体前屈", "${year.run50} s / ${year.sitReach} cm")
            ScoreRow("立定跳远 / 引体向上", "${year.standingJump} cm / ${year.pullUp} 个")
            ScoreRow("1000m", year.run1000)
            ScoreRow("标准分", year.standardScore)
        }
    }
}

@Composable
private fun ScoreRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = TextSecondary)
        Text(value.ifBlank { "—" }, fontSize = 12.sp, color = TextPrimary)
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().background(HuebBlue, RoundedCornerShape(22.dp)).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(text, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 微信不接 http VIEW intent，只能拉起微信主界面，让用户粘贴已复制的授权链接。 */
private fun openWeChat(context: Context): Boolean {
    val launch = context.packageManager.getLaunchIntentForPackage("com.tencent.mm") ?: return false
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(launch) }.isSuccess
}
