package com.jmdx.campus.ui.card

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

/**
 * 学校官方校园卡 H5。
 *
 * 官方 App 的「一卡通 / 虚拟卡 / 账单 / 充值」就是下面这些地址；页面自身通过
 * cas.hueb.edu.cn 统一身份认证登录，登录态保存在本机 WebView Cookie 里。
 */
class OneCardActivity : ComponentActivity() {

    private var webView: WebView? = null

    // 一卡通「扫一扫」原本调微信 JS-SDK 的 wp.scanQRCode，普通 WebView 里没有 wx，
    // 所以由 App 自己拉起 ZXing 扫码，再把结果回填给页面发起消费请求。
    private val scanLauncher = registerForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            webView?.evaluateJavascript(scanJs(contents), null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // 固定走 aTrust 网关：校内校外都能用，且 CAS 与个人门户同一个主机，
        // 不会因为直连 cas.hueb.edu.cn 产生第二套 TGT 把门户顶掉。
        useGateway = true

        val initialTab = intent?.getIntExtra(EXTRA_TAB, TAB_HOME) ?: TAB_HOME

        setContent {
            CampusTheme {
                OneCardScreen(
                    initialTab = initialTab,
                    onBack = { finish() },
                    onScanRequest = { launchScan() },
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

    private fun launchScan() {
        runCatching {
            val options = com.journeyapps.barcodescanner.ScanOptions()
            options.setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
            options.setPrompt("扫一扫")
            options.setBeepEnabled(false)
            options.setBarcodeImageEnabled(false)
            scanLauncher.launch(options)
        }.onFailure {
            Toast.makeText(this, "扫码启动失败：${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val EXTRA_TAB = "extra_tab"
        const val TAB_HOME = 0
        const val TAB_VIRTUAL = 1
        const val TAB_BILL = 2
        const val TAB_RECHARGE = 3

        /** 校内直连（CAS = cas.hueb.edu.cn，与教务同一套，登录态共享）。 */
        const val DIRECT_BASE = "https://card.hueb.edu.cn"

        /** 校外走 aTrust 网关（CAS 换成 cas-hueb-edu-cn-s.vpn.hueb.edu.cn:8118）。 */
        val GATEWAY_BASE = com.jmdx.campus.data.webvpn.CampusWebVpn.CARD_BASE

        /** 当前环境是否走网关，onCreate 时按能否直连 card.hueb.edu.cn 自动判定。 */
        @Volatile
        var useGateway: Boolean = false

        val BASE_URL: String
            get() = if (useGateway) "$GATEWAY_BASE/homeJrxyCas/openHomePage"
            else "$DIRECT_BASE/homeJrxyCas/openHomePage"

        fun intent(context: android.content.Context, tab: Int = TAB_HOME): Intent =
            Intent(context, OneCardActivity::class.java).putExtra(EXTRA_TAB, tab)

        fun urlFor(tab: Int): String = when (tab) {
            TAB_VIRTUAL -> "$BASE_URL?state=virtualcard"
            TAB_BILL -> "$BASE_URL?state=mybill"
            // 官方充值页实际使用 http，页面会跳转支付宝/微信/河北银行支付。
            TAB_RECHARGE -> "$BASE_URL?state=cardrecharge"
            else -> BASE_URL
        }
    }
}

private data class OneCardTab(val label: String, val tab: Int)

private val oneCardTabs = listOf(
    OneCardTab("一卡通", OneCardActivity.TAB_HOME),
    OneCardTab("虚拟卡", OneCardActivity.TAB_VIRTUAL),
    OneCardTab("账单", OneCardActivity.TAB_BILL),
    OneCardTab("充值", OneCardActivity.TAB_RECHARGE)
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OneCardScreen(
    initialTab: Int,
    onBack: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onScanRequest: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var pageUrl by remember { mutableStateOf("") }
    var loginHint by remember { mutableStateOf(false) }
    var pendingRecharge by remember { mutableStateOf(false) }
    val studentId = remember { CourseStore(context.applicationContext).studentId() }

    val webView = remember {
        WebView(context).apply {
            // 一卡通页面在硬件加速下偶发整页不绘制（DOM 有内容、截图全白），改软件层。
            setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadWithOverviewMode = false
                useWideViewPort = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                // 校园卡 H5 用 UA 识别微哨/今日校园容器；带上 wisedu 可避免被当成普通浏览器。
                userAgentString = userAgentString.orEmpty()
                    .replace("; wv", "")
                    .let { if (it.contains("wisedu", ignoreCase = true)) it else "$it wisedu" }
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
                    val host = uri.host.orEmpty().lowercase()
                    if (scheme == "campusscan") {
                        onScanRequest()
                        return true
                    }
                    if (OneCardActivity.useGateway && (scheme == "http" || scheme == "https") && host == "card.hueb.edu.cn") {
                        view.loadUrl(com.jmdx.campus.data.webvpn.CampusWebVpn.mapCard(uri.toString()))
                        return true
                    }
                    if ((scheme == "http" || scheme == "https") &&
                        (host == "hueb.edu.cn" || host.endsWith(".hueb.edu.cn"))
                    ) {
                        // 学校域名继续在容器内走，保留统一身份认证跳转。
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
                    loginHint = url.contains("cas.hueb.edu.cn", ignoreCase = true) ||
                        url.contains("cas-443.webvpn.hueb.edu.cn", ignoreCase = true)
                    CookieManager.getInstance().flush()

                    // 一卡通首页也是 Vue 壳，安卓 WebView 里 html/body 高度常是 0，表现为白屏。
                    // 强制撑满视口并把常见容器/iframe 高度拉到窗口高度。
                    if (com.jmdx.campus.data.webvpn.CampusWebVpn.isCard(url)) {
                        injectCardLayoutFix(view)
                        view.postDelayed({ injectCardLayoutFix(view) }, 700)
                        view.postDelayed({ injectCardLayoutFix(view) }, 1600)
                    }
                    if (loginHint && studentId.isNotBlank()) {
                        val safeId = studentId.replace("\\", "\\\\").replace("'", "\\'")
                        val fillUsername = "(function(){" +
                            "var u=document.querySelector('#pwdLoginDiv #username')||document.getElementById('username');" +
                            "if(u&&!u.value){u.value='$safeId';" +
                            "u.dispatchEvent(new Event('input',{bubbles:true}));" +
                            "u.dispatchEvent(new Event('change',{bubbles:true}));}})();"
                        view.evaluateJavascript(fillUsername, null)
                        view.postDelayed({ view.evaluateJavascript(fillUsername, null) }, 800)
                    }
                    if (loginHint) {
                        val fixLoginLayout = "(function(){" +
                            "if(document.getElementById('campus_login_fix'))return;" +
                            "var s=document.createElement('style');s.id='campus_login_fix';" +
                            "s.innerHTML='html,body{height:100%!important;min-height:100%!important;}" +
                            ".index_login2{height:auto!important;min-height:100vh!important;overflow:visible!important;}" +
                            ".index_login2{padding-bottom:28px;}" +
                            ".dz-swiper-container{filter:brightness(.82) saturate(.9);}';" +
                            "document.head.appendChild(s);window.scrollTo(0,0);})();"
                        view.evaluateJavascript(fixLoginLayout, null)
                        view.postDelayed({ view.evaluateJavascript(fixLoginLayout, null) }, 800)
                    } else if (pendingRecharge && com.jmdx.campus.data.webvpn.CampusWebVpn.isCard(url)) {
                        // 未登录时充值入口的 CAS 服务会返回 502，先走首页完成统一认证，再进充值。
                        pendingRecharge = false
                        view.postDelayed({
                            if (selectedTab == OneCardActivity.TAB_RECHARGE) {
                                view.loadUrl(OneCardActivity.urlFor(OneCardActivity.TAB_RECHARGE))
                            }
                        }, 350)
                    }
                    super.onPageFinished(view, url)
                }

                override fun onReceivedHttpError(
                    view: WebView,
                    request: WebResourceRequest,
                    errorResponse: WebResourceResponse
                ) {
                    if (request.isForMainFrame &&
                        errorResponse.statusCode == 502 &&
                        request.url.host.orEmpty().contains("cas.hueb.edu.cn", ignoreCase = true) &&
                        selectedTab == OneCardActivity.TAB_RECHARGE
                    ) {
                        pendingRecharge = true
                        view.postDelayed({
                            if (selectedTab == OneCardActivity.TAB_RECHARGE) {
                                view.loadUrl(OneCardActivity.BASE_URL)
                            }
                        }, 300)
                    }
                    super.onReceivedHttpError(view, request, errorResponse)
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
                            "校园卡页面加载失败：${error.description}。请先连接经贸无线校园或学校 WebVPN。",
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
                    android.util.Log.d("OneCardConsole", "${msg.message()} @${msg.lineNumber()}")
                    return true
                }

                // 「扫一扫」走 getUserMedia 调摄像头，WebView 默认拒绝，必须显式授权。
                override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                    request.grant(request.resources)
                }
            }
        }.also { onWebViewCreated(it) }
    }

    LaunchedEffect(selectedTab) {
        // 充值页的 CAS 服务在未登录时可能返回 502，先打开首页完成认证，再自动进入充值。
        pendingRecharge = selectedTab == OneCardActivity.TAB_RECHARGE
        webView.loadUrl(
            if (pendingRecharge) OneCardActivity.BASE_URL
            else OneCardActivity.urlFor(selectedTab)
        )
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
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = HuebBlue
                )
            }
            Text(
                text = "一卡通",
                modifier = Modifier.weight(1f),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            TextButton(onClick = { webView.reload() }) {
                Text("刷新", fontSize = 13.sp, color = HuebBlue)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            oneCardTabs.forEach { tab ->
                val selected = selectedTab == tab.tab
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selected) HuebBlue else Color.White,
                    contentColor = if (selected) Color.White else TextSecondary,
                    modifier = Modifier
                        .then(
                            if (selected) Modifier
                            else Modifier.border(1.dp, DividerColor, RoundedCornerShape(50))
                        )
                        .clickable {
                            if (selectedTab != tab.tab) {
                                selectedTab = tab.tab
                            } else {
                                webView.reload()
                            }
                        }
                ) {
                    Text(
                        text = tab.label,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                    )
                }
            }
        }

        if (loginHint) {
            Surface(
                color = HuebBlueLight,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "请使用学号和统一门户密码登录，登录成功后会自动回到一卡通。",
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
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )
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
                text = "页面由学校官方校园卡平台提供，本应用仅做安全容器",
                fontSize = 10.sp,
                color = TextSecondary
            )
            Spacer(Modifier.weight(1f))
            if (pageUrl.isNotBlank()) {
                Text(
                    text = if (pageUrl.contains("cas.hueb", ignoreCase = true)) "统一认证" else "官方页面",
                    fontSize = 10.sp,
                    color = HuebBlue
                )
            }
        }
    }
}

private fun scanJs(qrcode: String): String {
    val safe = qrcode.replace("\\", "\\\\").replace("'", "\\'")
    return "(function(){" +
        "var openid=document.getElementById('openid')?document.getElementById('openid').value:'';" +
        "var qrcode='$safe';var paytime=new Date().getTime();" +
        "if(typeof dkyw!=='undefined'&&dkyw.request){" +
        "dkyw.request.post('/scan/scanningConsume',{openid:openid,qrcode:qrcode,paytime:paytime},function(res){" +
        "if(res.success){var d=res.resultData;" +
        "if(d.type==='opendevice'){window.location.href='/waterpage/waterUsingPage?openid='+openid+'&poscode='+encodeURIComponent(qrcode);}" +
        "else{location.reload();}" +
        "}else{alert((res.resultData&&res.resultData.message)||'扫码失败');}" +
        "});}else{alert('页面未就绪，请刷新后重试');}" +
        "})();"
}

/** 一卡通首页 Vue 壳在安卓 WebView 里高度链为 0，强制撑满视口。 */
private fun injectCardLayoutFix(view: WebView) {
    val fix = "(function(){" +        "if(document.getElementById('campus_card_fix'))return;" +
        "var s=document.createElement('style');s.id='campus_card_fix';" +
        "s.innerHTML='html,body{height:100%!important;min-height:100vh!important;margin:0!important;padding:0!important;}'+" +
        "'#app,.app,.container,.content,.page,.main,.wrapper,.layout{height:auto!important;min-height:100vh!important;overflow:visible!important;}'+" +
        "'iframe{height:100vh!important;min-height:100vh!important;width:100%!important;border:0!important;}';" +
        "document.head.appendChild(s);" +
        "var h=window.innerHeight||document.documentElement.clientHeight||800;" +
        "document.querySelectorAll('iframe').forEach(function(f){f.style.setProperty('height',h+'px','important');f.style.setProperty('width','100%','important');});" +
        "var s3=document.createElement('style');s3.id='campus_card_color';" +
        "s3.innerHTML='html,body{display:block!important;visibility:visible!important;opacity:1!important;transform:none!important;height:auto!important;min-height:100vh!important;overflow:visible!important;background:#f0f2f5!important;color:#333!important;}'+'*{color:#333!important;}'+'.card,.cardbg,.top{background-color:#0365b2!important;}'+'.card *,.cardbg *,.top *{color:#fff!important;}';" +
        "if(!document.getElementById('campus_card_color'))document.head.appendChild(s3);" +
                "var scanA=document.querySelector('.code-w a[displayflag=\"1\"]');" +
        "if(scanA&&!scanA.getAttribute('data-campus-scan')){scanA.setAttribute('data-campus-scan','1');scanA.onclick=function(e){e.preventDefault();location.href='campusscan://request';};}" +
        "try{document.querySelectorAll('script[src]').forEach(function(sc){console.log('CARD_SCRIPT='+sc.src);});}catch(e){}" +
"try{var cw=document.querySelector('.code-w');if(cw)console.log('CODEW='+cw.innerHTML.replace(/\\s+/g,' ').slice(0,1200));}catch(e){}" +
        "try{var bs=getComputedStyle(document.body);console.log('BODY='+bs.display+','+bs.visibility+','+bs.opacity+','+bs.transform+','+bs.height+','+bs.overflow);}catch(e){}" +
        "window.dispatchEvent(new Event('resize'));" +
        "try{var hi=document.body.innerHTML.replace(/\\s+/g,' ');" +
        "console.log('CARD_LEN='+hi.length);" +
        "console.log('CARD_HTML1='+hi.slice(0,1200));" +
        "console.log('CARD_HTML2='+hi.slice(1200,2400));" +
        "var all=document.body.querySelectorAll('*');var lines=[];" +
        "for(var i=0;i<all.length&&i<30;i++){var e=all[i],r=e.getBoundingClientRect(),st=getComputedStyle(e);lines.push(e.tagName+'.'+((e.className||'')+'').slice(0,40)+':h'+Math.round(r.height)+',d'+st.display);}" +
        "console.log('CARD_ELS='+lines.join('|'));}catch(ce){console.log('CARD_ERR='+ce);}" +
        "})();"
    view.evaluateJavascript(fix, null)
}

/** 3 秒内能否直连校园卡域名；能就是校内，不能就走 aTrust。 */
private fun canReachDirect(): Boolean = runCatching {
    val conn = java.net.URL("https://card.hueb.edu.cn/homeJrxyCas/openHomePage")
        .openConnection() as java.net.HttpURLConnection
    conn.connectTimeout = 2500
    conn.readTimeout = 2500
    conn.instanceFollowRedirects = false
    val code = conn.responseCode
    conn.disconnect()
    code in 200..399
}.getOrDefault(false)
