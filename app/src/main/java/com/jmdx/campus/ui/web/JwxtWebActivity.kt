package com.jmdx.campus.ui.web

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.jmdx.campus.R
import com.jmdx.campus.data.course.JwxtSession

/**
 * 通用校内网页容器：成绩、考试、空教室、教务首页、校园网认证都用它打开。
 * 复用 WebView 里的登录 Cookie，所以教务页面不用重新登录。
 */
@SuppressLint("SetJavaScriptEnabled")
class JwxtWebActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var hintView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_jwxt_web)

        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "教务服务" }

        webView = findViewById(R.id.webView)
        hintView = findViewById(R.id.tvHint)
        findViewById<TextView>(R.id.tvTitle).text = title
        findViewById<TextView>(R.id.btnClose).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnRefresh).setOnClickListener { webView.reload() }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = userAgentString.replace("; wv", "")
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    showHint(
                        "页面加载失败（${error.description}）。教务服务请从「我的」走学校业务 VPN；" +
                            "校园网认证需要连接经贸无线校园 SSID，业务 VPN 不能代替。"
                    )
                }
            }

            override fun onPageFinished(view: WebView, pageUrl: String) {
                if (pageUrl.contains("/xtgl/login", ignoreCase = true) ||
                    pageUrl.contains("cas.hueb", ignoreCase = true)
                ) {
                    showHint("登录态已失效，先在「我的 → 登录教务系统」重新登录，再回来查看。")
                } else {
                    hintView.visibility = View.GONE
                }
            }
        }

        CookieManager.getInstance().setAcceptCookie(true)
        if (JwxtSession.cookie().isEmpty() && url.contains("jwxt")) {
            // 没登录也允许打开，学校页面会自己跳到登录页
            showHint("还没读到教务登录态，页面可能会跳到登录页。")
        }
        webView.loadUrl(url)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
    }

    private fun showHint(text: String) {
        hintView.text = text
        hintView.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"

        fun intent(context: android.content.Context, url: String, title: String): Intent =
            Intent(context, JwxtWebActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_TITLE, title)

        /** 需要的时候也可以把页面丢给系统浏览器。 */
        fun openExternally(context: android.content.Context, url: String) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }
}
