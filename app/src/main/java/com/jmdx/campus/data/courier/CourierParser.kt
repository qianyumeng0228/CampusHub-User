package com.jmdx.campus.data.courier

import java.util.Locale

/**
 * 本地取件信息识别：只做正则 + 关键词，不把短信/通知原文上传。
 *
 * 支持官方短信、App 推送、手动粘贴三种输入。识别不到就不入库，
 * 绝不生成“看起来像取件码”的假数据。
 */
object CourierParser {

    data class Parsed(
        val platform: CourierPlatform?,
        val code: String = "",
        val mailNo: String = "",
        val station: String = "",
        val company: String = "",
        val title: String = "",
        val raw: String = ""
    )

    private val codePatterns = listOf(
        Regex("(?:凭|取件码|取货码|提货码|取件密码|开柜码|自提码|领取码|身份码)\\s*[「『“\"']?\\s*([0-9A-Za-z]{2,8}(?:-[0-9A-Za-z]{2,8}){1,2})\\s*[」』”\"']?(?![0-9A-Za-z])"),
        Regex("(?:取件码|取货码|提货码|取件密码|开柜码|自提码|领取码|身份码)(?:为|是|：|:)?\\s*([0-9A-Za-z][0-9A-Za-z\\-]{2,14})(?![0-9A-Za-z])"),
        Regex("([0-9]{1,4}-[0-9]{1,4}-[0-9]{2,6})"),
        Regex("(?:凭|密码)(?:为|是|：|:)?\\s*([0-9]{4,8})(?![0-9])"),
        Regex("(?:柜|格口|箱)(?:号|为|是|：|:)?\\s*([0-9]{3,8})(?![0-9])")
    )

    private val stationPatterns = listOf(
        Regex("(?:已到|到达|已至|存放至|放至|放置于|存入|已送达|已放入)\\s*([^\\s，,。；;]{2,30})"),
        Regex("(?:到|至|在|前往|请到)\\s*([^，,。；;\\s]{2,40}?)(?:取件|自取|领取|取货)"),
        Regex("([\\u4e00-\\u9fa5A-Za-z0-9]{2,20}(?:驿站|快递柜|自提点|快递超市|便利店|服务站|代收点|丰巢|近邻宝))"),
        Regex("【([^】]{0,24}(?:妈妈驿站|兔喜|德邦)[^】]{0,24})】")
    )

    private val shelfPattern = Regex("([0-9]{1,3}号柜[A-Za-z0-9]{1,6})")

    private val prefixMail = listOf(
        Regex("\\b(SF\\d{10,16})\\b", RegexOption.IGNORE_CASE) to "顺丰速运",
        Regex("\\b(JDV?[A-Z0-9]{9,16})\\b", RegexOption.IGNORE_CASE) to "京东物流",
        Regex("\\b(DP\\d{10,16})\\b", RegexOption.IGNORE_CASE) to "德邦快递"
    )

    private val companyWords = listOf(
        "顺丰" to "顺丰速运",
        "京东" to "京东物流",
        "丰巢" to "丰巢",
        "菜鸟" to "菜鸟驿站",
        "近邻宝" to "近邻宝",
        "多多" to "多多驿站",
        "拼多多" to "拼多多",
        "德邦" to "德邦快递",
        "妈妈驿站" to "妈妈驿站",
        "兔喜" to "兔喜驿站",
        "中通" to "中通快递",
        "圆通" to "圆通速递",
        "韵达" to "韵达快递",
        "申通" to "申通快递",
        "极兔" to "极兔速递",
        "邮政" to "中国邮政",
        "EMS" to "EMS"
    )

    private val noise = Regex("如遇|请联系|联系|客服|热线|投诉|咨询|致电|电话|短信|退订|回复|截图|截屏|问题|请勿|注意|温馨|谢谢|官方|营业时间|工作时间|全天|凭码|凭取件")

    fun parseSms(address: String, body: String, date: Long): CourierParcel? {
        val parsed = parse(body)
        return toParcel(parsed, "短信 ${maskAddress(address)}", date)
    }

    fun parseNotification(packageName: String, title: String, text: String, date: Long): CourierParcel? {
        val merged = listOf(title, text).filter { it.isNotBlank() }.joinToString("\n")
        val guessed = platformOfPackage(packageName)
        val parsed = parse(merged)
        val withPlatform = if (parsed.platform == null && guessed != null) {
            parsed.copy(platform = guessed)
        } else {
            parsed
        }
        val parcel = toParcel(withPlatform, "通知 ${appName(packageName)}", date) ?: return null
        return parcel.copy(title = parcel.title.ifBlank { title.trim().take(40) })
    }

    fun parseManual(text: String, platform: CourierPlatform? = null): CourierParcel? {
        val parsed = parse(text)
        val withPlatform = if (platform != null) parsed.copy(platform = platform) else parsed
        if (withPlatform.platform == null) return null
        return toParcel(withPlatform, "手动录入", System.currentTimeMillis())
    }

    fun parse(input: String): Parsed {
        val raw = input.replace("\r", "").trim()
        if (raw.isBlank()) return Parsed(platform = null, raw = raw)
        val text = normalize(raw)

        var mailNo = ""
        var company = ""
        for ((rx, name) in prefixMail) {
            val hit = rx.find(text)?.groupValues?.getOrNull(1).orEmpty()
            if (hit.isNotBlank()) {
                mailNo = hit.uppercase(Locale.ROOT)
                company = name
                break
            }
        }

        for ((word, name) in companyWords) {
            if (text.contains(word, ignoreCase = true)) {
                if (company.isBlank()) company = name
                break
            }
        }

        var code = ""
        for (rx in codePatterns) {
            val hit = rx.find(text)?.groupValues?.getOrNull(1).orEmpty()
                .trim()
                .trimStart(':', '：')
                .trimEnd('。', '，', ',', '；', ';')
            if (hit.isNotBlank() && !isNoiseCode(hit) && hit.uppercase(Locale.ROOT) != mailNo) {
                code = hit
                break
            }
        }

        if (mailNo.isBlank()) {
            val candidate = Regex("\\b(\\d{12,20})\\b").find(text)?.groupValues?.getOrNull(1).orEmpty()
            if (candidate.isNotBlank() && !candidate.matches(Regex("^1[3-9]\\d{9}$"))) {
                mailNo = candidate
            }
        }

        var station = ""
        for (rx in stationPatterns) {
            val hit = rx.find(text)?.groupValues?.getOrNull(1).orEmpty()
                .trim()
                .trimEnd('。', '，', ',', '；', ';')
                .replace(Regex("^(?:您的|你的)?(?:包裹|快件|快递|订单)?(?:已经|已)?(?:到达|送到|存放至|放至|放置于|送达|存入|到了|到)\\s*"), "")
            if (hit.length in 2..30 && !noise.containsMatchIn(hit) && !hit.matches(Regex("驿站|快递柜|自提点|快递超市|便利店|代收点|柜|快递驿站|快递点|服务点"))) {
                station = hit
                break
            }
        }

        var title = titleOf(text)
        val shelf = shelfPattern.find(text)?.groupValues?.getOrNull(1).orEmpty()
        if (shelf.isNotBlank()) {
            if (station.contains(shelf)) {
                station = station.replace(shelf, "").trim().trimEnd('。', '，', ',', '；', ';').trim()
            }
            title = shelf
        }

        val platform = platformOfText(text) ?: platformOfCompany(company)
        return Parsed(
            platform = platform,
            code = code,
            mailNo = mailNo,
            station = station,
            company = company,
            title = title,
            raw = raw.take(600)
        )
    }

    fun platformOfPackage(packageName: String): CourierPlatform? = when {
        packageName.contains("taobao", true) || packageName.contains("cainiao", true) -> CourierPlatform.CAINIAO
        packageName.contains("jingdong", true) || packageName.contains("jd", true) -> CourierPlatform.JD
        packageName.contains("pinduoduo", true) || packageName.contains("yangkeduo", true) -> CourierPlatform.PDD
        packageName.contains("sfexpress", true) -> CourierPlatform.SF
        packageName.contains("fcbox", true) || packageName.contains("fengchao", true) -> CourierPlatform.FC
        packageName.contains("jinlinbao", true) || packageName.contains("jlb", true) -> CourierPlatform.JLB
        packageName.contains("deppon", true) -> CourierPlatform.DEPPON
        packageName.contains("mama", true) || packageName.contains("yto", true) -> CourierPlatform.MAMA
        packageName.contains("zto", true) || packageName.contains("tuxi", true) -> CourierPlatform.TUEXI
        else -> null
    }

    private fun platformOfText(text: String): CourierPlatform? = when {
        text.contains("丰巢") -> CourierPlatform.FC
        text.contains("近邻宝") -> CourierPlatform.JLB
        text.contains("多多") || text.contains("拼多多") -> CourierPlatform.PDD
        text.contains("菜鸟") -> CourierPlatform.CAINIAO
        text.contains("妈妈驿站") -> CourierPlatform.MAMA
        text.contains("兔喜") -> CourierPlatform.TUEXI
        text.contains("京东") -> CourierPlatform.JD
        text.contains("顺丰") -> CourierPlatform.SF
        text.contains("德邦") -> CourierPlatform.DEPPON
        text.contains("圆通") -> CourierPlatform.MAMA
        text.contains("中通") -> CourierPlatform.TUEXI
        text.contains("驿站") -> CourierPlatform.CAINIAO
        else -> null
    }

    private fun platformOfCompany(company: String): CourierPlatform? = when (company) {
        "顺丰速运" -> CourierPlatform.SF
        "京东物流" -> CourierPlatform.JD
        "丰巢" -> CourierPlatform.FC
        "菜鸟驿站" -> CourierPlatform.CAINIAO
        "近邻宝" -> CourierPlatform.JLB
        "多多驿站", "拼多多" -> CourierPlatform.PDD
        "德邦快递" -> CourierPlatform.DEPPON
        "妈妈驿站" -> CourierPlatform.MAMA
        "兔喜驿站" -> CourierPlatform.TUEXI
        "中通快递" -> CourierPlatform.TUEXI
        "圆通速递" -> CourierPlatform.MAMA
        else -> null
    }

    private fun toParcel(parsed: Parsed, source: String, date: Long): CourierParcel? {
        val platform = parsed.platform ?: return null
        if (parsed.code.isBlank() && parsed.mailNo.isBlank()) return null
        val keyPart = parsed.orderIdOrMailOrCode()
        return CourierParcel(
            id = "${platform.key}:$keyPart",
            platform = platform,
            code = parsed.code,
            mailNo = parsed.mailNo,
            station = parsed.station,
            company = parsed.company,
            title = parsed.title,
            status = if (parsed.code.isNotBlank()) ParcelStatus.AWAITING else ParcelStatus.TRANSIT,
            source = source,
            arrivedAt = if (parsed.code.isNotBlank()) date else 0L,
            updatedAt = System.currentTimeMillis(),
            raw = parsed.raw,
            carrierCode = platform.enterpriseCarrier,
            stationType = platform.key
        )
    }

    private fun Parsed.orderIdOrMailOrCode(): String =
        mailNo.ifBlank { code.ifBlank { "m${raw.hashCode().toUInt().toString(16)}" } }

    private fun titleOf(text: String): String {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        return firstLine.take(48)
    }

    private fun normalize(s: String): String {
        val out = StringBuilder(s.length)
        for (ch in s) {
            val v = ch.code
            when {
                v in 0xFF01..0xFF5E -> out.append((v - 0xFEE0).toChar())
                ch == '—' || ch == '–' -> out.append('-')
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    private fun isNoiseCode(code: String): Boolean {
        if (code.length < 3) return true
        if (code.matches(Regex("^1[3-9]\\d{9}$"))) return true
        if (code.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) return true
        if (code.matches(Regex("^\\d{1,2}:\\d{2}$"))) return true
        return false
    }

    private fun maskAddress(address: String): String {
        if (address.length <= 6) return "官方短信"
        return address.take(4) + "****" + address.takeLast(2)
    }

    private fun appName(pkg: String): String = when {
        pkg.contains("taobao", true) -> "淘宝"
        pkg.contains("cainiao", true) -> "菜鸟"
        pkg.contains("jingdong", true) -> "京东"
        pkg.contains("pinduoduo", true) -> "拼多多"
        pkg.contains("sfexpress", true) -> "顺丰"
        pkg.contains("fcbox", true) -> "丰巢"
        pkg.contains("jinlinbao", true) -> "近邻宝"
        pkg.contains("deppon", true) -> "德邦"
        pkg.contains("mama", true) || pkg.contains("yto", true) -> "妈妈驿站"
        pkg.contains("zto", true) || pkg.contains("tuxi", true) -> "兔喜"
        else -> pkg.substringAfterLast('.').take(12)
    }
}
