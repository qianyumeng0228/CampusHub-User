package com.jmdx.campus.ui.life

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.jmdx.campus.data.profile.HuebProfile
import com.jmdx.campus.data.qiekj.QiekjApi
import com.jmdx.campus.data.qiekj.QiekjToken
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

private data class LifeInfo(
    val title: String,
    val headline: String,
    val detail: String,
    val extra: String,
    val copyText: String? = null
)

@Composable
fun LifeScreen(
    onOpenUrl: (String, String) -> Unit,
    onOpenWaterCard: () -> Unit,
    onOpenOneCard: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenCourier: () -> Unit,
    onOpenBathroom: () -> Unit,
    onOpenLaundry: () -> Unit,
    onOpenBodyTest: () -> Unit,
    onOpenCampusRun: () -> Unit,
    onOpenSeat: () -> Unit
) {
    val context = LocalContext.current
    val profile = HuebProfile.profile
    var dialog by remember { mutableStateOf<LifeInfo?>(null) }
    var bathSummary by remember { mutableStateOf("实时空位") }

    LaunchedEffect(Unit) {
        val t = withContext(Dispatchers.IO) { QiekjToken.read(context) }
        if (!t.isNullOrBlank()) {
            val list = withContext(Dispatchers.IO) {
                runCatching { QiekjApi.listShowerDevices(t) }.getOrElse { emptyList() }
            }
            if (list.isNotEmpty()) {
                val total = list.size
                val busy = list.count { it.status == 20 }
                val rate = busy * 100.0 / total
                bathSummary = String.format("空闲 %d / 共 %d · 使用率 %.1f%%", total - busy, total, rate)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("生活服务", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text("官方服务优先接入，查不到的写明去哪查", fontSize = 12.sp, color = TextSecondary)
            }
        }
        item {
            LifeCard(
                title = "校园网认证",
                value = "经贸无线校园",
                detail = "连上 SSID 后在这里打开认证页；校外访问校内系统需要先连校园网或 WebVPN",
                action = "去认证",
                highlight = true
            ) { onOpenUrl(profile.campusNetwork.authUrl, "校园网认证") }
        }
        item {
            LifeCard(
                title = "一卡通",
                value = "官方校园卡",
                detail = "余额、流水、校园码、充值、挂失都在学校官方一卡通平台内完成",
                action = "打开一卡通",
                highlight = true
            ) { onOpenOneCard() }
        }
        item {
            LifeCard(
                title = "图书资源",
                value = "WebVPN 校外访问",
                detail = "知网、万方、读秀、超星、EBSCO 等数据库；校外先登录学校 WebVPN",
                action = "打开资源",
                highlight = true
            ) { onOpenLibrary() }
        }
        item {
            LifeCard(
                title = "快递驿站",
                value = "京东 · 顺丰 · 菜鸟 · 多多 · 丰巢 · 近邻宝 · 德邦 · 妈妈 · 兔喜",
                detail = "聚合待取数量和取件码；菜鸟用淘宝身份码，菜鸟 App 里的可能不识别",
                action = "查看快递"
            ) { onOpenCourier() }
        }
        item {
            LifeCard(
                title = "浴室",
                value = bathSummary,
                detail = "一餐小广场对面，男浴一层、女浴两层；胖乖生活扫码开洗，选空位直接出水",
                action = "去开洗",
                highlight = true
            ) { onOpenBathroom() }
        }
        item {
            LifeCard(
                title = "洗衣",
                value = "胖乖生活 · 宿舍洗衣机",
                detail = "宿舍楼下洗衣机用胖乖生活扫码启动；已接入本宿舍楼洗衣机二维码入口",
                action = "打开洗衣机",
                highlight = true
            ) { onOpenLaundry() }
        }
        item {
            LifeCard(
                title = "开水房",
                value = "6:30–23:00",
                detail = "水房刷校园卡；宿舍楼下和北三教的打水机用社慧通校园水卡，绑定后可查余额和流水",
                action = "社慧通校园",
                highlight = true
            ) { onOpenWaterCard() }
        }
        item {
            LifeCard(
                title = "食堂",
                value = "一餐 · 二餐 · 三餐 · 六餐",
                detail = "六餐三层为特色餐厅；窗口支持校园卡与支付宝",
                action = "营业说明"
            ) {
                dialog = LifeInfo(
                    title = "食堂",
                    headline = "一餐 · 二餐 · 三餐 · 六餐",
                    detail = "六餐三层是特色餐厅，其余为一餐、二餐、三餐。",
                    extra = "窗口支持校园卡和支付宝；菜单与营业时间以现场公示为准，本应用不做排队和人流预测。"
                )
            }
        }
        item {
            LifeCard(
                title = "图书馆座位",
                value = "座位精灵",
                detail = "图书馆选座在微信公众号「座位精灵」内完成，本应用只做入口跳转",
                action = "个人中心 / 座位预约"
            ) { onOpenSeat() }
        }

        item {
            LifeCard(
                title = "体测成绩",
                value = "动呗学生健康助手",
                detail = "河北经贸大学体测成绩查询入口；微信内登录后查看各学年总分与单项成绩",
                action = "查体测",
                highlight = true
            ) { onOpenBodyTest() }
        }
        item {
            LifeCard(
                title = "校园跑",
                value = "斯泰麟运动",
                detail = "校园跑入口；微信扫码授权后可查看今日路线与记录，并一键按 7–12 km/h 随机速度自动完成今日打卡",
                action = "看校园跑",
                highlight = true
            ) { onOpenCampusRun() }
        }
        item {
            Text(
                text = "营业时间与位置来自方案调研，实际以现场公示为准；余额、包裹、拥挤度这类实时数据学校未开放接口，本应用不做假数据。",
                fontSize = 11.sp,
                color = TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }

    dialog?.let { info ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            containerColor = Color.White,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(info.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(info.headline, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = HuebBlue)
                    Spacer(Modifier.height(6.dp))
                    Text(info.detail, fontSize = 13.sp, color = TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    Text(info.extra, fontSize = 12.sp, color = TextSecondary)
                }
            },
            confirmButton = {
                if (info.copyText != null) {
                    TextButton(onClick = {
                        copyToClipboard(context, info.copyText)
                        Toast.makeText(context, "已复制「${info.copyText}」，去微信搜索", Toast.LENGTH_SHORT).show()
                        dialog = null
                    }) { Text("复制名称") }
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text("知道了") }
            }
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("campus", text))
}

@Composable
private fun LifeCard(
    title: String,
    value: String,
    detail: String,
    action: String,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) HuebBlueLight else Color.White
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 13.sp, color = TextSecondary)
                Spacer(Modifier.weight(1f))
                Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HuebBlue)
            }
            Spacer(Modifier.height(6.dp))
            Text(detail, fontSize = 12.sp, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            Text("$action ›", fontSize = 12.sp, color = HuebBlue, modifier = Modifier.fillMaxWidth())
        }
    }
}
