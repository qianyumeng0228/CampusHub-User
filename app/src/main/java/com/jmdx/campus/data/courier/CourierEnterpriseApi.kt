package com.jmdx.campus.data.courier

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/**
 * 文档里的 B 端增强：快递100 / 快递鸟取件码查询。
 *
 * 这里不伪造接口，也不内置任何企业 key：
 * - 用户在 App 内填自己的企业账号；
 * - 只对“运单号 + 手机号”发起查询；
 * - 返回的取件码写入本机 SQLite；
 * - 没有配置 key 时直接拒绝，不会发网络请求。
 *
 * 注意：快递100/快递鸟的取件码服务通常要求先在企业后台开通、按单计费；
 * 本类只做单次查询，不实现服务端回调订阅。
 */
class CourierEnterpriseApi(context: Context) {

    private val store = CourierStore(context.applicationContext)

    fun configured(): Boolean = store.hasEnterprise()

    fun currentProvider(): EnterpriseProvider =
        EnterpriseProvider.fromKey(store.enterpriseProvider) ?: EnterpriseProvider.KUAIDI100

    fun query(
        platform: CourierPlatform,
        trackingNoInput: String,
        phoneInput: String,
        carrierInput: String = ""
    ): CourierSyncReport {
        if (!configured()) {
            throw CourierApiException("还没有配置企业接口；请先填快递100/快递鸟账号")
        }
        val carrier = carrierInput.trim().ifBlank { platform.enterpriseCarrier }
        if (carrier.isBlank()) throw CourierApiException("${platform.title}没有可用的企业接口编码")
        val trackingNo = trackingNoInput.trim()
        val phone = phoneInput.filter { it.isDigit() }
        if (trackingNo.length < 6) throw CourierApiException("运单号太短")
        if (phone.length != 11 || !phone.startsWith("1")) throw CourierApiException("手机号格式不对")

        return when (currentProvider()) {
            EnterpriseProvider.KUAIDI100 -> queryKuaidi100(platform, carrier, trackingNo, phone)
            EnterpriseProvider.KDNIAO -> queryKdniao(platform, carrier, trackingNo, phone)
        }
    }

    private fun queryKuaidi100(
        platform: CourierPlatform,
        carrier: String,
        trackingNo: String,
        phone: String
    ): CourierSyncReport {
        val key = store.enterpriseKey
        val secret = store.enterpriseSecret
        if (key.isBlank() || secret.isBlank()) {
            throw CourierApiException("快递100需要 key 和 secret")
        }
        val param = JSONObject().apply {
            put("kuaidicom", carrier)
            put("kuaidinum", trackingNo)
            put("receiverPhone", phone)
        }.toString()
        val t = System.currentTimeMillis().toString()
        val sign = md5Hex("$param$t$key$secret").uppercase(Locale.ROOT)
        val body = "method=pickupCodeQuery" +
            "&key=${enc(key)}" +
            "&sign=${enc(sign)}" +
            "&t=${enc(t)}" +
            "&param=${enc(param)}"
        val res = httpForm(KUAIDI100_URL, body)
        val json = runCatching { JSONObject(res.body) }.getOrElse {
            throw CourierApiException("快递100返回异常（HTTP ${res.status}）")
        }
        if (json.optInt("code", -1) != 200 || !json.optBoolean("success", true)) {
            throw CourierApiException(
                json.optString("message").ifBlank { "快递100查询失败（HTTP ${res.status}）" }
            )
        }
        val data = json.optJSONObject("data")
            ?: throw CourierApiException("快递100没有返回取件码数据")
        val code = data.optString("pickUpCode")
        if (code.isBlank()) throw CourierApiException("快递100没有返回取件码")
        val station = data.optString("pickUpStation").ifBlank { data.optString("pickUpAddress") }
        val address = data.optString("pickUpAddress")
        val company = data.optString("kuaidicom").ifBlank { platform.title }
        return save(
            platform = platform,
            code = code,
            mailNo = data.optString("kuaidinum").ifBlank { trackingNo },
            station = station,
            address = address,
            company = company,
            source = "快递100",
            carrier = carrier,
            statusDesc = data.optString("statusDesc")
        )
    }

    private fun queryKdniao(
        platform: CourierPlatform,
        carrier: String,
        trackingNo: String,
        phone: String
    ): CourierSyncReport {
        val appKey = store.enterpriseKey
        val businessId = store.enterpriseCustomer
        if (appKey.isBlank() || businessId.isBlank()) {
            throw CourierApiException("快递鸟需要 EBusinessID 和 AppKey")
        }
        val requestData = JSONObject().apply {
            put("LogisticCode", trackingNo)
            put("ShipperCode", carrier.uppercase(Locale.ROOT))
            put("ReceiverPhone", phone)
        }.toString()
        val dataSign = Base64.encodeToString(
            md5Hex(requestData + appKey).toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )
        val body = "RequestData=${enc(requestData)}" +
            "&EBusinessID=${enc(businessId)}" +
            "&RequestType=6020" +
            "&DataSign=${enc(dataSign)}" +
            "&DataType=2"
        val res = httpForm(KDNIAO_URL, body)
        val json = runCatching { JSONObject(res.body) }.getOrElse {
            throw CourierApiException("快递鸟返回异常（HTTP ${res.status}）")
        }
        if (!json.optBoolean("Success", false)) {
            throw CourierApiException(
                json.optString("Reason").ifBlank { "快递鸟查询失败（HTTP ${res.status}）" }
            )
        }
        val code = json.optString("PickUpCode")
        if (code.isBlank()) throw CourierApiException("快递鸟没有返回取件码")
        return save(
            platform = platform,
            code = code,
            mailNo = json.optString("LogisticCode").ifBlank { trackingNo },
            station = json.optString("PickUpStation").ifBlank { json.optString("PickUpAddress") },
            address = json.optString("PickUpAddress"),
            company = json.optString("ShipperCode").ifBlank { platform.title },
            source = "快递鸟",
            carrier = carrier,
            statusDesc = ""
        )
    }

    private fun save(
        platform: CourierPlatform,
        code: String,
        mailNo: String,
        station: String,
        address: String,
        company: String,
        source: String,
        carrier: String,
        statusDesc: String
    ): CourierSyncReport {
        val parcel = CourierParcel(
            id = "${platform.key}:b2b:${mailNo.ifBlank { code }}",
            platform = platform,
            code = code,
            mailNo = mailNo,
            station = station,
            address = address,
            title = "企业接口查询",
            company = company,
            status = ParcelStatus.AWAITING,
            source = source,
            arrivedAt = System.currentTimeMillis(),
            raw = statusDesc,
            carrierCode = carrier,
            stationType = platform.key
        )
        val added = store.upsert(parcel)
        return CourierSyncReport(
            platform = platform,
            added = if (added) 1 else 0,
            updated = if (added) 0 else 1,
            message = "$source 已返回取件码"
        )
    }

    private data class HttpResult(val status: Int, val body: String)

    private fun httpForm(url: String, body: String): HttpResult {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = conn.responseCode
        val stream: InputStream = if (status in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { input ->
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
        }.orEmpty()
        conn.disconnect()
        return HttpResult(status, text)
    }

    private fun md5Hex(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private const val KUAIDI100_URL = "https://api.kuaidi100.com/pickupCode/query"
        private const val KDNIAO_URL = "https://api.kdniao.com/Ebusiness/EbusinessOrderHandle.aspx"
    }
}

enum class EnterpriseProvider(val key: String, val title: String, val subtitle: String) {
    KUAIDI100("kuaidi100", "快递100", "key + secret · 按单计费"),
    KDNIAO("kdniao", "快递鸟", "EBusinessID + AppKey · 按单计费");

    companion object {
        fun fromKey(key: String?): EnterpriseProvider? = entries.firstOrNull { it.key == key }
    }
}
