package com.jmdx.campus.ui.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.account.AccountStore
import com.jmdx.campus.data.course.JwxtSession
import com.jmdx.campus.data.profile.HuebProfile
import com.jmdx.campus.data.webvpn.CampusWebVpn
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfileScreen(
    loggedIn: Boolean,
    courseCount: Int,
    semesterLabel: String,
    studentLabel: String,
    lastSync: String?,
    onOpenLogin: () -> Unit,
    onOpenUrl: (String, String) -> Unit,
    onOpenGpa: () -> Unit,
    onOpenBathroom: () -> Unit,
    onOpenCookieBackup: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenMembership: () -> Unit
) {
    val profile = HuebProfile.profile
    val context = LocalContext.current
    var accountEmail by remember { mutableStateOf(AccountStore.email(context)) }
    var aboutDialog by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) accountEmail = AccountStore.email(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var loggedInState by remember { mutableStateOf(loggedIn) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 28.dp)
    ) {
        Text(profile.displayName, fontSize = 12.sp, color = TextSecondary)
        Spacer(Modifier.height(2.dp))
        Text("经贸校园通", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)

        Spacer(Modifier.height(12.dp))
        Card(
            onClick = onOpenAccount,
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("校园通账号", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text(
                        if (accountEmail.isBlank()) "未登录 · 支持邮箱注册登录"
                        else accountEmail + if (AccountStore.active(context)) " · 校园会员" else " · 普通用户",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
                TextButton(onClick = onOpenAccount) {
                    Text(if (accountEmail.isBlank()) "登录 / 注册" else "账号管理", fontSize = 12.sp, color = HuebBlue)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Card(
            onClick = onOpenMembership,
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("会员中心", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text(
                        if (AccountStore.active(context)) "校园会员 · 有效期至 ${formatAccountDate(AccountStore.expiresAt(context))}"
                        else "月卡 ¥1 · 年卡 ¥6 · 终身卡 ¥16",
                        fontSize = 11.sp, color = TextSecondary
                    )
                }
                Text("查看 ›", fontSize = 12.sp, color = HuebBlue)
            }
        }
        Spacer(Modifier.height(14.dp))
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = HuebBlueLight)) {
            Column(Modifier.padding(16.dp)) {
                val title = when {
                    courseCount > 0 -> "已同步真实课表"
                    loggedInState -> "已登录，等待同步"
                    else -> "当前为本地演示模式"
                }
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HuebBlue)
                Spacer(Modifier.height(4.dp))
                val detail = when {
                    courseCount > 0 -> buildString {
                        if (studentLabel.isNotBlank()) append(studentLabel).append('\n')
                        append("$semesterLabel · $courseCount 门课")
                        lastSync?.let { append(" · 同步于 $it") }
                    }
                    loggedInState -> "已读到教务登录态，点下方按钮拉取本学期课表。"
                    else -> "课表使用示例数据。登录教务后，登录态只保存在本机 WebView Cookie 中，服务器不保存学号与密码。"
                }
                Text(detail, fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onOpenLogin,
                    colors = ButtonDefaults.buttonColors(containerColor = HuebBlue),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (loggedInState) "重新登录 / 同步课表" else "登录教务系统")
                }
                if (loggedInState) {
                    TextButton(
                        onClick = {
                            JwxtSession.logout()
                            loggedInState = false
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Text("退出登录（清除 Cookie）", fontSize = 11.sp, color = TextSecondary)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(16.dp)) {
                Text("教务服务", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                ServiceRow("个人门户（一网通办）", "校外入口：教务、待办、一卡通、图书") {
                    onOpenUrl(CampusWebVpn.EAHALL_HOME, "个人门户")
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("成绩查询", "本学期成绩与绩点") {
                    onOpenUrl(profile.gradeUrl, "成绩查询")
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("绩点计算", "按学年/学期/课程性质筛选，加权平均分与平均绩点") {
                    onOpenGpa()
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("浴室", "胖乖生活 · 河北经贸大学浴室 淋浴") {
                    onOpenBathroom()
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("登录态备份", "导出 / 导入统一身份认证 Cookie，重装免重登") {
                    onOpenCookieBackup()
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("考试安排", "考场、座位号与考试时间") {
                    onOpenUrl(profile.examUrl, "考试安排")
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("空教室查询", "按场地名称或编号查空闲教室") {
                    onOpenUrl(profile.emptyRoomUrl, "空教室查询")
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("教务系统主页", "培养方案、选课、学籍信息") {
                    onOpenUrl(profile.jwxtHomeUrl, "教务系统")
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                ServiceRow("校园网认证", "仅校园内 SSID 使用，校外 VPN 不能代替") {
                    onOpenUrl(profile.campusNetwork.authUrl, "校园网认证")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(16.dp)) {
                Text("学校配置", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                InfoRow("学校代码", profile.id)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                InfoRow("统一认证", profile.casUrl)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                InfoRow("教务系统", profile.jwxtBaseUrl)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                InfoRow("校园网认证", profile.campusNetwork.authUrl)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DividerColor)
                InfoRow("学期开始", profile.semesterStart)
            }
        }

        Spacer(Modifier.height(16.dp))
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(16.dp)) {
                Text("关于", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                AboutRow("版本") {
                    context.startActivity(Intent(context, com.jmdx.campus.ui.about.VersionActivity::class.java))
                }
                HorizontalDivider(Modifier.padding(vertical = 5.dp), color = DividerColor)
                AboutRow("使用须知") { aboutDialog = "notice" }
                HorizontalDivider(Modifier.padding(vertical = 5.dp), color = DividerColor)
                AboutRow("项目地址") {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/qianyumeng0228/CampusHub-User")))
                }
                HorizontalDivider(Modifier.padding(vertical = 5.dp), color = DividerColor)
                AboutRow("关于作者") {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/qianyumeng0228")))
                }
            }
        }
    }

    aboutDialog?.let { type ->
        AlertDialog(
            onDismissRequest = { aboutDialog = null },
            title = {
                Text("使用须知", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            },
            text = {
                Text(
                    "1. 本应用为校园生活辅助工具，学校服务入口与数据以学校实际系统为准。\n\n" +
                        "2. 教务、一卡通、体测、校园跑等账号密码和登录态只保存在本机，不上传到本应用服务器。\n\n" +
                        "3. 使用本应用即表示你同意遵守河北经贸大学相关管理规定；请妥善保管个人账号。",
                    fontSize = 13.sp, color = TextSecondary, lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { aboutDialog = null }) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun AboutRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, color = TextPrimary, modifier = Modifier.weight(1f))
        Text("›", fontSize = 16.sp, color = HuebBlue)
    }
}

private fun formatAccountDate(ts: Long): String =
    if (ts <= 0) "—" else SimpleDateFormat("yyyy/MM/dd", Locale.CHINA).format(Date(ts * 1000))

@Composable
private fun ServiceRow(label: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 13.sp, color = TextPrimary)
        }
        Text("›", fontSize = 16.sp, color = HuebBlue)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = TextSecondary)
        Text(value, fontSize = 12.sp, color = TextPrimary)
    }
}
