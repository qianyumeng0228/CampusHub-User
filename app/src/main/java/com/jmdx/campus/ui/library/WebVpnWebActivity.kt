package com.jmdx.campus.ui.library

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.viewinterop.AndroidView
import com.jmdx.campus.data.course.CourseStore
import com.jmdx.campus.data.webvpn.CampusWebVpn
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

/**
 * 学校 WebVPN 页面容器。
 *
 * 图书馆的数据库都在 *.webvpn.hueb.edu.cn 后面，第一次打开会跳到
 * cas-443.webvpn.hueb.edu.cn，登录成功后 Cookie 留在本机 WebView 里。
 */
@SuppressLint("SetJavaScriptEnabled")
class WebVpnWebActivity : ComponentActivity() {

    private var webView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            android.webkit.WebView.setWebContentsDebuggingEnabled(true)
        }
        val url = intent?.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "图书资源" }

        setContent {
            CampusTheme {
                WebVpnScreen(
                    title = title,
                    initialUrl = url,
                    onBack = { finish() },
                    onWebViewCreated = { view ->
                        webView = view
                        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                            override fun handleOnBackPressed() {
                                val current = webView
                                if (current != null && current.canGoBack()) current.goBack() else finish()
                            }
                        })
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        webView?.apply {
            stopLoading()
            destroy()
        }
        webView = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"

        fun intent(context: android.content.Context, url: String, title: String): Intent =
            Intent(context, WebVpnWebActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_TITLE, title)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebVpnScreen(
    title: String,
    initialUrl: String,
    onBack: () -> Unit,
    onWebViewCreated: (WebView) -> Unit
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var loginHint by remember { mutableStateOf(false) }
    var pageUrl by remember { mutableStateOf("") }
    val studentId = remember { CourseStore(context.applicationContext).studentId() }

    val webView = remember {
        WebView(context).apply {
            // 学校页面在硬件加速下偶发整页不绘制（DOM 有内容、截图全白），统一走软件层。
            setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadWithOverviewMode = false
                useWideViewPort = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                userAgentString = userAgentString.orEmpty().replace("; wv", "")
            }

            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val uri = request.url
                    val scheme = uri.scheme.orEmpty().lowercase()
                    if (scheme == "http" || scheme == "https") {
                        val url = uri.toString()
                        // 门户里点「本科教务新系统」时 openUrl 是直连 jwxt.hueb.edu.cn，
                        // 校外会超时，这里改写到 aTrust 业务网关。
                        if (CampusWebVpn.isJwxt(url)) {
                            view.loadUrl(CampusWebVpn.mapJwxt(url))
                            return true
                        }
                        if (CampusWebVpn.isEhall(url) && !url.contains("ehall-hueb-edu-cn-s")) {
                            view.loadUrl(CampusWebVpn.mapEhall(url))
                            return true
                        }
                        return false
                    }
                    return runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        true
                    }.getOrElse {
                        Toast.makeText(context, "没有找到可以打开这个链接的应用", Toast.LENGTH_SHORT).show()
                        true
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: android.webkit.WebResourceRequest
                ): android.webkit.WebResourceResponse? {
                    val u = request.url
                    val host = u.host.orEmpty()
                    // 知网页面内部把子域写成 recsys-cnki-net.webvpn...（没带 -443），
                    // 这种 host 不被 WebVPN 代理，XHR 直接 ERR_FAILED。这里补成 -443 再取。
                    if (request.method == "GET" &&
                        host.endsWith(".webvpn.hueb.edu.cn") &&
                        !host.contains("-443.")
                    ) {
                        val fixedHost = host.replace(".webvpn.hueb.edu.cn", "-443.webvpn.hueb.edu.cn")
                        val fixed = u.buildUpon().authority(fixedHost).build().toString()
                        runCatching {
                            val c = java.net.URL(fixed).openConnection() as java.net.HttpURLConnection
                            c.connectTimeout = 15000
                            c.readTimeout = 20000
                            c.setRequestProperty("User-Agent", view.settings.userAgentString)
                            CookieManager.getInstance().getCookie(fixed)?.let {
                                c.setRequestProperty("Cookie", it)
                            }
                            request.requestHeaders.forEach { (k, v) ->
                                if (!k.equals("Cookie", true) && !k.equals("Host", true)) {
                                    c.setRequestProperty(k, v)
                                }
                            }
                            val code = c.responseCode
                            if (code in 200..299) {
                                val ct = c.contentType ?: "application/octet-stream"
                                val mime = ct.substringBefore(";").trim()
                                val enc = ct.substringAfter("charset=", "").ifBlank { null }
                                val headers = HashMap<String, String>()
                                headers["Access-Control-Allow-Origin"] = "*"
                                headers["Access-Control-Allow-Headers"] = "*"
                                headers["Access-Control-Allow-Methods"] = "GET,POST,OPTIONS"
                                headers["Content-Type"] = ct
                                return android.webkit.WebResourceResponse(
                                    mime, enc, code, "OK", headers, c.inputStream
                                )
                            }
                        }
                    }
                    return null
                }

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    loading = true
                    progress = 0
                    pageUrl = url
                    super.onPageStarted(view, url, favicon)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    loading = false
                    progress = 100
                    pageUrl = url
                    loginHint = isLoginPage(url)
                    CookieManager.getInstance().flush()

                    // 个人门户（一网通办）是 Vue 外壳 + iframe 模板页。
                    // 安卓 WebView 里 html/body 没有高度时，整条高度链都是 0，表现就是白屏。
                    // 这里强制撑满视口，并把 iframe 高度拉到 100vh。
                    val lower = url.lowercase()
                    if (lower.contains("ehall-hueb-edu-cn-s") || lower.contains("ehall.hueb.edu.cn")) {
                        injectPortalLayoutFix(view)
                        view.postDelayed({ injectPortalLayoutFix(view) }, 600)
                        view.postDelayed({ injectPortalLayoutFix(view) }, 1500)
                    }
                    if (lower.contains("jwxt-hueb-edu-cn-s") || lower.contains("jwxt.hueb.edu.cn")) {
                        injectJwxtLayoutFix(view)
                        view.postDelayed({ injectJwxtLayoutFix(view) }, 700)
                        view.postDelayed({ injectJwxtLayoutFix(view) }, 1600)
                    }

                    if (loginHint) {
                        if (studentId.isNotBlank()) {
                            val safeId = studentId.replace("\\", "\\\\").replace("'", "\\'")
                            val fillUsername = "(function(){" +
                                "var u=document.querySelector('#pwdLoginDiv #username')||document.getElementById('username');" +
                                "if(u&&!u.value){u.value='$safeId';" +
                                "u.dispatchEvent(new Event('input',{bubbles:true}));" +
                                "u.dispatchEvent(new Event('change',{bubbles:true}));}})();"
                            view.evaluateJavascript(fillUsername, null)
                            view.postDelayed({ view.evaluateJavascript(fillUsername, null) }, 800)
                        }
                        injectLoginLayoutFix(view)
                        view.postDelayed({ injectLoginLayoutFix(view) }, 800)
                    }
                    super.onPageFinished(view, url)
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        loading = false
                        Toast.makeText(
                            context,
                            "WebVPN 页面加载失败：${error.description}。请检查网络后重试。",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    super.onReceivedError(view, request, error)
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    progress = newProgress
                    if (newProgress >= 100) loading = false
                }

                override fun onConsoleMessage(msg: android.webkit.ConsoleMessage): Boolean {
                    android.util.Log.d("WebVpnConsole", "${msg.message()} @${msg.lineNumber()}")
                    return true
                }
            }

            setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                if (url.isBlank()) return@setDownloadListener
                runCatching {
                    val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                    val request = DownloadManager.Request(Uri.parse(url)).apply {
                        setTitle(fileName)
                        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                        addRequestHeader("User-Agent", userAgent)
                        CookieManager.getInstance().getCookie(url)?.let {
                            addRequestHeader("Cookie", it)
                        }
                        setMimeType(mimetype)
                    }
                    (context.getSystemService(DownloadManager::class.java)).enqueue(request)
                    Toast.makeText(context, "已交给系统下载", Toast.LENGTH_SHORT).show()
                }.getOrElse {
                    Toast.makeText(context, "下载失败：${it.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.also { onWebViewCreated(it) }
    }

    androidx.compose.runtime.LaunchedEffect(initialUrl) {
        if (initialUrl.isNotBlank()) webView.loadUrl(initialUrl)
    }

    Column(Modifier.fillMaxSize().background(PageBackground)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .background(Color.White)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = HuebBlue)
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1
            )
            TextButton(onClick = { webView.reload() }) {
                Text("刷新", fontSize = 13.sp, color = HuebBlue)
            }
        }

        if (loginHint) {
            Surface(color = HuebBlueLight, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "请使用学号和统一门户密码登录学校校外访问通道，登录成功后会自动回到目标页。",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    fontSize = 11.sp,
                    color = HuebBlue
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.White)
        ) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            if (loading && progress < 100) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(HuebBlueLight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0, 100) / 100f)
                            .height(2.dp)
                            .background(HuebBlue)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "学校校外访问通道 · 页面由学校提供",
                fontSize = 10.sp,
                color = TextSecondary
            )
            Spacer(Modifier.weight(1f))
            if (pageUrl.isNotBlank()) {
                Text(
                    text = if (loginHint) "统一认证" else "已连接",
                    fontSize = 10.sp,
                    color = HuebBlue
                )
            }
        }
    }
}

private fun isLoginPage(url: String): Boolean {
    val lower = url.lowercase()
    return lower.contains("cas-443.webvpn") ||
        lower.contains("cas.hueb") ||
        lower.contains("authserver") ||
        lower.contains("/users/sign_in")
}

/**
 * 正方手机版页面（成绩/考试/空教室）用 jQuery UI tabs + 折叠面板，
 * 安卓 WebView 里默认只露一条很窄的白条，要点一下才展开；学年/学期下拉框
 * 也常被折叠层压住点不到。这里把所有 tab 面板强制展开、下拉框提到最上层。
 */
private fun injectJwxtLayoutFix(view: WebView) {
    val fix = "(function(){" +
        "var s=document.getElementById('campus_jwxt_fix');" +
        "if(!s){s=document.createElement('style');s.id='campus_jwxt_fix';" +
        "s.innerHTML='.ui-tabs-panel{display:block!important;height:auto!important;max-height:none!important;overflow:visible!important;}'+" +
        "'.ui-tabs-nav{display:flex!important;flex-wrap:wrap!important;height:auto!important;}'+" +
        "'.ui-tabs-nav li{float:none!important;}'+" +
        "'.tab-pane,.tab-content,.panel-body{display:block!important;height:auto!important;max-height:none!important;overflow:visible!important;}'+" +
        "'select{pointer-events:auto!important;opacity:1!important;position:relative!important;z-index:99999!important;}'+" +
        "'div[style*=\"height: 0\"],div[style*=\"height:0\"]{height:auto!important;min-height:36px!important;}'+" +
        "'ul[style*=\"height: 0\"],ul[style*=\"height:0\"]{height:auto!important;}';" +
        "document.head.appendChild(s);}" +
        "document.querySelectorAll('.ui-tabs-panel').forEach(function(p){p.style.setProperty('display','block','important');p.style.setProperty('height','auto','important');});" +
        // 正方 Vue/Vant 成绩页：.list-box 只有 10px 高，成绩列表(214px)溢出被裁成一条白条。
        // 撑开 .list-box / .mui-content / .side-box，让成绩直接显示。
        "document.querySelectorAll('.list-box').forEach(function(e){e.style.setProperty('height','auto','important');e.style.setProperty('max-height','none','important');e.style.setProperty('overflow','visible','important');});" +
        "document.querySelectorAll('.mui-content,.side-box,#app').forEach(function(e){e.style.setProperty('height','auto','important');e.style.setProperty('min-height','auto','important');e.style.setProperty('overflow','visible','important');});" +
        // 学年/学期是 div 模拟的，点击展开 .sx-box 弹层；这里强制绑上。
        "var sxs=document.querySelectorAll('.sx-box');" +
        "var xnb=document.querySelector('.xn-box'),xqb=document.querySelector('.xq-box');" +
        "if(xnb&&sxs[0]&&!xnb.getAttribute('data-campus-bound')){xnb.setAttribute('data-campus-bound','1');xnb.onclick=function(){sxs[0].style.display='block';};}" +
        "if(xqb&&sxs[1]&&!xqb.getAttribute('data-campus-bound')){xqb.setAttribute('data-campus-bound','1');xqb.onclick=function(){sxs[1].style.display='block';};}" +
        "document.querySelectorAll('.ui-tabs-nav li a').forEach(function(a){if(a.getAttribute('data-campus-clicked'))return;a.setAttribute('data-campus-clicked','1');try{a.click();}catch(e){}});" +
        // 正方手机版成绩/考试页把列表折叠成一条很窄的空白条，点击它才加载。
        // 这里盲点所有「宽>500、高<70、无文字」的可点区域，把折叠条全部展开。
        "document.querySelectorAll('div,ul,li,a,button,span,section').forEach(function(e){" +
        "if(e.getAttribute('data-campus-clicked'))return;" +
        "var r=e.getBoundingClientRect();var t=(e.innerText||'').trim();" +
        "if(r.width>500&&r.height>0&&r.height<70&&t.length<3){" +
        "e.setAttribute('data-campus-clicked','1');try{e.click();}catch(x){}" +
        "}});" +
        "window.dispatchEvent(new Event('resize'));" +
        "try{" +
        "var hi=document.body.innerHTML.replace(/\\s+/g,' ');" +
        "console.log('CAMPUS_HTML_LEN='+hi.length);" +
        "console.log('CAMPUS_HTML1='+hi.slice(0,1400));" +
        "console.log('CAMPUS_HTML2='+hi.slice(1400,2800));" +
        "console.log('CAMPUS_HTML3='+hi.slice(2800,4200));" +
        "var all=document.body.querySelectorAll('*');var lines=[];" +
        "for(var i=0;i<all.length&&i<40;i++){var e=all[i],r=e.getBoundingClientRect(),st=getComputedStyle(e);lines.push(e.tagName+'.'+((e.className||'')+'').slice(0,40)+':h'+Math.round(r.height)+',d'+st.display);}" +
        "console.log('CAMPUS_ELS='+lines.join('|'));" +
        "}catch(ce){console.log('CAMPUS_ERR='+ce);}" +
        "})();"
    view.evaluateJavascript(fix, null)
}

private fun injectLoginLayoutFix(view: WebView) {    val fix = "(function(){" +
        "if(document.getElementById('campus_library_login_fix'))return;" +
        "var s=document.createElement('style');s.id='campus_library_login_fix';" +
        "s.innerHTML='html,body{height:100%!important;min-height:100%!important;}" +
        ".index_login2{height:auto!important;min-height:100vh!important;overflow:visible!important;padding-bottom:28px;}" +
        ".dz-swiper-container{filter:brightness(.82) saturate(.9);}';" +
        "document.head.appendChild(s);window.scrollTo(0,0);})();"
    view.evaluateJavascript(fix, null)
}

/**
 * 个人门户（一网通办）在安卓 WebView 里高度链为 0，表现为白屏。
 * 坑：这个页面里 CSS 的 100vh 会被算成 0px，必须用 window.innerHeight 的像素值。
 * 直接把模板 iframe 固定铺满视口，绕开整条塌陷的高度链。
 */
private fun injectPortalLayoutFix(view: WebView) {
    val fix = "(function(){" +
        "var f=document.getElementById('template-container');" +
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
