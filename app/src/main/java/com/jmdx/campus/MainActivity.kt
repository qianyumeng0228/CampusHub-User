package com.jmdx.campus

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jmdx.campus.ui.CampusApp
import com.jmdx.campus.ui.theme.CampusTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 恢复上次保存的统一身份认证 cookie 快照（门户/教务/一卡通共用）
        runCatching { com.jmdx.campus.data.webvpn.HuebCookieStore.restoreSaved(this) }
        requestNotificationPermission()
        val initialTab = intent?.getIntExtra("tab", 0) ?: 0
        setContent {
            CampusTheme {
                CampusApp(initialTab = initialTab)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching { com.jmdx.campus.data.webvpn.HuebCookieStore.snapshot(this) }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }
}
