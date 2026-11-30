package com.jmdx.campus.data.courier

import java.util.UUID

/**
 * 校园快递聚合的九个入口。
 *
 * 取件码是快递公司/驿站的正式数据；没有接口的平台不做假数据，
 * 只从官方短信、系统通知、无障碍读屏或官方 App 页面里识别。
 */
enum class CourierPlatform(
    val key: String,
    val title: String,
    val short: String,
    val brand: Long,
    val subtitle: String,
    val loginUrl: String? = null,
    val loginTitle: String = "",
    val harvestUrl: String? = null,
    val packageNames: List<String> = emptyList()
) {
    CAINIAO(
        key = "cainiao",
        title = "菜鸟驿站",
        short = "菜鸟",
        brand = 0xFF2F80ED,
        subtitle = "淘宝身份码取件 · 菜鸟身份码可能不识别",
        loginUrl = "https://login.taobao.com/member/login.jhtml",
        loginTitle = "登录淘宝",
        packageNames = listOf("com.taobao.taobao", "com.cainiao.wireless")
    ),
    JD(
        key = "jd",
        title = "京东快递",
        short = "京东",
        brand = 0xFFE1251B,
        subtitle = "京东身份码 + 订单页取件码",
        loginUrl = "https://plogin.m.jd.com/login/login?appid=0&returnurl=https%3A%2F%2Fhome.m.jd.com%2FmyJd%2Fnewhome.action",
        loginTitle = "登录京东",
        harvestUrl = "https://my.m.jd.com/index.html?sceneval=2",
        packageNames = listOf("com.jingdong.app.mall")
    ),
    PDD(
        key = "pdd",
        title = "多多驿站",
        short = "多多",
        brand = 0xFFE02E24,
        subtitle = "官方身份码 + 待取包裹 · 同源代理",
        loginUrl = "https://m.pinduoduo.net/login.html",
        loginTitle = "登录拼多多",
        harvestUrl = "https://m.pinduoduo.net/mdkd/package?tab=ID_CODE",
        packageNames = listOf("com.xunmeng.pinduoduo")
    ),
    SF(
        key = "sf",
        title = "顺丰快递",
        short = "顺丰",
        brand = 0xFF111111,
        subtitle = "小程序 suuid · 运单/路由/取件码",
        packageNames = listOf("com.sfexpress.sfexpress", "com.sfexpress.sfexpress.android")
    ),
    FC(
        key = "fc",
        title = "丰巢",
        short = "丰巢",
        brand = 0xFFF5C400,
        subtitle = "小程序 JWT · 待取/订单查询",
        packageNames = listOf("com.fcbox.hiveconsumer")
    ),
    JLB(
        key = "jlb",
        title = "近邻宝",
        short = "近邻宝",
        brand = 0xFFF5A623,
        subtitle = "微信小程序取件 · sessionId 同步/开箱",
        packageNames = listOf("com.jinlinbao.user", "com.jinlinbao.app", "com.jinlinbao")
    ),
    DEPPON(
        key = "deppon",
        title = "德邦快递",
        short = "德邦",
        brand = 0xFF0072BC,
        subtitle = "德邦推送/短信 · 取件码",
        packageNames = listOf("com.deppon.app", "com.deppon.crm.app")
    ),
    MAMA(
        key = "mama",
        title = "妈妈驿站",
        short = "妈妈",
        brand = 0xFFFF6B00,
        subtitle = "圆通妈妈驿站 · 短信/通知识别",
        packageNames = listOf("com.yto.mama", "com.yto.mama.app")
    ),
    TUEXI(
        key = "tuxi",
        title = "兔喜驿站",
        short = "兔喜",
        brand = 0xFF00A650,
        subtitle = "中通兔喜 · 短信/通知识别",
        packageNames = listOf("com.zto.tuxi", "com.zto.tuxi.app")
    );

    /** 快递100/快递鸟的快递公司编码；空串表示不要拿去查企业接口。 */
    val enterpriseCarrier: String
        get() = when (this) {
            CAINIAO -> "danniao"
            JD -> "jd"
            PDD -> ""
            SF -> "shunfeng"
            FC -> ""
            JLB -> ""
            DEPPON -> "debangkuaidi"
            MAMA -> "yuantong"
            TUEXI -> "zhongtong"
        }

    /** 支持短信/通知/无障碍/手动录入，不代表有公开个人接口。 */
    val hasApi: Boolean
        get() = this == CAINIAO || this == JD || this == PDD || this == SF || this == FC || this == JLB

    companion object {
        fun fromKey(key: String?): CourierPlatform? =
            entries.firstOrNull { it.key == key }
    }
}

enum class ParcelStatus {
    AWAITING,
    TRANSIT,
    PICKED
}

data class CourierParcel(
    val id: String = UUID.randomUUID().toString(),
    val platform: CourierPlatform,
    val code: String = "",
    val mailNo: String = "",
    val station: String = "",
    val address: String = "",
    val title: String = "",
    val company: String = "",
    val status: ParcelStatus = ParcelStatus.AWAITING,
    val source: String = "",
    val orderId: String = "",
    val arrivedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val raw: String = "",
    // 统一模型：企业接口/无障碍会把它们补齐
    val carrierCode: String = "",
    val stationType: String = "",
    val expireAt: Long = 0L,
    // 丰巢在柜信息：一键开柜需要
    val fcCabinet: String = "",
    val fcBoxId: String = "",
    val fcBoxGlobalRow: String = "",
    val fcPostId: String = "",
    val fcMobile: String = "",
    val fcAddress: String = "",
    val fcCompany: String = "",
    // 用户手动补充的信息；接口能识别时也会自动带入
    val content: String = "",
    val originCity: String = "",
    val destination: String = "",
    val phone: String = ""
) {
    val displayCode: String
        get() = code.ifBlank {
            when (status) {
                ParcelStatus.PICKED -> "已签收"
                ParcelStatus.TRANSIT -> "在途"
                ParcelStatus.AWAITING -> "暂无取件码"
            }
        }

    val place: String
        get() = station.ifBlank { address.ifBlank { "位置待确认" } }

    val brandDisplay: String
        get() = company.ifBlank { platform.title }

    val contentDisplay: String
        get() = content.ifBlank {
            // 旧数据没有单独的“快递内容”字段：柜号/货架号不能当物品名。
            if (title.contains("柜") || title.contains("架") || title.contains("层")) "" else title
        }

    val destinationDisplay: String
        get() = destination.ifBlank {
            val base = station.ifBlank { address }
            val cabinet = if (platform == CourierPlatform.JLB && title.isNotBlank()) title else ""
            listOf(base, cabinet).filter { it.isNotBlank() }.joinToString(" · ")
        }

    val originDisplay: String
        get() = originCity.ifBlank {
            // 顺丰运单详情里有发货城市；其他平台没有就留待用户补充。
            Regex("\"originateCityName\"\\s*:\\s*\"([^\"]+)\"")
                .find(raw)?.groupValues?.getOrNull(1).orEmpty()
        }

    val phoneNumber: String
        get() = phone.ifBlank { fcMobile }

    val phoneTail: String
        get() = phoneNumber.filter { it.isDigit() }.takeLast(4)
}

data class CourierIdentity(
    val platform: CourierPlatform,
    val code: String,
    val expiresAt: Long = 0L,
    val detail: String = "",
    val source: String = ""
) {
    val expired: Boolean
        get() = expiresAt > 0 && expiresAt <= System.currentTimeMillis()
}

data class CourierCounts(
    val awaiting: Int = 0,
    val transit: Int = 0,
    val picked: Int = 0
)

data class CourierSyncReport(
    val platform: CourierPlatform?,
    val added: Int = 0,
    val updated: Int = 0,
    val message: String = ""
)

class CourierAuthException(message: String) : Exception(message)
class CourierApiException(message: String) : Exception(message)
