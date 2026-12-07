package com.jmdx.campus.ui.courier

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.jmdx.campus.ui.theme.CampusTheme
import com.journeyapps.barcodescanner.BarcodeEncoder

/**
 * 身份码条形码横屏展示页。固定 landscape，点屏幕返回身份码弹窗。
 */
class BarcodeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val code = intent.getStringExtra(EXTRA_CODE).orEmpty()
        setContent {
            CampusTheme {
                BarcodeScreen(code = code, onFinish = { finish() })
            }
        }
    }

    companion object {
        private const val EXTRA_CODE = "barcode"

        fun intent(context: Context, code: String): Intent =
            Intent(context, BarcodeActivity::class.java).putExtra(EXTRA_CODE, code)
    }
}

@Composable
private fun BarcodeScreen(code: String, onFinish: () -> Unit) {
    val bitmap = remember(code) {
        runCatching {
            BarcodeEncoder().encodeBitmap(code, BarcodeFormat.CODE_128, 1600, 400)
        }.getOrNull()
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF090909)).clickable { onFinish() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 34.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                code,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = Color.White
            )
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "身份码条形码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                        .padding(top = 12.dp, bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                )
            }
            Text("点击屏幕恢复", fontSize = 12.sp, color = Color(0x99FFFFFF))
        }
    }
}
