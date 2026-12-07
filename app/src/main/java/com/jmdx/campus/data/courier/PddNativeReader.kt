package com.jmdx.campus.data.courier

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.concurrent.TimeUnit

/**
 * 从拼多多 App 的“身份码”页面读取身份码。
 *
 * 用户主动点击后才会执行：打开拼多多取快递页 → 切到身份码 tab → 用 root 的
 * uiautomator dump 读取当前页面文字。只读当前页面，不上传、不保存截图。
 * 必须由手机已 root 且已登录拼多多 App 时使用。
 */
object PddNativeReader {

    private const val PDD_PACKAGE = "com.xunmeng.pinduoduo"
    const val OPEN_URL =
        "https://mobile.yangkeduo.com/undefined.html?add_download_task=1&android_browser_download=1" +
            "&campaign=mdkd&ios_fast_download=1" +
            "&jump_url=https%3A%2F%2Fm.pinduoduo.net%2Fmdkd%2Fpackage%3Fentry_source%3D18" +
            "%26extra_params%3Dfrom_wx_jump%253D1%26p_channel%3D0" +
            "&src=weixin&task_apk_tag=3&window_id=30469"

    private val codeRegex = Regex("dd[0-9]{18,32}", RegexOption.IGNORE_CASE)
    private val identityTabRegex = Regex(
        "text=\"身份码\".{0,400}?bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )

    fun read(context: Context): String {
        openPdd(context)
        Thread.sleep(3800)

        var xml = dumpUiWithRetry()
        // 只有出现“绑定手机号”弹窗时才返回；不要误退出已经绑定过的取快递页。
        if (xml.contains("绑定手机号") || xml.contains("验证并绑定")) {
            shell("input keyevent 4")
            Thread.sleep(900)
        }
        shell("input tap 540 2288")
        Thread.sleep(2600)

        xml = dumpUiWithRetry()
        var code = codeRegex.find(xml)?.value.orEmpty()
        if (code.isNotBlank()) return code

        // 有些版本 tab 位置不同：从 dump 里找到“身份码”tab 的真实坐标再点一次。
        val tab = identityTabRegex.findAll(xml).maxByOrNull { it.groupValues[4].toIntOrNull() ?: 0 }
        if (tab != null) {
            val x = (tab.groupValues[1].toInt() + tab.groupValues[3].toInt()) / 2
            val y = (tab.groupValues[2].toInt() + tab.groupValues[4].toInt()) / 2
            shell("input tap $x $y")
            Thread.sleep(2200)
            xml = dumpUi()
            code = codeRegex.find(xml)?.value.orEmpty()
            if (code.isNotBlank()) return code
        }

        throw IllegalStateException("拼多多身份码页面没有读到 dd 开头的身份码，请确认已登录拼多多")
    }

    fun bringToFront() {
        runCatching {
            shell("am start -n com.jmdx.campus/.ui.courier.CourierActivity >/dev/null 2>&1")
        }
    }

    private fun openPdd(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(OPEN_URL)).apply {
            setPackage(PDD_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun dumpUiWithRetry(): String {
        repeat(3) { attempt ->
            val xml = dumpUi()
            if (xml.contains("<hierarchy")) return xml
            if (attempt < 2) Thread.sleep(1200)
        }
        return ""
    }

    private fun dumpUi(): String {
        val path = "/data/local/tmp/jmdx_pdd_ui.xml"
        val cmd = "rm -f $path; uiautomator dump $path >/dev/null 2>&1; cat $path 2>/dev/null"
        return shell(cmd)
    }

    private fun shell(command: String): String {
        val su = "/system/bin/su"
        val p = ProcessBuilder(su, "-c", command).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        if (!p.waitFor(8, TimeUnit.SECONDS)) {
            p.destroy()
            return out
        }
        return out
    }
}
