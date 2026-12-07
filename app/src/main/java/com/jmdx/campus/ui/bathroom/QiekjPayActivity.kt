package com.jmdx.campus.ui.bathroom

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.jmdx.campus.data.qiekj.QiekjApi
import com.jmdx.campus.data.qiekj.QiekjToken
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary

private const val PHONE = ""  // 不要把真实手机号写进源码；用户可在 H5 里自行输入

/** 充值页是独立 H5 会话；PHONE 为空时不预填，用户自己输入手机号。不要把真实号码写进源码。 */
private val PREFILL_JS = """
(function(){
  try{document.body.style.overflow='auto';}catch(e){}
  function fill(){
    var ins=document.querySelectorAll('input');
    for(var i=0;i<ins.length;i++){
      var el=ins[i];
      var ph=(el.placeholder||'')+'';
      if(ph.indexOf('手机')>=0&&!el.value){
        el.value='$PHONE';
        el.dispatchEvent(new Event('input',{bubbles:true}));
        el.dispatchEvent(new Event('change',{bubbles:true}));
      }
    }
  }
  fill(); setTimeout(fill,600); setTimeout(fill,1500);
})()
"""

/**
 * 通用小票充值页：胖乖官方 H5（/buyGold?shopId=...&token=...）。
 * 支付走页面自身的支付宝/微信/银联通道，本 App 只做容器。
 */
class QiekjPayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val token = QiekjToken.read(this).orEmpty()
        val url = "https://h5.qiekj.com/buyGold?shopId=${QiekjApi.BATHROOM_SHOP_ID}" +
            if (token.isNotBlank()) "&token=$token" else ""
        setContent {
            CampusTheme {
                PayScreen(url = url, onBack = { finish() })
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PayScreen(url: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("充值通用小票", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    // 学校/第三方 H5 在硬件加速下偶发整页不绘制，统一软件层
                    setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.userAgentString = settings.userAgentString + " QiekjApp/1.59.3"
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, u: String) {
                            view.evaluateJavascript(PREFILL_JS, null)
                        }
                    }
                    webChromeClient = WebChromeClient()
                    loadUrl(url)
                }
            }
        )
    }
}
