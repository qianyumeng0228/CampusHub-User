package com.jmdx.campus.data.webvpn

import android.content.Context
import android.webkit.CookieManager
import org.json.JSONObject

/**
 * 学校统一身份认证 cookie 的持久化 / 备份。
 *
 * 原理和网盘下载器一样：CAS 登录成功后服务端通过 Set-Cookie 下发 CASTGC、
 * JSESSIONID、sdp_user_token 等票据，WebView 的 CookieManager 会落盘；
 * 这里再做一层快照，换机 / 重装 / 清数据后可以直接把整串 cookie 灌回去，
 * 免掉重复登录，也避免多套 CAS 各建一个 TGT 互相顶。
 */
object HuebCookieStore {

    private const val PREF = "hueb_cookie_jar"
    private const val KEY = "snapshot"

    /** 需要纳入快照的入口（主站 + aTrust 网关两套域名都要）。 */
    val HOSTS = listOf(
        "https://cas.hueb.edu.cn",
        "https://cas-hueb-edu-cn-s.vpn.hueb.edu.cn:8118",
        "https://ehall.hueb.edu.cn",
        "https://ehall-hueb-edu-cn-s.vpn.hueb.edu.cn:8118",
        "https://jwxt.hueb.edu.cn",
        "https://jwxt-hueb-edu-cn-s.vpn.hueb.edu.cn:8118",
        "https://card.hueb.edu.cn",
        "https://card-hueb-edu-cn-s.vpn.hueb.edu.cn:8118",
        "https://vpn.hueb.edu.cn",
        "https://webvpn.hueb.edu.cn",
        "https://libapp.hueb.edu.cn"
    )

    /** 快照当前所有域的 cookie，返回 JSON 文本。 */
    fun snapshot(context: Context): String {
        val cm = CookieManager.getInstance()
        val obj = JSONObject()
        HOSTS.forEach { host ->
            val raw = cm.getCookie(host)
            if (!raw.isNullOrBlank()) obj.put(host, raw)
        }
        cm.flush()
        val text = obj.toString()
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, text).apply()
        return text
    }

    /** 把快照写回 CookieManager，返回写回的域数量。 */
    fun restore(context: Context, json: String): Int {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return 0
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        var count = 0
        obj.keys().forEach { host ->
            val raw = obj.optString(host)
            raw.split("; ").forEach { pair ->
                val i = pair.indexOf('=')
                if (i > 0) {
                    cm.setCookie(host, pair.substring(0, i).trim() + "=" + pair.substring(i + 1).trim())
                }
            }
            count++
        }
        cm.flush()
        return count
    }

    /** 启动时恢复上次快照。 */
    fun restoreSaved(context: Context): Int {
        val json = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return 0
        return restore(context, json)
    }

    fun saved(context: Context): String? =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
}
