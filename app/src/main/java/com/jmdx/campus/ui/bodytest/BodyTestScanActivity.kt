package com.jmdx.campus.ui.bodytest

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.bodytest.BodyTestStore
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import com.google.zxing.integration.android.IntentIntegrator

class BodyTestScanActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { BodyTestScanScreen(onScan = { startScan() }, onBack = { finish() }) } }
    }

    private fun startScan() {
        IntentIntegrator(this)
            .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
            .setPrompt("扫描体测会话二维码")
            .setBeepEnabled(false)
            .initiateScan()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data) ?: return
        val raw = result.contents ?: return
        val sid = extractSession(raw)
        if (sid == null) {
            Toast.makeText(this, "二维码不是体测会话码", Toast.LENGTH_SHORT).show()
            return
        }
        BodyTestStore.save(this, sid)
        startActivity(Intent(this, BodyTestActivity::class.java))
        finish()
    }

    private fun extractSession(raw: String): String? {
        val candidates = listOf(
            raw.substringAfter("campushub://bodytest/session/", ""),
            raw.substringAfter("sessionId=", ""),
            raw
        )
        for (candidate in candidates) {
            val value = candidate.substringBefore("&").substringBefore(" ").trim()
            if (Regex("[0-9a-fA-F]{32}").matches(value)) return value
        }
        return null
    }
}

@Composable
private fun BodyTestScanScreen(onScan: () -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(PageBackground).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Text("← 返回", color = HuebBlue)
        }
        Text("扫码导入体测会话", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Text(
            "扫描云端或浏览器导出的会话二维码，内容格式：campushub://bodytest/session/<32位sessionId>",
            Modifier.padding(top = 12.dp), fontSize = 13.sp, color = TextSecondary
        )
        TextButton(onClick = onScan, modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
            Text("打开相机扫码", color = Color.White, modifier = Modifier
                .fillMaxWidth()
                .background(HuebBlue, RoundedCornerShape(22.dp))
                .padding(vertical = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
