package com.jmdx.campus.ui.seat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

/**
 * 图书馆座位（座位精灵）。
 *
 * libapp.hueb.edu.cn 是 ASP.NET 的座位系统，所有页面都校验微信 openid/session：
 * 外部直接打开 Menu.aspx / UserBinding/index.aspx 一律 302 → Seat/ErrorInfo.aspx?ErrorParm=1（非法进入）。
 * ErrorParm=12 是「未绑定!请先去个人中心绑定!」。
 * 所以只能把链接交给微信内置浏览器（公众号里已绑定 openid）打开。
 */
class SeatActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                SeatScreen(onBack = { finish() })
            }
        }
    }
}

private const val MENU_URL = "https://libapp.hueb.edu.cn/Seat/Menu.aspx"
private const val BIND_URL = "https://libapp.hueb.edu.cn/UserBinding/index.aspx"

@Composable
private fun SeatScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("图书馆座位", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text("座位精灵", Modifier.padding(end = 12.dp), fontSize = 11.sp, color = TextSecondary)
        }

        Card(
            Modifier.fillMaxWidth().padding(14.dp),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("河北经贸大学图书馆 · 座位精灵", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(
                    "座位系统绑定在微信 openid 上，App 直接打开一律被拦成「非法进入」。" +
                        "点下面按钮复制链接并拉起微信，在微信里打开即可正常进个人中心、座位预约。",
                    fontSize = 13.sp, color = TextSecondary, lineHeight = 20.sp
                )
            }
        }

        Card(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EntryRow(
                    title = "个人中心 / 座位预约",
                    subtitle = "Seat/Menu.aspx",
                    onClick = { copyAndWeChat(context, MENU_URL) }
                )
                EntryRow(
                    title = "绑定学号",
                    subtitle = "UserBinding/index.aspx",
                    onClick = { copyAndWeChat(context, BIND_URL) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "规则：8:00–22:00（周一 14:00 起），21:00 后不能新选座，21:40 自动释放；同一学号 30 分钟内只能选座 2 次。",
            Modifier.padding(horizontal = 20.dp),
            fontSize = 11.sp, color = TextSecondary, lineHeight = 17.sp
        )
    }
}

@Composable
private fun EntryRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(HuebBlue, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 10.sp, color = Color.White.copy(alpha = 0.75f))
        }
        TextButton(onClick = onClick) {
            Text("打开", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun copyAndWeChat(context: Context, url: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("图书馆座位", url))
    val launch = context.packageManager.getLaunchIntentForPackage("com.tencent.mm")
    if (launch != null) {
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launch) }
        Toast.makeText(context, "链接已复制，粘贴到微信任意聊天里点开", Toast.LENGTH_LONG).show()
    } else {
        Toast.makeText(context, "没装微信，链接已复制", Toast.LENGTH_SHORT).show()
    }
}
