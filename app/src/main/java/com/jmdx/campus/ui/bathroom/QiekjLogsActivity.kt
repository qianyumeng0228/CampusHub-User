package com.jmdx.campus.ui.bathroom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 通用小票明细（消费/充值流水）。 */
class QiekjLogsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                LogsScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun LogsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var total by remember { mutableStateOf(0) }
    var items by remember { mutableStateOf<List<QiekjApi.QkTokenCoinLog>>(emptyList()) }

    LaunchedEffect(Unit) {
        loading = true
        val t = withContext(Dispatchers.IO) { QiekjToken.read(context) }
        if (t.isNullOrBlank()) {
            error = "没读到胖乖登录态"
            loading = false
            return@LaunchedEffect
        }
        val r = withContext(Dispatchers.IO) {
            runCatching { QiekjApi.fetchTokenCoinLogs(t, page = 1, pageSize = 50) }
                .getOrElse { 0 to emptyList() }
        }
        total = r.first
        items = r.second
        if (items.isEmpty()) error = "暂无明细（或登录态过期）"
        loading = false
    }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("通用小票明细", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            if (total > 0) Text("共 $total 条", Modifier.padding(end = 14.dp), fontSize = 12.sp, color = TextSecondary)
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = HuebBlue)
            }
            items.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(error, fontSize = 13.sp, color = TextSecondary)
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                items(items) { log ->
                    val consume = log.subType == 201 || log.type == 200
                    val yuan = log.amount / 100.0
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                log.remark.ifBlank { "河北经贸大学浴室" },
                                Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TextPrimary
                            )
                            Text(
                                (if (consume) "-" else "+") + String.format("%.2f 元", yuan),
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                color = if (consume) Color(0xFFD14343) else Color(0xFF2E9E5B)
                            )
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(
                                log.remark.ifBlank { "河北经贸大学浴室" },
                                Modifier.weight(1f), fontSize = 11.sp, color = TextSecondary
                            )
                            Text(log.createdAt, fontSize = 11.sp, color = TextSecondary)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            Text(
                                "余额 ${String.format("%.2f", log.afterAmount / 100.0)} 元" +
                                    if (log.presentAmount > 0) "  赠送 ${String.format("%.2f", log.presentAmount / 100.0)} 元" else "",
                                fontSize = 10.sp, color = TextSecondary
                            )
                        }
                    }
                    HorizontalDivider(color = Color(0xFFEDEFF3))
                }
                item { Box(Modifier.height(24.dp)) }
            }
        }
    }
}
