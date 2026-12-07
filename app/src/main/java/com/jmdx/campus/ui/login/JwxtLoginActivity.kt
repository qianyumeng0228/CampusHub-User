package com.jmdx.campus.ui.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.jmdx.campus.R
import com.jmdx.campus.data.course.CourseStore
import com.jmdx.campus.data.course.JwxtClient
import com.jmdx.campus.data.course.JwxtSemester
import com.jmdx.campus.data.course.JwxtSession
import com.jmdx.campus.data.course.JwxtSyncResult
import com.jmdx.campus.data.profile.HuebProfile
import com.jmdx.campus.data.webvpn.CampusWebVpn
import com.jmdx.campus.data.webvpn.HuebCookieStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 校外教务登录：先走个人门户（一网通办），再从门户进入本科教务新系统。
 *
 * 为什么不直接打开 jwxt-hueb-edu-cn-s...:8118/sso/jziotlogin：
 * 那是 aTrust 的业务子站，没有门户会话时会被 302 到
 * vpn.hueb.edu.cn/portal/shortcut.html?dest=#!/login，登录框根本不出现。
 * 先开 ehall-hueb-edu-cn-s...:8118 的个人门户，aTrust 会话建立后，
 * 门户里点「本科教务新系统」才会带上应用票据进教务。
 */
@SuppressLint("SetJavaScriptEnabled")
class JwxtLoginActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var webView: WebView
    private lateinit var statusView: TextView
    private lateinit var finishButton: TextView
    private lateinit var routeButton: TextView
    private var syncing = false
    private var pendingSync = false
    private var useVpn = true
    private var routeTried = false
    private var pageError = false
    private var pageLoaded = false
    private var routeToken = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_jwxt_login)

        webView = findViewById(R.id.webView)
        statusView = findViewById(R.id.tvStatus)
        finishButton = findViewById(R.id.btnFinish)
        routeButton = findViewById(R.id.btnRoute)

        // 学校页面在硬件加速下偶发整页不绘制（DOM 有内容、截图全白），统一走软件层。
        webView.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)

        findViewById<TextView>(R.id.btnClose).setOnClickListener { finish() }
        finishButton.setOnClickListener { syncFromCookie() }
        routeButton.setOnClickListener {
            useVpn = !useVpn
            routeTried = false
            routeButton.text = if (useVpn) "VPN" else "直连"
            showStatus(if (useVpn) "已切换：校外 VPN 线路" else "已切换：校园网直连线路")
            loadPortal()
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = userAgentString.orEmpty().replace("; wv", "")
            setSupportMultipleWindows(false)
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                // 门户里点「本科教务新系统」时 openUrl 是直连 jwxt.hueb.edu.cn，
                // 校外会超时。这里拦下来改写到 aTrust 网关。
                if (CampusWebVpn.isJwxt(url) && useVpn) {
                    view.loadUrl(CampusWebVpn.mapJwxt(url))
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                CookieManager.getInstance().flush()
                // 某些机型对 302 跳转不回调 shouldOverrideUrlLoading，这里再兜一次：
                // 主框架一旦落到直连 jwxt.hueb.edu.cn，立刻改写到 aTrust 网关。
                if (useVpn && CampusWebVpn.isJwxt(url) && !url.contains(".vpn.hueb.edu.cn")) {
                    view.post { view.loadUrl(CampusWebVpn.mapJwxt(url)) }
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (!request.isForMainFrame) return
                pageError = true
                switchRoute("页面加载失败（${error.description}）")
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: android.webkit.WebResourceResponse
            ) {
                if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                    pageError = true
                    switchRoute("教务页面返回 HTTP ${errorResponse.statusCode}")
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                CookieManager.getInstance().flush()
                if (pageError) return
                pageLoaded = true
                fillStudentId(view)
                val lower = url.lowercase()
                if (lower.contains("ehall-hueb-edu-cn-s") || lower.contains("ehall.hueb.edu.cn")) {
                    injectPortalLayout(view)
                    view.postDelayed({ injectPortalLayout(view) }, 600)
                    view.postDelayed({ injectPortalLayout(view) }, 1500)
                    view.postDelayed({ injectPortalLayout(view) }, 3000)
                }
                if (pendingSync && lower.contains("jwxt") && !lower.contains("login")) {
                    pendingSync = false
                    showStatus("已进入教务系统，正在同步课表…")
                    view.postDelayed({ syncViaWebView() }, 800)
                }
                when {
                    lower.contains("jwxt") && lower.contains("index_initmenu") ->
                        showStatus("已进入教务系统。点右上角「完成」同步课表。")
                    lower.contains("jwxt") ->
                        showStatus("已进入教务。完成登录后点右上角「完成」。")
                    lower.contains("cas.hueb") || lower.contains("authserver") ->
                        showStatus("统一身份认证：用学号和统一门户密码登录（不是教务旧密码），登录后回到门户点「本科教务新系统」。")
                    lower.contains("ehall-hueb-edu-cn-s") || lower.contains("ehall.hueb.edu.cn") ->
                        showStatus("个人门户已打开。登录后点「本科教务新系统」，再点右上角「完成」。")
                    else -> hideStatus()
                }
            }
        }

        showStatus("正在检测校园网 / 校外 VPN 线路…")
        detectRouteAndLoad()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
    }

    private fun detectRouteAndLoad() {
        useVpn = true
        showStatus("正在打开校外 VPN 个人门户…（校园网可点右上角切「直连」）")
        loadPortal()
    }

    private fun switchRoute(reason: String) {
        if (routeTried) {
            showStatus("$reason\n校园网请点右上角「直连」，校外请点「VPN」后重试。")
            return
        }
        routeTried = true
        useVpn = !useVpn
        showStatus(if (useVpn) "$reason\n正在切换校外 VPN…" else "$reason\n正在切换校园网直连…")
        loadPortal()
    }

    private fun loadPortal() {
        pageError = false
        pageLoaded = false
        routeButton.text = if (useVpn) "VPN" else "直连"
        val url = if (useVpn) {
            CampusWebVpn.EAHALL_HOME
        } else {
            CampusWebVpn.JWXT_DIRECT_BASE + HuebProfile.profile.jwxtLoginPath
        }
        val token = ++routeToken
        webView.loadUrl(url)
        webView.postDelayed({
            if (token == routeToken && !pageLoaded && !pageError) {
                switchRoute("页面加载超时")
            }
        }, 12000)
    }

    private fun fillStudentId(view: WebView) {
        val studentId = CourseStore(this).studentId()
        if (studentId.isBlank()) return
        val safeId = studentId.replace("\\", "\\\\").replace("'", "\\'")
        val js = "(function(){" +
            "var u=document.querySelector('#pwdLoginDiv #username')" +
            "||document.querySelector('input[name=\"username\"]')" +
            "||document.getElementById('username')" +
            "||document.querySelector('input[placeholder*=\"学号\"]');" +
            "if(u&&!u.value){u.value='$safeId';" +
            "u.dispatchEvent(new Event('input',{bubbles:true}));" +
            "u.dispatchEvent(new Event('change',{bubbles:true}));}})();"
        view.evaluateJavascript(js, null)
    }

    private fun syncFromCookie() {
        if (syncing) return
        val currentUrl = webView.url.orEmpty()
        if (currentUrl.contains("jwxt-hueb-edu-cn-s.vpn.hueb.edu.cn") ||
            currentUrl.contains("jwxt.hueb.edu.cn")
        ) {
            syncViaWebView()
            return
        }
        if (currentUrl.contains("ehall-hueb-edu-cn-s") ||
            currentUrl.contains("ehall.hueb.edu.cn") ||
            currentUrl.contains("vpn.hueb.edu.cn")
        ) {
            pendingSync = true
            showStatus("正在从个人门户进入教务系统，请稍候…")
            val jwxtBase = if (useVpn) CampusWebVpn.JWXT_BASE else CampusWebVpn.JWXT_DIRECT_BASE
            webView.loadUrl(jwxtBase + HuebProfile.profile.jwxtHomePath + "?gnmkdm=index")
            return
        }

        val sessions = JwxtSession.sessions()
        if (sessions.isEmpty()) {
            showStatus("还没读到教务登录态。请先在门户里进入「本科教务新系统」，再点完成。")
            return
        }

        syncing = true
        finishButton.text = "同步中…"
        statusView.visibility = View.GONE

        scope.launch {
            var data: JwxtSyncResult? = null
            var lastError = "没有可用的教务会话"

            for (session in sessions) {
                val result = withContext(Dispatchers.IO) {
                    JwxtClient(session.cookie, session.baseUrl).fetch(
                        xnm = JwxtSemester.academicYear(),
                        xqm = JwxtSemester.termCode()
                    )
                }
                result.onSuccess { data = it }
                result.onFailure { lastError = it.message ?: "未知错误" }
                if (data != null) break
            }

            syncing = false
            finishButton.text = "完成"

            val synced = data
            if (synced != null) {
                saveAndFinish(synced)
            } else {
                showStatus("同步失败：$lastError")
            }
        }
    }

    /**
     * 网关域里 HttpURLConnection 拿不到 aTrust 的会话头，必须在已登录的 WebView 里发 fetch，
     * 让 WebView 自动带整套 Cookie（含 sdp_user_token/_webvpn_key）和网关上下文。
     */
    private fun syncViaWebView() {
        syncing = true
        finishButton.text = "同步中…"
        statusView.visibility = View.GONE

        val xnm = JwxtSemester.academicYear()
        val xqm = JwxtSemester.termCode()
        val js = "(function(){" +
            "window.__campusSyncResult='';" +
            "fetch('/jwglxt/kbcx/xskbcx_cxXsgrkb.html?gnmkdm=N2151',{" +
            "method:'POST',credentials:'include'," +
            "headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8','X-Requested-With':'XMLHttpRequest'}," +
            "body:'xnm=$xnm&xqm=$xqm&kzlx=ck&xsdm='" +
            "}).then(function(r){return r.text();})" +
            ".then(function(t){window.__campusSyncResult=t;})" +
            ".catch(function(e){window.__campusSyncResult='ERR:'+e;});" +
            "})();"
        webView.evaluateJavascript(js, null)
        webView.postDelayed({
            webView.evaluateJavascript("window.__campusSyncResult||''") { encoded ->
                val raw = runCatching { org.json.JSONTokener(encoded).nextValue() as String }
                    .getOrElse { "" }
                syncing = false
                finishButton.text = "完成"
                when {
                    raw.isBlank() -> showStatus("没拿到课表数据，请确认已进入教务首页后再点完成。")
                    raw.startsWith("ERR:") -> showStatus("同步失败：$raw")
                    JwxtClient.looksLikeHtml(raw) -> showStatus("教务返回登录网页，请从门户点「本科教务新系统」进入后再同步。")
                    else -> runCatching { JwxtClient.parse(raw) }
                        .onSuccess { saveAndFinish(it) }
                        .onFailure { showStatus("同步失败：${it.message}") }
                }
            }
        }, 4000)
    }

    private fun saveAndFinish(synced: JwxtSyncResult) {
        runCatching { HuebCookieStore.snapshot(this) }
        CourseStore(this).save(
            courses = synced.courses,
            semesterLabel = JwxtSemester.label(),
            studentName = synced.studentName,
            studentId = synced.studentId,
            className = synced.className
        )
        Toast.makeText(this, "已同步 ${synced.courses.size} 门课程", Toast.LENGTH_SHORT).show()
        setResult(RESULT_OK)
        finish()
    }

    private fun showStatus(text: String) {
        statusView.text = text
        statusView.visibility = View.VISIBLE
    }

    private fun hideStatus() {
        statusView.visibility = View.GONE
    }

    override fun onDestroy() {
        scope.cancel()
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }
}

/** 门户 Vue 壳的 100vh 在安卓 WebView 里算成 0，整页空白；按窗口高度强制撑开。 */
private fun injectPortalLayout(view: android.webkit.WebView) {
    val fix = "(function(){" +
        "var f=document.getElementById('template-container')||document.getElementById('app')||document.querySelector('.app-wrapper');" +
        "if(!f) return;" +
        "var h=window.innerHeight||document.documentElement.clientHeight||800;" +
        "f.style.setProperty('position','fixed','important');" +
        "f.style.setProperty('top','0','important');" +
        "f.style.setProperty('left','0','important');" +
        "f.style.setProperty('width','100%','important');" +
        "f.style.setProperty('height',h+'px','important');" +
        "f.style.setProperty('min-height',h+'px','important');" +
        "f.style.setProperty('z-index','2147483647','important');" +
        "f.style.setProperty('border','0','important');" +
        "f.style.setProperty('display','block','important');" +
        "document.documentElement.style.setProperty('height',h+'px','important');" +
        "if(document.body){document.body.style.setProperty('height',h+'px','important');}" +
        "})();"
    view.evaluateJavascript(fix, null)
}
