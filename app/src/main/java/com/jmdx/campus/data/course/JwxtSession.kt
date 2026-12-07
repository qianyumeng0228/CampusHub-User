package com.jmdx.campus.data.course

import android.webkit.CookieManager
import com.jmdx.campus.data.profile.HuebProfile
import com.jmdx.campus.data.webvpn.CampusWebVpn

/**
 * 教务登录态只存在 WebView 的 Cookie 里，应用进程重启后依然有效，直到 Cookie 过期或用户退出登录。
 * 注意：正方把 JSESSIONID 写在 /jwglxt 路径下，必须用接口地址取 Cookie，用根地址取会漏掉它。
 *
 * 校外访问时，教务会经过 vpn.hueb.edu.cn 的 aTrust 业务网关，Cookie 落在
 * jwxt-hueb-edu-cn-s.vpn.hueb.edu.cn 上；门户会话 Cookie 落在 vpn.hueb.edu.cn 和
 * ehall-hueb-edu-cn-s.vpn.hueb.edu.cn 上。这里同时检查直连、网关、门户三套。
 */
object JwxtSession {

    fun apiUrl(baseUrl: String = HuebProfile.profile.jwxtBaseUrl): String =
        baseUrl + HuebProfile.profile.courseApiPath + "?gnmkdm=N2151"

    fun cookieAt(baseUrl: String): String =
        CookieManager.getInstance().getCookie(apiUrl(baseUrl)).orEmpty()

    fun directCookie(): String = cookieAt(HuebProfile.profile.jwxtBaseUrl)

    fun gatewayCookie(): String = cookieAt(CampusWebVpn.JWXT_BASE)

    /** aTrust 门户会话（vpn.hueb.edu.cn）。 */
    fun portalCookie(): String =
        CookieManager.getInstance().getCookie(CampusWebVpn.BUSINESS_HOME).orEmpty()

    /** 个人门户（一网通办）会话。 */
    fun ehallCookie(): String =
        CookieManager.getInstance().getCookie(CampusWebVpn.EAHALL_BASE).orEmpty()

    /** 是否已经有业务网关/个人门户的校外会话（不要求已经是教务）。 */
    fun hasPortalSession(): Boolean {
        val all = portalCookie() + ";" + ehallCookie() + ";" + gatewayCookie()
        return CampusWebVpn.PORTAL_COOKIE_NAMES.any { all.contains("$it=") }
    }

    /** 用于同步时逐个尝试：校外网关优先，校园网直连兜底。 */
    data class Session(val baseUrl: String, val cookie: String)

    fun sessions(): List<Session> {
        val result = mutableListOf<Session>()
        val gateway = gatewayCookie()
        if (gateway.isNotBlank()) result += Session(CampusWebVpn.JWXT_BASE, gateway)
        val direct = directCookie()
        if (direct.isNotBlank()) result += Session(HuebProfile.profile.jwxtBaseUrl, direct)
        return result
    }

    /** 优先使用最近登录的业务网关会话；没有再回退校园网直连。 */
    fun apiBaseUrl(): String =
        if (gatewayCookie().contains("JSESSIONID")) CampusWebVpn.JWXT_BASE
        else HuebProfile.profile.jwxtBaseUrl

    fun cookie(): String =
        if (apiBaseUrl() == CampusWebVpn.JWXT_BASE) gatewayCookie() else directCookie()

    fun isLoggedIn(): Boolean =
        directCookie().contains("JSESSIONID") ||
            gatewayCookie().contains("JSESSIONID") ||
            hasPortalSession()

    fun logout() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }
}
