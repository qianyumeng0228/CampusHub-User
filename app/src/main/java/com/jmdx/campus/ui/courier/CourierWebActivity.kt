package com.jmdx.campus.ui.courier

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.jmdx.campus.data.courier.CourierIdentity
import com.jmdx.campus.data.courier.CourierParser
import com.jmdx.campus.data.courier.CourierPlatform
import com.jmdx.campus.data.courier.CourierParcel
import com.jmdx.campus.data.courier.CourierStore
import com.jmdx.campus.data.courier.ParcelStatus
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

/**
 * 官方页面容器：
 * - login：在 WebView 里登录淘宝/京东/拼多多，完成后读取 Cookie，交给主页面保存
 * - harvest：带着 Cookie 打开官方订单页，执行官方页面上的 DOM 解析，导入取件码
 *
 * 不伪造接口。页面改版时只会提示“没解析到”，不会生成假取件码。
 */
@SuppressLint("SetJavaScriptEnabled")
class CourierWebActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var statusView: TextView
    private lateinit var doneButton: Button
    private lateinit var reparseButton: Button
    private var mode: String = MODE_LOGIN
    private var platformKey: String = ""
    private var targetUrl: String = ""
    private var harvestDone = false
    private var identityAttempts = 0
    private var pddH5Attempts = 0
    private var pddParcelsAsked = false
    private var jdIdentityAttempts = 0
    private var jdRefreshAsked = false
    private var pddBridgeScript = ""
    private var jdBridgeScript = ""
    @Volatile
    private var pddProxyInjected = false
    private val pddBundleCache = ConcurrentHashMap<String, ByteArray>()
    private val mobileUserAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(EXTRA_MODE).orEmpty().ifBlank { MODE_LOGIN }
        platformKey = intent.getStringExtra(EXTRA_PLATFORM).orEmpty()
        targetUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "官方页面" }
        pddBridgeScript = runCatching {
            assets.open("courier_pdd_bridge.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
        jdBridgeScript = runCatching {
            assets.open("courier_jd_identity.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
        Log.d("CourierPdd", "bridge pdd=${pddBridgeScript.length} jd=${jdBridgeScript.length}")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(248, 249, 251))
            val statusBarId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (statusBarId > 0) setPadding(0, resources.getDimensionPixelSize(statusBarId), 0, 0)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setBackgroundColor(Color.WHITE)
        }
        val titleView = TextView(this).apply {
            text = title
            textSize = 17f
            setTextColor(Color.rgb(26, 29, 34))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        bar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val refresh = Button(this).apply {
            text = "刷新"
            textSize = 12f
            setTextColor(Color.rgb(27, 79, 156))
            setBackgroundColor(Color.TRANSPARENT)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { webView.reload() }
        }
        bar.addView(refresh)

        doneButton = Button(this).apply {
            text = when (mode) {
                MODE_LOGIN -> "完成"
                MODE_PDD_IDENTITY -> "获取身份码"
                MODE_PDD_H5 -> "保存并返回"
                MODE_JD_IDENTITY -> "保存并返回"
                else -> "完成"
            }
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(27, 79, 156))
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(14), dp(4), dp(14), dp(4))
            setOnClickListener {
                when (mode) {
                    MODE_LOGIN -> finishLogin()
                    MODE_PDD_IDENTITY -> {
                        saveCurrentCookies()
                        scrapePddIdentity(manual = true)
                    }
                    MODE_PDD_H5 -> {
                        saveCurrentCookies()
                        scrapePddH5(manual = true)
                    }
                    MODE_JD_IDENTITY -> {
                        saveCurrentCookies()
                        scrapeJdIdentity(manual = true)
                    }
                    else -> {
                        saveCurrentCookies()
                        finish()
                    }
                }
            }
        }
        bar.addView(doneButton)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        statusView = TextView(this).apply {
            text = when (mode) {
                MODE_LOGIN -> "登录后点右上角「完成」，只保存本机登录态"
                MODE_PDD_IDENTITY -> "正在打开拼多多身份码页面；登录后会自动读取"
                MODE_PDD_H5 -> "正在打开拼多多官方取快递页；登录后自动读取身份码和待取包裹"
                MODE_JD_IDENTITY -> "正在打开京东官方身份码页；登录后会自动读取"
                else -> "正在打开官方订单页…"
            }
            textSize = 12f
            setTextColor(Color.rgb(107, 114, 128))
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        root.addView(statusView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (mode != MODE_LOGIN) {
            reparseButton = Button(this).apply {
                text = when (mode) {
                    MODE_PDD_IDENTITY, MODE_PDD_H5 -> "重新获取"
                    MODE_JD_IDENTITY -> "重新读取"
                    else -> "重新解析"
                }
                textSize = 12f
                setTextColor(Color.rgb(27, 79, 156))
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener {
                    when (mode) {
                        MODE_PDD_IDENTITY -> scrapePddIdentity(manual = true)
                        MODE_PDD_H5 -> scrapePddH5(manual = true)
                        MODE_JD_IDENTITY -> scrapeJdIdentity(manual = true)
                        else -> harvest(force = true)
                    }
                }
                visibility = View.GONE
            }
            root.addView(reparseButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        webView = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = when {
                    platformKey == CourierPlatform.PDD.key && mode == MODE_HARVEST ->
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                    mode == MODE_HARVEST ->
                        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 " +
                            "(KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"
                    else ->
                        mobileUserAgent
                }.replace("; wv", "")
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        if (mode != MODE_LOGIN) {
            injectCookies(intent.getStringExtra(EXTRA_COOKIE).orEmpty())
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (platformKey == CourierPlatform.PDD.key && url.startsWith("pinduoduo://")) {
                    statusView.text = if (mode == MODE_LOGIN) {
                        "拼多多网页要求跳转 App，已拦截；请改用账号/扫码网页登录"
                    } else if (mode == MODE_PDD_H5) {
                        "请留在拼多多网页内登录；已拦截跳转 App，登录完成后会自动读取"
                    } else {
                        "拼多多网页强制跳转 App，已拦截；请用「粘贴通知」或短信导入取件码"
                    }
                    return true
                }
                if (platformKey == CourierPlatform.JD.key && url.startsWith("openapp.jdmobile://")) {
                    statusView.text = "请留在京东网页内完成登录；已拦截跳转 App"
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                if (mode != MODE_PDD_H5 || pddBridgeScript.isBlank() || request.method != "GET") return null
                val url = request.url.toString()
                if (url.endsWith(".js")) {
                    Log.d("CourierPdd", "js request host=${request.url.host} path=${request.url.path}")
                }
                if (!isPddBundle(url)) return null
                val bytes = loadPddBundle(url) ?: run {
                    Log.w("CourierPdd", "load bundle failed: $url")
                    return null
                }
                pddProxyInjected = true
                Log.d("CourierPdd", "injected bundle: ${request.url.path}")
                val headers = HashMap<String, String>()
                headers["Cache-Control"] = "no-store"
                headers["Access-Control-Allow-Origin"] = "https://m.pinduoduo.net"
                return WebResourceResponse(
                    "application/javascript",
                    "UTF-8",
                    200,
                    "OK",
                    headers,
                    ByteArrayInputStream(bytes)
                )
            }

            override fun onPageFinished(view: WebView, url: String) {
                statusView.text = url
                when (mode) {
                    MODE_PDD_IDENTITY -> {
                        reparseButton.visibility = View.VISIBLE
                        webView.postDelayed({ scrapePddIdentity(manual = false) }, 1800)
                    }
                    MODE_PDD_H5 -> {
                        reparseButton.visibility = View.VISIBLE
                        pddH5Attempts = 0
                        pddParcelsAsked = false
                        if (!pddProxyInjected) {
                            statusView.text = "网页代理未注入；请点「刷新」，或用无障碍读取身份码"
                        }
                        webView.postDelayed({ scrapePddH5(manual = false) }, 1600)
                    }
                    MODE_JD_IDENTITY -> {
                        reparseButton.visibility = View.VISIBLE
                        jdIdentityAttempts = 0
                        jdRefreshAsked = false
                        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
                        if (host.contains("plogin") || host.contains("passport") || url.contains("login")) {
                            statusView.text = "请先在京东网页完成登录；登录后会自动读取身份码"
                        } else {
                            if (jdBridgeScript.isNotBlank()) {
                                webView.evaluateJavascript(jdBridgeScript, null)
                            }
                            webView.postDelayed({ scrapeJdIdentity(manual = false) }, 1500)
                        }
                    }
                    MODE_LOGIN -> Unit
                    else -> {
                        reparseButton.visibility = View.VISIBLE
                        webView.postDelayed({ harvest(force = false) }, 900)
                    }
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                val text = message.message().orEmpty()
                if (text.contains("__JMDX_PDD_BRIDGE__:ready")) {
                    pddProxyInjected = true
                    if (mode == MODE_PDD_H5) {
                        statusView.text = "拼多多同源代理已就绪，等待登录或页面数据…"
                    }
                    return true
                }
                if (text.contains("__JMDX_JD_IDENTITY__:ready")) {
                    if (mode == MODE_JD_IDENTITY) {
                        statusView.text = "京东身份码拦截器已就绪"
                    }
                    return true
                }
                return false
            }
        }
        root.addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        if (targetUrl.isNotBlank()) webView.loadUrl(targetUrl)
    }

    private fun harvest(force: Boolean) {
        if (mode == MODE_LOGIN || mode == MODE_PDD_IDENTITY || mode == MODE_PDD_H5 || mode == MODE_JD_IDENTITY) return
        if (harvestDone && !force) return
        harvestDone = true
        statusView.text = "正在滚动官方订单页，查找取件码…"
        val jd = platformKey == CourierPlatform.JD.key
        if (jd) {
            webView.evaluateJavascript(JD_CLICK_ALL, null)
            Handler(Looper.getMainLooper()).postDelayed({
                webView.evaluateJavascript(SCROLL, null)
                Handler(Looper.getMainLooper()).postDelayed({
                    webView.evaluateJavascript(SCROLL, null)
                    Handler(Looper.getMainLooper()).postDelayed({
                        webView.evaluateJavascript(JD_DISCOVER) { value -> parseResult(value, true) }
                    }, 900)
                }, 900)
            }, 2200)
        } else {
            webView.evaluateJavascript(SCROLL, null)
            Handler(Looper.getMainLooper()).postDelayed({
                webView.evaluateJavascript(SCROLL, null)
                Handler(Looper.getMainLooper()).postDelayed({
                    webView.evaluateJavascript(PDD_DISCOVER) { value -> parseResult(value, false) }
                }, 900)
            }, 1200)
        }
    }

    private fun scrapePddH5(manual: Boolean) {
        if (mode != MODE_PDD_H5) return
        if (manual) {
            pddH5Attempts = 0
            pddParcelsAsked = false
        }
        if (!manual && pddH5Attempts >= 24) return
        pddH5Attempts++
        statusView.text = "正在读取拼多多官方页面…"
        webView.evaluateJavascript(
            "(function(){return window.__jmdxCampusPdd?window.__jmdxCampusPdd.snapshot():'';})()"
        ) { raw ->
            val text = unquote(raw)
            if (text.isBlank() || text == "null") {
                statusView.text = if (pddProxyInjected) {
                    "页面还没加载完，登录后会自动读取"
                } else {
                    "网页代理未生效；请点刷新，或用无障碍读取"
                }
                retryPddH5(manual)
                return@evaluateJavascript
            }
            val env = runCatching { JSONObject(text) }.getOrNull()
            if (env == null) {
                statusView.text = "拼多多页面返回结构异常，请刷新重试"
                retryPddH5(manual)
                return@evaluateJavascript
            }

            val now = System.currentTimeMillis()
            val store = CourierStore(applicationContext)
            val code = env.optString("code").trim()
            val expireAt = env.optLong("expireAt", 0L)
            if (code.isNotBlank()) {
                store.saveIdentity(
                    CourierIdentity(
                        platform = CourierPlatform.PDD,
                        code = code,
                        expiresAt = if (expireAt > now) expireAt else now + 10 * 60 * 1000L,
                        source = "拼多多官方 H5",
                        detail = "官方取快递页 · 同源代理读取"
                    )
                )
                saveCurrentCookies()
            }

            val items = env.optJSONArray("parcels") ?: JSONArray()
            var added = 0
            var updated = 0
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val parcel = pddParcel(item) ?: continue
                if (store.upsert(parcel)) added++ else updated++
            }
            if (items.length() > 0) store.lastSyncAt = now

            val login = env.optBoolean("login")
            val body = env.optString("body")
            statusView.text = when {
                code.isNotBlank() && items.length() > 0 ->
                    "已读取拼多多身份码和 ${items.length()} 件待取包裹"
                code.isNotBlank() && items.length() == 0 ->
                    "已读取拼多多身份码，待取包裹还在加载"
                items.length() > 0 ->
                    "已读取 ${items.length()} 件待取包裹，身份码还在加载"
                login || body.contains("登录") ->
                    "请在拼多多网页完成登录；登录后会自动读取"
                else ->
                    "拼多多页面暂未返回数据，请刷新或完成页面提示"
            }

            if (code.isNotBlank() && items.length() == 0 && !pddParcelsAsked) {
                pddParcelsAsked = true
                webView.evaluateJavascript(
                    "window.__jmdxCampusPdd&&window.__jmdxCampusPdd.openParcelsTab()",
                    null
                )
            }

            if (manual) {
                if (code.isNotBlank()) {
                    val summary = buildString {
                        append("拼多多身份码已保存")
                        if (items.length() > 0) append(" · 包裹 ${items.length()} 件")
                        if (added > 0) append(" · 新增 $added 件")
                    }
                    Toast.makeText(this, summary, Toast.LENGTH_SHORT).show()
                    finishWithResult(summary)
                } else {
                    statusView.text = "还没有读到拼多多身份码；请确认已登录并停留在官方页面"
                }
                return@evaluateJavascript
            }

            if (pddH5Attempts < 24 && (code.isBlank() || items.length() == 0)) {
                retryPddH5(manual = false)
            }
        }
    }

    private fun retryPddH5(manual: Boolean) {
        if (manual || mode != MODE_PDD_H5 || pddH5Attempts >= 24 || isFinishing) return
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing) scrapePddH5(manual = false)
        }, 2500)
    }

    private fun pddParcel(item: JSONObject): CourierParcel? {
        val code = item.optString("code").trim()
        if (code.isBlank()) return null
        val station = item.optString("station").trim().ifBlank { "多多驿站" }
        val title = item.optString("title").trim()
        val text = item.optString("text").trim()
        val status = when (item.optString("status").uppercase()) {
            "PICKED" -> ParcelStatus.PICKED
            "TRANSIT" -> ParcelStatus.TRANSIT
            else -> ParcelStatus.AWAITING
        }
        return CourierParcel(
            id = item.optString("id").ifBlank { "pdd:$code" },
            platform = CourierPlatform.PDD,
            code = code,
            station = station,
            title = title.take(50),
            company = "拼多多",
            status = status,
            source = "拼多多官方 H5",
            orderId = code,
            arrivedAt = if (status == ParcelStatus.AWAITING) System.currentTimeMillis() else 0L,
            raw = text.take(300)
        )
    }

    private fun scrapeJdIdentity(manual: Boolean) {
        if (mode != MODE_JD_IDENTITY) return
        val currentUrl = webView.url.orEmpty()
        val host = runCatching { Uri.parse(currentUrl).host.orEmpty() }.getOrDefault("")
        if (host.contains("plogin") || host.contains("passport") || currentUrl.contains("login")) {
            statusView.text = "请先在京东网页完成登录；登录后会自动读取身份码"
            retryJdIdentity(manual)
            return
        }
        if (manual) {
            jdIdentityAttempts = 0
            jdRefreshAsked = false
        }
        if (!manual && jdIdentityAttempts >= 12) return
        jdIdentityAttempts++
        statusView.text = "正在读取京东官方身份码…"
        webView.evaluateJavascript(
            "(function(){return window.__jmdxCampusJd?window.__jmdxCampusJd.snapshot():'';})()"
        ) { raw ->
            val text = unquote(raw)
            if (text.isBlank() || text == "null") {
                statusView.text = "京东身份码页还没加载完；如已登录，请稍等或点「重新读取」"
                retryJdIdentity(manual)
                return@evaluateJavascript
            }
            val env = runCatching { JSONObject(text) }.getOrNull()
            if (env == null) {
                statusView.text = "京东身份码页返回结构异常，请刷新重试"
                retryJdIdentity(manual)
                return@evaluateJavascript
            }
            val code = env.optString("code").trim()
            if (code.isNotBlank()) {
                val store = CourierStore(applicationContext)
                store.saveIdentity(
                    CourierIdentity(
                        platform = CourierPlatform.JD,
                        code = code,
                        expiresAt = System.currentTimeMillis() + 20 * 60 * 1000L,
                        source = "京东官方身份码",
                        detail = "京东身份码页 · 官方每 20 分钟更新"
                    )
                )
                saveCurrentCookies()
                statusView.text = "已读取京东身份码"
                Toast.makeText(this, "京东身份码已更新", Toast.LENGTH_SHORT).show()
                if (manual) finishWithResult("京东身份码已更新")
                return@evaluateJavascript
            }

            val login = env.optBoolean("login")
            val body = env.optString("body")
            if (login || body.contains("登录")) {
                statusView.text = "请在京东网页完成登录；登录后会自动读取"
            } else if (!jdRefreshAsked) {
                jdRefreshAsked = true
                statusView.text = "正在触发京东官方刷新，以捕获身份码…"
                webView.evaluateJavascript(
                    "window.__jmdxCampusJd&&window.__jmdxCampusJd.refresh()",
                    null
                )
            } else {
                statusView.text = "京东页面没有返回身份码；请点「重新读取」或手动粘贴"
            }
            retryJdIdentity(manual)
        }
    }

    private fun retryJdIdentity(manual: Boolean) {
        if (manual || mode != MODE_JD_IDENTITY || jdIdentityAttempts >= 12 || isFinishing) return
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing) scrapeJdIdentity(manual = false)
        }, 2500)
    }

    private fun isPddBundle(raw: String): Boolean {
        val uri = Uri.parse(raw)
        val host = uri.host ?: return false
        val path = uri.path ?: return false
        if (!host.endsWith(".pddpic.com")) return false
        if (!host.startsWith("pfile") && !host.startsWith("static")) return false
        return path.endsWith(".js") || path.contains("/_next/static/chunks/")
    }

    private fun loadPddBundle(raw: String): ByteArray? {
        pddBundleCache[raw]?.let { return it }
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(raw).openConnection() as HttpURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept", "*/*")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("Referer", "https://m.pinduoduo.net/mdkd/package")
            connection.setRequestProperty("User-Agent", mobileUserAgent)
            if (connection.responseCode != 200) return null
            val contentType = connection.contentType.orEmpty()
            if (!contentType.contains("javascript", ignoreCase = true) &&
                !contentType.contains("ecmascript", ignoreCase = true)
            ) return null

            var input: InputStream = connection.inputStream
            if (connection.contentEncoding.equals("gzip", ignoreCase = true)) {
                input = GZIPInputStream(input)
            }
            val original = ByteArrayOutputStream()
            input.use { stream ->
                val buffer = ByteArray(8192)
                var count: Int
                while (stream.read(buffer).also { count = it } != -1) {
                    if (original.size() + count > 6 * 1024 * 1024) return null
                    original.write(buffer, 0, count)
                }
            }
            val output = ByteArrayOutputStream()
            output.write((pddBridgeScript + "\n").toByteArray(StandardCharsets.UTF_8))
            output.write(original.toByteArray())
            val patched = output.toByteArray()
            pddBundleCache[raw] = patched
            patched
        } catch (error: Exception) {
            Log.w("CourierPdd", "bundle fetch error ${error.javaClass.simpleName}: ${error.message}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun scrapePddIdentity(manual: Boolean) {
        if (mode != MODE_PDD_IDENTITY) return
        if (!manual && identityAttempts >= 15) return
        identityAttempts++
        statusView.text = "正在读取拼多多身份码…"
        webView.evaluateJavascript(PDD_IDENTITY_JS) { raw ->
            val text = unquote(raw)
            val env = runCatching { JSONObject(text) }.getOrNull()
            val code = env?.optString("code").orEmpty().trim()
            if (code.isNotBlank()) {
                val now = System.currentTimeMillis()
                val store = CourierStore(applicationContext)
                store.saveIdentity(
                    CourierIdentity(
                        platform = CourierPlatform.PDD,
                        code = code,
                        expiresAt = now + 10 * 60 * 1000L,
                        source = "拼多多身份码",
                        detail = "官方 H5 每 10 分钟自动更新"
                    )
                )
                saveCurrentCookies()
                statusView.text = "已读到拼多多身份码：$code"
                Toast.makeText(this, "拼多多身份码已更新", Toast.LENGTH_SHORT).show()
                webView.postDelayed({ finishWithResult("拼多多身份码已更新") }, 700)
                return@evaluateJavascript
            }
            val body = env?.optString("body").orEmpty()
            val reason = when {
                body.contains("登录") || body.contains("手机号") -> "页面要求登录，请先在页面登录拼多多"
                body.contains("绑定") -> "请先绑定手机号再获取身份码"
                else -> "还没读到身份码，页面可能还在加载或该账号未开通"
            }
            statusView.text = reason
            if (!manual && identityAttempts < 15) {
                Handler(Looper.getMainLooper()).postDelayed({
                    if (!isFinishing) scrapePddIdentity(manual = false)
                }, 2500)
            }
        }
    }

    private fun parseResult(rawCallback: String?, jd: Boolean) {
        val raw = unquote(rawCallback)
        if (raw.isBlank() || raw == "null") {
            statusView.text = "页面还没加载完，登录后点「重新解析」"
            harvestDone = false
            return
        }
        val result = runCatching { if (jd) parseJd(raw) else parsePdd(raw) }
            .getOrElse {
                statusView.text = "页面解析失败：${it.message ?: "结构变了"}"
                harvestDone = false
                return
            }
        statusView.text = result.message
        if (result.items.isNotEmpty()) {
            val store = CourierStore(applicationContext)
            var added = 0
            for (p in result.items) if (store.upsert(p)) added++
            store.lastSyncAt = System.currentTimeMillis()
            statusView.text = "${result.message} · 新增 $added 件"
            Toast.makeText(this, "已导入 ${result.items.size} 条，新增 $added 条", Toast.LENGTH_SHORT).show()
            if (added > 0) {
                saveCurrentCookies()
                webView.postDelayed({ finishWithResult("${result.message} · 新增 $added 件") }, 700)
            }
        }
    }

    private fun parseJd(raw: String): HarvestResult {
        val env = JSONObject(raw)
        val items = env.optJSONArray("items") ?: JSONArray()
        val out = ArrayList<CourierParcel>()
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val orderId = it.optString("orderId")
            if (orderId.isBlank()) continue
            val delivery = it.optString("delivery")
            val statusHint = it.optString("statusHint")
            val title = it.optString("itemTitle").ifBlank { it.optString("shopName") }.ifBlank { "京东订单" }
            val parsed = CourierParser.parse("$delivery\n$statusHint\n$title")
            val status = statusOf("$delivery $statusHint", parsed.code.isNotBlank())
            out.add(
                CourierParcel(
                    id = "jd:$orderId",
                    platform = CourierPlatform.JD,
                    code = parsed.code,
                    mailNo = parsed.mailNo,
                    station = parsed.station,
                    company = parsed.company.ifBlank { "京东物流" },
                    title = title.take(50),
                    status = status,
                    source = "京东",
                    orderId = orderId,
                    arrivedAt = if (status == ParcelStatus.AWAITING) System.currentTimeMillis() else 0L,
                    raw = "$delivery $statusHint".take(300)
                )
            )
        }
        val note = if (items.length() == 0) {
            val title = env.optString("title")
            if (title.contains("登录")) "京东未登录，先在页面里登录" else "京东没有待收货订单（$title）"
        } else "京东解析到 ${items.length()} 条订单"
        return HarvestResult(out, note)
    }

    private fun parsePdd(raw: String): HarvestResult {
        val env = JSONObject(raw)
        val items = env.optJSONArray("items") ?: JSONArray()
        val out = ArrayList<CourierParcel>()
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val orderSn = it.optString("orderSn")
            if (orderSn.isBlank()) continue
            val text = it.optString("text")
            val parsed = CourierParser.parse(text)
            val status = statusOf(text, parsed.code.isNotBlank())
            out.add(
                CourierParcel(
                    id = "pdd:$orderSn",
                    platform = CourierPlatform.PDD,
                    code = parsed.code,
                    mailNo = parsed.mailNo,
                    station = parsed.station,
                    company = parsed.company.ifBlank { "拼多多" },
                    title = titleOf(text),
                    status = status,
                    source = "拼多多",
                    orderId = orderSn,
                    arrivedAt = if (status == ParcelStatus.AWAITING) System.currentTimeMillis() else 0L,
                    raw = text.take(300)
                )
            )
        }
        val note = if (items.length() == 0) {
            val title = env.optString("title")
            if (title.contains("登录")) "拼多多未登录，先在页面里登录" else "拼多多没解析到订单（$title）"
        } else "拼多多解析到 ${items.length()} 条订单"
        return HarvestResult(out, note)
    }

    private fun statusOf(text: String, hasCode: Boolean): ParcelStatus {
        if (Regex("已完成|已签收|交易完成|已收货|已取件").containsMatchIn(text)) return ParcelStatus.PICKED
        if (hasCode) return ParcelStatus.AWAITING
        if (Regex("待发货|未发货|待出库|备货|已下单|运输|派送|揽收|已发货|配送|待取件").containsMatchIn(text)) {
            return ParcelStatus.TRANSIT
        }
        return ParcelStatus.TRANSIT
    }

    private fun titleOf(text: String): String {
        val line = text.replace(Regex("\\s+"), " ").trim()
        return line.take(36).ifBlank { "拼多多包裹" }
    }

    private fun saveCurrentCookies() {
        if (platformKey.isBlank()) return
        val platform = CourierPlatform.fromKey(platformKey) ?: return
        val cookies = collectCookies()
        if (cookies.isNotBlank()) {
            CourierStore(applicationContext).saveCookie(platform, cookies)
        }
    }

    private fun finishLogin() {
        val cookies = collectCookies()
        if (cookies.isBlank()) {
            Toast.makeText(this, "没有读到 Cookie，请确认页面已加载", Toast.LENGTH_SHORT).show()
            return
        }
        val hasSession = when (platformKey) {
            CourierPlatform.CAINIAO.key -> listOf("tracknick", "_m_h5_tk", "cookie2", "unb").any { cookies.contains("$it=") }
            CourierPlatform.JD.key -> listOf("pt_key", "pt_pin", "thor").any { cookies.contains("$it=") }
            CourierPlatform.PDD.key -> listOf("PDDAccessToken", "pdd_user_id").any { cookies.contains("$it=") }
            else -> true
        }
        if (!hasSession) {
            statusView.text = "没检测到登录态，请先完成登录再点「完成」"
            Toast.makeText(this, "没检测到登录态，请先登录", Toast.LENGTH_SHORT).show()
            return
        }
        setResult(
            RESULT_OK,
            Intent().putExtra(EXTRA_RESULT_COOKIE, cookies).putExtra(EXTRA_PLATFORM, platformKey)
        )
        finish()
    }

    private fun finishWithResult(message: String) {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_MESSAGE, message))
        finish()
    }

    private fun collectCookies(): String {
        val urls = when (platformKey) {
            CourierPlatform.CAINIAO.key -> listOf(
                "https://h5.m.taobao.com", "https://www.taobao.com",
                "https://login.taobao.com", "https://m.taobao.com"
            )
            CourierPlatform.JD.key -> listOf(
                "https://my.m.jd.com", "https://home.m.jd.com",
                "https://www.jd.com", "https://plogin.m.jd.com",
                "https://convenient-h5.jd.com", "https://lop-proxy.jd.com"
            )
            CourierPlatform.PDD.key -> listOf(
                "https://mobile.yangkeduo.com", "https://www.pinduoduo.com",
                "https://m.pinduoduo.com", "https://m.pinduoduo.net"
            )
            else -> listOf(targetUrl)
        }
        val pairs = linkedMapOf<String, String>()
        for (url in urls) {
            val raw = CookieManager.getInstance().getCookie(url).orEmpty()
            raw.split(";").forEach { part ->
                val kv = part.trim().split("=", limit = 2)
                if (kv.size == 2 && kv[0].isNotBlank() && kv[1].isNotBlank()) {
                    pairs[kv[0]] = kv[1]
                }
            }
        }
        CookieManager.getInstance().flush()
        return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun injectCookies(cookie: String) {
        if (cookie.isBlank()) return
        val domains = when (platformKey) {
            CourierPlatform.JD.key -> listOf("jd.com")
            CourierPlatform.PDD.key -> listOf("yangkeduo.com", "pinduoduo.com", "pinduoduo.net", "m.pinduoduo.net")
            else -> listOf("taobao.com")
        }
        val pairs = cookie.split(";").mapNotNull { part ->
            val kv = part.trim().split("=", limit = 2)
            if (kv.size == 2 && kv[0].isNotBlank() && kv[1].isNotBlank()) kv[0] to kv[1] else null
        }
        for (domain in domains) {
            for ((name, value) in pairs) {
                CookieManager.getInstance().setCookie(
                    "https://$domain",
                    "$name=$value; Domain=.$domain; Path=/"
                )
            }
        }
        CookieManager.getInstance().flush()
    }

    private fun unquote(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching {
            val value = JSONTokener(raw).nextValue()
            when (value) {
                is String -> value
                is JSONObject -> value.toString()
                else -> raw
            }
        }.getOrDefault(raw)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class HarvestResult(val items: List<CourierParcel>, val message: String)

    companion object {
        const val MODE_LOGIN = "login"
        const val MODE_HARVEST = "harvest"
        const val MODE_PDD_IDENTITY = "pdd_identity"
        const val MODE_PDD_H5 = "pdd_h5"
        const val MODE_JD_IDENTITY = "jd_identity"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_PLATFORM = "extra_platform"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_COOKIE = "extra_cookie"
        const val EXTRA_RESULT_COOKIE = "extra_result_cookie"
        const val EXTRA_RESULT_MESSAGE = "extra_result_message"

        private const val SCROLL = "window.scrollTo(0, document.body.scrollHeight); 'ok'"

        private const val JD_CLICK_ALL = """
            (function(){
              var els=[].slice.call(document.querySelectorAll('a,div,span,button'));
              for (var i=0;i<els.length;i++){
                var s=(els[i].textContent||'').trim();
                if(s==='全部订单'||s==='查看全部订单'){ els[i].click(); return 'clicked'; }
              }
              var m=document.querySelector('.my_order_entrance');
              if(m){ m.click(); return 'entrance'; }
              return 'none';
            })()
        """

        private const val JD_DISCOVER = """
            (function(){
              function txt(el){ return el ? (el.textContent || '').replace(/\s+/g, ' ').trim() : ''; }
              function cardOf(el){
                var n = el;
                while (n && n.parentElement) {
                  n = n.parentElement;
                  if (n.querySelector && n.querySelector('[class*="order_item"]')) return n;
                }
                return null;
              }
              var out = [], seen = {};
              [].slice.call(document.querySelectorAll('[class*="order_state"]')).forEach(function(st){
                var card = cardOf(st) || st.parentElement;
                if (!card) return;
                var ep = card.querySelector('[data-eparam]');
                var json = {};
                if (ep) {
                  var raw = ep.getAttribute('data-eparam') || '';
                  try { json = JSON.parse(raw) } catch (e) { try { json = JSON.parse(raw.replace(/&quot;/g, '"')) } catch (e2) {} }
                }
                var id = String(json.orderid || '');
                if (!/^\d{8,}$/.test(id) || seen[id]) return;
                seen[id] = 1;
                var cardTxt = txt(card);
                out.push({
                  orderId: id,
                  statusHint: txt(st),
                  shopName: txt(card.querySelector('[class*="shop_title"]')),
                  itemTitle: txt(card.querySelector('[class*="desc"]')),
                  delivery: txt(card.querySelector('[class*="order_wuliubar"]'))
                });
              });
              return JSON.stringify({ items: out, url: location.href, title: document.title, body: (document.body.innerText||'').slice(0,1500) });
            })()
        """

        private const val PDD_DISCOVER = """
            (function(){
              var out=[], seen={};
              var as=[].slice.call(document.querySelectorAll('a[href*="order_sn"],a[href*="order_detail"]'));
              as.forEach(function(a){
                var m=(a.getAttribute('href')||'').match(/order_sn=([0-9]{6,}-?[0-9]{6,})/);
                if(!m) return;
                var id=m[1];
                if(seen[id]) return;
                seen[id]=1;
                var card=a;
                for(var i=0;i<6 && card.parentElement;i++){
                  card=card.parentElement;
                  if((card.innerText||'').length>60) break;
                }
                out.push({orderSn:id,text:(card.innerText||'').replace(/\s+/g,' ').slice(0,400)});
              });
              if(out.length===0){
                var body=(document.body.innerText||'');
                var re=/order_sn=([0-9]{6,}-?[0-9]{6,})/g, mm, html=document.documentElement.innerHTML;
                while((mm=re.exec(html))){ if(!seen[mm[1]]){ seen[mm[1]]=1; out.push({orderSn:mm[1],text:body.slice(0,200)}); } }
              }
              return JSON.stringify({url:location.href,title:document.title,items:out,body:(document.body.innerText||'').slice(0,2000)});
            })()
        """

        private const val PDD_IDENTITY_JS = """
            (function(){
              function clean(s){ return (s||'').replace(/[ \t\r\n]/g,'').trim(); }
              var el=document.querySelector('.identification-code-content-code');
              var code=el?clean(el.textContent):'';
              if(!code){
                var els=[].slice.call(document.querySelectorAll('div,span,p,strong'));
                for(var i=0;i<els.length;i++){
                  var t=clean(els[i].textContent);
                  if(t && t.length>=6 && t.length<=18 && /^[0-9A-Za-z]+$/.test(t) &&
                     /身份码|取件/.test((els[i].parentElement||{}).innerText||'')){ code=t; break; }
                }
              }
              return JSON.stringify({
                code: code,
                url: location.href,
                title: document.title,
                body: (document.body.innerText||'').slice(0,1600)
              });
            })()
        """
    }
}
