package com.jmdx.campus.data.courier

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * 通用快递读屏：淘宝/菜鸟、京东、拼多多、丰巢。
 *
 * 原则：
 * - 只在官方 App 窗口里读，不读聊天、支付等页面；
 * - 只抓“身份码/取件码/取货码/开柜码”附近的值，不抓任意 4-8 位数字；
 * - 拼多多额外自动点“身份码”tab，其他平台不自动点按钮，避免误操作。
 *
 * 这是短信/通知之外的兜底，不需要 root。
 */
class CourierAccessibilityService : AccessibilityService() {

    private var lastPddClickAt = 0L
    private val lastSaved = HashMap<String, Long>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        val platform = platformForPackage(pkg) ?: return
        val root = rootInActiveWindow ?: return
        val texts = ArrayList<String>()
        collect(root, texts)
        if (texts.isEmpty()) return

        when (platform) {
            CourierPlatform.PDD -> readPdd(root, texts)
            CourierPlatform.CAINIAO -> readCainiao(texts)
            CourierPlatform.JD -> readJd(texts)
            CourierPlatform.FC -> readFengchao(texts)
            else -> Unit
        }
    }

    // ---------- 拼多多 ----------

    private fun readPdd(root: AccessibilityNodeInfo, texts: List<String>) {
        val identity = texts.firstOrNull { PDD_ID.matches(it) }
        if (identity != null) {
            saveIdentity(CourierPlatform.PDD, identity, "拼多多 App", "10 分钟有效")
            return
        }

        val parcelCode = findLabeledCode(texts, PARCEL_LABELS, GENERIC_PARCEL)
        if (parcelCode != null) {
            saveParcel(CourierPlatform.PDD, parcelCode, "拼多多 App", stationOf(texts))
        }

        // 可能还停在「取快递」页，点一下底部「身份码」。
        val now = SystemClock.uptimeMillis()
        if (now - lastPddClickAt > 1500) {
            val tab = findText(root, "身份码")
            if (tab != null) {
                lastPddClickAt = now
                click(tab)
            }
        }
    }

    // ---------- 淘宝 / 菜鸟 ----------

    private fun readCainiao(texts: List<String>) {
        val identity = texts.firstOrNull { TAOBAO_ID.matches(it) }
        if (identity != null) {
            saveIdentity(CourierPlatform.CAINIAO, identity, "淘宝/菜鸟 App", "淘宝身份码")
        }

        val code = texts.firstOrNull { CAINIAO_CODE.matches(it) }
            ?: findLabeledCode(texts, PARCEL_LABELS, GENERIC_PARCEL)
        if (code != null) {
            saveParcel(CourierPlatform.CAINIAO, code, "淘宝/菜鸟 App", stationOf(texts))
        }
    }

    // ---------- 京东 ----------

    private fun readJd(texts: List<String>) {
        val identity = findLabeledCode(texts, listOf("身份码"), JD_IDENTITY)
        if (identity != null) {
            saveIdentity(CourierPlatform.JD, identity, "京东 App", "京东身份码")
        }

        val code = findLabeledCode(texts, PARCEL_LABELS + "自提码", GENERIC_PARCEL)
        if (code != null) {
            saveParcel(CourierPlatform.JD, code, "京东 App", stationOf(texts))
        }
    }

    // ---------- 丰巢 ----------

    private fun readFengchao(texts: List<String>) {
        val code = findLabeledCode(texts, PARCEL_LABELS + "开柜码", FC_CODE)
        if (code != null) {
            saveParcel(CourierPlatform.FC, code, "丰巢 App", stationOf(texts))
        }
    }

    // ---------- 保存 ----------

    private fun saveIdentity(platform: CourierPlatform, code: String, app: String, detail: String) {
        val key = "id:${platform.key}:$code"
        val now = System.currentTimeMillis()
        if (lastSaved[key] != null && now - lastSaved[key]!! < 10 * 60 * 1000L) return
        val old = CourierStore(this).identity(platform)
        if (old?.code == code && !old.expired) {
            lastSaved[key] = now
            return
        }
        CourierStore(this).saveIdentity(
            CourierIdentity(
                platform = platform,
                code = code,
                expiresAt = now + 10 * 60 * 1000L,
                detail = detail,
                source = "无障碍读屏 · $app"
            )
        )
        lastSaved[key] = now
        toast("${platform.short}身份码已读取")
    }

    private fun saveParcel(platform: CourierPlatform, code: String, app: String, station: String) {
        val key = "parcel:${platform.key}:$code"
        val now = System.currentTimeMillis()
        if (lastSaved[key] != null && now - lastSaved[key]!! < 10 * 60 * 1000L) return
        val store = CourierStore(this)
        if (store.parcels().any { it.platform == platform && it.code == code }) {
            lastSaved[key] = now
            return
        }
        store.upsert(
            CourierParcel(
                id = "${platform.key}:a11y:$code",
                platform = platform,
                code = code,
                station = station,
                company = platform.title,
                title = "${platform.short}取件码",
                status = ParcelStatus.AWAITING,
                source = "无障碍读屏 · $app",
                arrivedAt = now,
                carrierCode = platform.enterpriseCarrier,
                stationType = platform.key
            )
        )
        lastSaved[key] = now
        toast("${platform.short}取件码已读取")
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    // ---------- 文本 / 节点 ----------

    /**
     * 在“身份码/取件码”标签本身或后面 3 个文本节点里找码。
     * 这样只读页面上的码，不会把订单号、手机号当取件码。
     */
    private fun findLabeledCode(
        texts: List<String>,
        labels: Collection<String>,
        pattern: Regex
    ): String? {
        for (i in texts.indices) {
            val text = texts[i]
            if (labels.none { text.contains(it) }) continue
            val inline = pattern.find(text)?.value
            if (inline != null) return inline
            for (j in i + 1..minOf(i + 3, texts.lastIndex)) {
                val candidate = texts[j].trim()
                if (candidate.length > 40) continue
                val hit = pattern.find(candidate)?.value
                if (hit != null) return hit
            }
        }
        return null
    }

    private fun stationOf(texts: List<String>): String {
        for (text in texts) {
            STATION_BRACKET.find(text)?.groupValues?.getOrNull(1)?.let {
                if (it.length in 2..30) return it
            }
        }
        return texts.firstOrNull {
            it.length in 4..30 && (it.contains("驿站") || it.contains("快递柜") ||
                it.contains("丰巢") || it.contains("近邻宝") || it.contains("自提点"))
        }.orEmpty()
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) out.add(text)
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotEmpty()) out.add(desc)
        for (i in 0 until node.childCount) {
            collect(node.getChild(i), out)
        }
    }

    private fun findText(node: AccessibilityNodeInfo, target: String): AccessibilityNodeInfo? {
        val text = node.text?.toString()?.trim().orEmpty()
        if (text == target) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findText(child, target)
            if (found != null) return found
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo) {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {
            val n = current ?: return
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            current = n.parent
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        const val PDD_PACKAGE = "com.xunmeng.pinduoduo"
        private const val TAOBAO_PACKAGE = "com.taobao.taobao"
        private const val CAINIAO_PACKAGE = "com.cainiao.wireless"
        private const val JD_PACKAGE = "com.jingdong.app.mall"
        private const val FC_PACKAGE = "com.fcbox.hiveconsumer"

        private val PDD_ID = Regex("dd[0-9]{12,40}", RegexOption.IGNORE_CASE)
        private val TAOBAO_ID = Regex("(?:XNST|XN)[0-9A-Z]{8,26}")
        private val JD_IDENTITY = Regex("(?<![0-9A-Za-z])[0-9A-Za-z]{6,24}(?![0-9A-Za-z])")
        private val CAINIAO_CODE = Regex("\\b[0-9]{1,2}-[0-9]{1,2}-[0-9]{3,4}\\b")
        private val FC_CODE = Regex("(?<![0-9])[0-9]{4,8}(?![0-9])")
        private val GENERIC_PARCEL = Regex("(?<![0-9A-Za-z])[0-9A-Za-z][0-9A-Za-z-]{3,15}(?![0-9A-Za-z])")
        private val STATION_BRACKET = Regex("【([^】]{2,30})】")
        private val PARCEL_LABELS = listOf("取件码", "取货码", "提货码", "领取码", "取件密码")

        fun platformForPackage(pkg: String): CourierPlatform? = when {
            pkg == PDD_PACKAGE -> CourierPlatform.PDD
            pkg == TAOBAO_PACKAGE || pkg == CAINIAO_PACKAGE -> CourierPlatform.CAINIAO
            pkg == JD_PACKAGE -> CourierPlatform.JD
            pkg == FC_PACKAGE -> CourierPlatform.FC
            else -> null
        }

        fun component(context: Context): ComponentName =
            ComponentName(context, CourierAccessibilityService::class.java)

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.split(':').any {
                it.equals(component(context).flattenToString(), ignoreCase = true)
            }
        }

        fun openSettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
