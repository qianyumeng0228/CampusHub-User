package com.jmdx.campus.ui.about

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
import androidx.compose.foundation.Image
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.R
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

private const val QQ_GROUP_URL = "https://qm.qq.com/q/kVuGTFhXJ6"
private const val QQ_GROUP_NUMBER = "1056016756"
private const val PROJECT_URL = "https://github.com/qianyumeng0228/CampusHub-User"
private const val AUTHOR_URL = "https://github.com/qianyumeng0228"

class JoinUsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { JoinUsScreen(onBack = { finish() }) } }
    }
}

class ProjectActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { ProjectScreen(onBack = { finish() }) } }
    }
}

class AuthorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { AuthorScreen(onBack = { finish() }) } }
    }
}

@Composable
private fun AboutTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
        Text(title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
    }
}

@Composable
private fun JoinUsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        AboutTopBar("加入我们", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("经贸校园通1", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text("QQ 群 · $QQ_GROUP_NUMBER", fontSize = 13.sp, color = TextSecondary)
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(R.drawable.qq_group),
                        contentDescription = "经贸校园通 QQ 群二维码",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(360.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("扫一扫二维码，加入群聊", fontSize = 12.sp, color = TextSecondary)
                }
            }
            Button(
                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(QQ_GROUP_URL))) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp)
            ) { Text("一键加入 QQ 群", fontSize = 15.sp) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("群号", fontSize = 11.sp, color = TextSecondary)
                    Text(QQ_GROUP_NUMBER, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("QQ群号", QQ_GROUP_NUMBER))
                    Toast.makeText(context, "群号已复制", Toast.LENGTH_SHORT).show()
                }) { Text("一键复制", fontSize = 13.sp, color = HuebBlue) }
            }
        }
    }
}

@Composable
private fun ProjectScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        AboutTopBar("项目地址", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("经贸校园通", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text("项目构思", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = HuebBlue)
            Text(
                "把河北经贸大学学生日常要用的校园服务收进一个轻量 App：课表、成绩、考试、空教室、校园跑、体测、图书馆、浴室、洗衣、快递和生活服务，不用在多个公众号、小程序和网页之间来回找入口。",
                fontSize = 13.sp, color = TextSecondary, lineHeight = 22.sp
            )
            Text(
                "设计上坚持三件事：学校系统只做入口和本地展示，账号密码不落到服务端；重要状态在云端只保存必要信息；界面保持简单直接，打开就能找到要办的事。",
                fontSize = 13.sp, color = TextSecondary, lineHeight = 22.sp
            )
            Text("当前包含", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(
                "Android 用户端 · 独立管理端 · 邮箱账号与会员体系 · 校园服务聚合",
                fontSize = 13.sp, color = TextSecondary, lineHeight = 22.sp
            )
            Button(
                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PROJECT_URL))) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp)
            ) { Text("打开 GitHub 项目", fontSize = 15.sp) }
        }
    }
}

@Composable
private fun AuthorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        AboutTopBar("关于作者", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("耄耋", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text("河北经贸大学 · 学生开发者", fontSize = 13.sp, color = TextSecondary)
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("作者信息", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text(
                        "关注 Android、网络安全和校园数字化工具。做这个项目的出发点，是把自己每天要用的校园服务做成一个真正顺手的入口。",
                        fontSize = 13.sp, color = TextSecondary, lineHeight = 21.sp
                    )
                }
            }
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("代表作", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text("· 经贸校园通 Android App", fontSize = 13.sp, color = TextSecondary)
                    Text("· 校园通管理端", fontSize = 13.sp, color = TextSecondary)
                    Text("· 校园跑 / 体测 / 图书馆服务集成", fontSize = 13.sp, color = TextSecondary)
                }
            }
            Button(
                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AUTHOR_URL))) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp)
            ) { Text("打开作者 GitHub 主页", fontSize = 15.sp) }
        }
    }
}
