package com.jmdx.campus.data.webvpn

/**
 * 学校校外访问通道的地址映射。
 *
 * 河北经贸有两条校外通道，别混：
 * 1. 图书 WebVPN：webvpn.hueb.edu.cn —— 只能看图书馆数据库。
 * 2. 深信服业务网关：vpn.hueb.edu.cn + *.vpn.hueb.edu.cn:8118 —— 教务、个人门户（一网通办）都走这条。
 *
 * 业务网关是 aTrust，必须先在门户 vpn.hueb.edu.cn 建立会话，然后才允许访问
 * 各业务子站（jwxt-hueb-edu-cn-s / ehall-hueb-edu-cn-s ...）。直接打开子站会被
 * 302 到 vpn.hueb.edu.cn/portal/shortcut.html?dest=#!/login。
 */
object CampusWebVpn {

    /** 图书 WebVPN 门户。 */
    const val HOME = "https://webvpn.hueb.edu.cn/"

    /** 业务系统（教务、个人门户等）的校外 VPN 门户（aTrust）。 */
    const val BUSINESS_HOME = "https://vpn.hueb.edu.cn/"

    /**
     * 教务系统在深信服业务网关中的入口。
     * 原始 jwxt.hueb.edu.cn 在这里映射为 jwxt-hueb-edu-cn-s.vpn.hueb.edu.cn:8118。
     */
    const val JWXT_BASE = "https://jwxt-hueb-edu-cn-s.vpn.hueb.edu.cn:8118"

    /**
     * 个人门户（一网通办）在业务网关中的入口。
     * 校外不连校园网也能打开，是教务、成绩、待办等业务的统一入口。
     */
    const val EAHALL_BASE = "https://ehall-hueb-edu-cn-s.vpn.hueb.edu.cn:8118"
    const val EAHALL_HOME = "$EAHALL_BASE/xs/index.html#/"

    /** 校园网内直连入口（不经过 aTrust 网关）。 */
    const val EAHALL_DIRECT_HOME = "https://ehall.hueb.edu.cn/xs/index.html#/"
    const val JWXT_DIRECT_BASE = "https://jwxt.hueb.edu.cn"
    const val JWXT_DIRECT_LOGIN_URL = "http://jwxt.hueb.edu.cn/sso/jziotlogin"

    /**
     * 一卡通在业务网关中的入口。
     * 只有走网关，才和「个人门户」共用同一个 aTrust 会话和同一个 CAS 镜像
     * (cas-443.webvpn.hueb.edu.cn)，CASTGC 才能复用；直连 card.hueb.edu.cn 会走
     * cas.hueb.edu.cn，两套 TGT 互斥，登录一个就踢掉另一个。
     */
    const val CARD_BASE = "https://card-hueb-edu-cn-s.vpn.hueb.edu.cn:8118"
    const val CARD_HOME = "$CARD_BASE/homeJrxyCas/openHomePage"

    /** 门户/业务网关的登录态 Cookie 名，任一命中即视为校外会话已建立。 */
    val PORTAL_COOKIE_NAMES = listOf(
        "sdp_user_token",
        "_webvpn_key",
        "MOD_AUTH_CAS",
        "WISCPSID",
        "JSESSIONID"
    )

    fun isJwxt(url: String): Boolean =
        url.startsWith("https://jwxt.hueb.edu.cn") ||
            url.startsWith("http://jwxt.hueb.edu.cn")

    fun mapJwxt(url: String): String = url
        .replace("https://jwxt.hueb.edu.cn", JWXT_BASE)
        .replace("http://jwxt.hueb.edu.cn", JWXT_BASE)

    fun isEhall(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("ehall-hueb-edu-cn-s.vpn.hueb.edu.cn") ||
            lower.startsWith("https://ehall.hueb.edu.cn") ||
            lower.startsWith("http://ehall.hueb.edu.cn")
    }

    fun mapEhall(url: String): String = url
        .replace("https://ehall.hueb.edu.cn", EAHALL_BASE)
        .replace("http://ehall.hueb.edu.cn", EAHALL_BASE)

    fun isCard(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("card.hueb.edu.cn") ||
            lower.contains("card-hueb-edu-cn")
    }

    fun mapCard(url: String): String = url
        .replace("https://card.hueb.edu.cn", CARD_BASE)
        .replace("http://card.hueb.edu.cn", CARD_BASE)

    fun isWebVpn(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("https://webvpn.hueb.edu.cn") ||
            lower.contains(".webvpn.hueb.edu.cn") ||
            lower.startsWith("https://vpn.hueb.edu.cn") ||
            lower.contains(".vpn.hueb.edu.cn")
    }
}
