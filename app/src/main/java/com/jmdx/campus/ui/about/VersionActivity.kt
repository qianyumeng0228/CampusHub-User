package com.jmdx.campus.ui.about

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.jmdx.campus.BuildConfig
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val VERSION_URL = "https://shizukux-hw.xiaoyuanqiang.xyz/updates/version.json"

class VersionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { VersionScreen(onBack = { finish() }) } }
    }
}

@Composable
private fun VersionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var remote by remember { mutableStateOf<JSONObject?>(null) }

    fun checkUpdate() {
        if (checking) return
        checking = true
        status = "正在检查更新…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (URL(VERSION_URL).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 12000
                        requestMethod = "GET"
                    }
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    JSONObject(text)
                }
            }
            checking = false
            result.onSuccess { json ->
                remote = json
                val remoteCode = json.optInt("versionCode", 0)
                status = if (remoteCode > BuildConfig.VERSION_CODE) {
                    "发现新版本 ${json.optString("versionName")}"
                } else {
                    "当前已是最新版本"
                }
            }.onFailure {
                status = "检查失败：${it.message ?: "网络异常"}"
            }
        }
    }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("版本", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        }

        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(20.dp)) {
                    Text("当前版本", fontSize = 13.sp, color = TextSecondary)
                    Spacer(Modifier.height(5.dp))
                    Text("v${BuildConfig.VERSION_NAME}", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("versionCode ${BuildConfig.VERSION_CODE}", fontSize = 11.sp, color = TextSecondary)
                }
            }

            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("软件更新", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text("检查服务器上是否有新的校园通版本。", fontSize = 12.sp, color = TextSecondary)
                    Button(
                        onClick = { checkUpdate() },
                        enabled = !checking,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
                    ) {
                        if (checking) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White)
                        else Text("检查更新", fontSize = 15.sp)
                    }
                    if (status.isNotBlank()) {
                        Text(status, fontSize = 13.sp, color = if (status.contains("发现")) HuebBlue else TextSecondary)
                    }
                    remote?.let { json ->
                        val remoteCode = json.optInt("versionCode", 0)
                        if (remoteCode > BuildConfig.VERSION_CODE) {
                            Text("更新内容：${json.optString("notes", "无")}", fontSize = 12.sp, color = TextSecondary)
                            Button(
                                onClick = {
                                    val url = json.optString("apkUrl")
                                    if (url.isNotBlank()) context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp)
                            ) { Text("下载更新", fontSize = 15.sp) }
                        }
                    }
                }
            }
        }
    }
}
