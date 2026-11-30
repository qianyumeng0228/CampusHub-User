package com.jmdx.campus.ui.bodytest

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.bodytest.BodyTestCloudApi
import com.jmdx.campus.data.bodytest.BodyTestStore
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL

class BodyTestQrActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { BodyTestQrScreen(onBack = { finish() }) } }
    }
}

@Composable
private fun BodyTestQrScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var status by remember { mutableStateOf("正在创建云微信登录二维码…") }
    var qr by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(Unit) {
        val deviceId = BodyTestCloudApi.deviceId(context)
        val qrInfo = withContext(Dispatchers.IO) { BodyTestCloudApi.createWechatQr(deviceId) }
        if (qrInfo == null) {
            status = "云端二维码创建失败"
            return@LaunchedEffect
        }
        val uuid = qrInfo.optString("uuid")
        val qrUrl = qrInfo.optString("qrUrl")
        if (uuid.isBlank() || qrUrl.isBlank()) {
            status = "云端二维码参数异常"
            return@LaunchedEffect
        }
        qr = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeStream(URL(qrUrl).openStream()) }.getOrNull()
        }
        status = "用微信扫一扫登录，登录后自动获取 session"

        while (isActive) {
            val result = withContext(Dispatchers.IO) { BodyTestCloudApi.pollWechatQr(uuid) }
            val sid = result?.optString("sessionId").orEmpty()
            if (sid.isNotBlank()) {
                BodyTestStore.save(context, sid)
                status = "已获取登录会话，正在打开成绩页"
                context.startActivity(Intent(context, BodyTestActivity::class.java))
                (context as? ComponentActivity)?.finish()
                return@LaunchedEffect
            }
            if (result?.optString("status") == "error") {
                status = "登录同步失败：" + result.optString("error", "未知错误")
            }
            delay(2000)
        }
    }

    Column(
        Modifier.fillMaxSize().background(PageBackground).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Text("← 返回", color = HuebBlue)
        }
        Text("体测扫码登录", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(16.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (qr != null) {
                    Image(
                        bitmap = qr!!.asImageBitmap(),
                        contentDescription = "微信登录二维码",
                        modifier = Modifier.size(260.dp)
                    )
                } else {
                    CircularProgressIndicator(color = HuebBlue, modifier = Modifier.size(48.dp).padding(4.dp))
                }
                Text("用微信扫一扫", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text(
                    "扫码后云端微信完成登录，自动同步 StudentSessionId 并返回成绩页。",
                    fontSize = 12.sp, color = TextSecondary
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(status, fontSize = 13.sp, color = TextSecondary)
    }
}
