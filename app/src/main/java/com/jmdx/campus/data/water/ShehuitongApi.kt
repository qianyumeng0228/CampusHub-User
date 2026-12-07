package com.jmdx.campus.data.water

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 社慧通校园（安徽康能尔）客户端。
 *
 * 接口来自「社慧通校园」Android 客户端 com.shehuitong.campus v1.0.5，
 * 服务端 https://puwise.com/applet.api，Cookie 鉴权，无签名。
 * 手机号和 Cookie 只保存在本机，不经过任何中转服务器。
 */
class WaterApiException(val code: Int, message: String) : Exception(message)

class WaterAuthException(message: String) : Exception(message)

data class WaterPurse(
    val serial: String,
    val siteId: Int,
    val siteName: String,
    val name: String,
    val balance: Double,
    val subsidy: Double,
    val cardNum: String,
    val haveCard: Boolean
)

data class WaterOrder(
    val tradeNum: String,
    val createDate: String,
    val posName: String,
    val tradeType: String,
    val tradeMedium: String,
    val tradeAmount: Double,
    val state: String,
    val tradeStatus: String
)

data class WaterQuoteOption(
    val num: Int,
    val name: String,
    val desc: String,
    val price: Double,
    val enabled: Boolean
)

data class WaterTrade(
    val posName: String,
    val posNum: Int,
    val purse: WaterPurse?,
    val options: List<WaterQuoteOption>,
    val fixed: Boolean,
    val amount: Double,
    val posType: Int,
    val subTradeUsable: Boolean
)

data class WaterPayResult(
    val purseSerial: String,
    val tradeNum: String
)

data class WaterLogin(
    val purseSerial: String,
    val siteName: String,
    val needScan: Boolean
)

data class WaterHome(
    val purse: WaterPurse,
    val purses: List<WaterPurse>,
    val userName: String
)

class ShehuitongApi(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hasSession(): Boolean = !cookie().isNullOrBlank() && purseSerial().isNotBlank()

    fun logout() {
        prefs.edit().clear().apply()
    }

    private fun cookie(): String? = prefs.getString(KEY_COOKIE, null)

    private fun purseSerial(): String = prefs.getString(KEY_PURSE_SERIAL, "").orEmpty()

    private fun saveCookies(headers: List<String>) {
        if (headers.isEmpty()) return
        val pairs = linkedMapOf<String, String>()
        cookie()?.split(";")?.forEach { part ->
            val name = part.substringBefore("=").trim()
            val value = part.substringAfter("=", "").trim()
            if (name.isNotEmpty()) pairs[name] = value
        }
        headers.forEach { raw ->
            val first = raw.substringBefore(";").trim()
            val name = first.substringBefore("=").trim()
            val value = first.substringAfter("=", "").trim()
            if (name.isEmpty()) return@forEach
            if (value.isEmpty() || value.equals("deleted", ignoreCase = true)) {
                pairs.remove(name)
            } else {
                pairs[name] = value
            }
        }
        prefs.edit()
            .putString(KEY_COOKIE, pairs.entries.joinToString("; ") { "${it.key}=${it.value}" })
            .apply()
    }

    private fun savePurseSerial(serial: String) {
        prefs.edit().putString(KEY_PURSE_SERIAL, serial).apply()
    }

    suspend fun sendSmsCode(phone: String): String = withContext(Dispatchers.IO) {
        val json = request("POST", "/app/smscode", mapOf("Phone" to phone), JSONObject())
        json.optString("msg", "验证码已发送")
    }

    suspend fun login(phone: String, code: String): WaterLogin = withContext(Dispatchers.IO) {
        val json = request(
            "POST",
            "/app/login",
            mapOf("Phone" to phone, "Code" to code),
            JSONObject()
        )
        val data = json.optJSONObject("data") ?: JSONObject()
        val home = data.optJSONObject("Home")
        val serial = data.optString("PurseSerial", "").ifBlank {
            home?.optJSONObject("Purse")?.optString("Serial", "").orEmpty()
        }
        if (serial.isBlank()) {
            if (data.optBoolean("NeedScan", false)) {
                throw WaterApiException(
                    2,
                    "这个手机号还没开通钱包，请先用支付宝扫宿舍设备二维码注册"
                )
            }
            throw WaterApiException(1, "登录成功但没有拿到钱包号，请先在官方小程序完成注册")
        }
        savePurseSerial(serial)
        val purse = parsePurse(home?.optJSONObject("Purse"), 0)
        WaterLogin(
            purseSerial = serial,
            siteName = purse?.siteName.orEmpty(),
            needScan = false
        )
    }

    suspend fun getHome(purseSerial: String = purseSerial()): WaterHome = withContext(Dispatchers.IO) {
        if (purseSerial.isBlank()) throw WaterAuthException("还没有钱包号，请先登录")
        val json = request("GET", "/portal/purse/$purseSerial.wise", null, null)
        val data = json.optJSONObject("data") ?: JSONObject()
        val current = parsePurse(data.optJSONObject("Purse"), 0)
            ?: throw WaterApiException(1, "服务端没有返回钱包数据")
        val list = mutableListOf<WaterPurse>()
        data.optJSONArray("PurseList")?.let { array ->
            for (i in 0 until array.length()) {
                parsePurse(array.optJSONObject(i), 0)?.let(list::add)
            }
        }
        if (list.isEmpty()) list.add(current)
        WaterHome(
            purse = current,
            purses = list,
            userName = data.optJSONObject("User")?.optString("Name", "").orEmpty()
        )
    }

    suspend fun listOrders(view: String = "payMove"): List<WaterOrder> =
        withContext(Dispatchers.IO) {
            val serial = purseSerial()
            if (serial.isBlank()) throw WaterAuthException("还没有钱包号，请先登录")
            val json = request(
                "GET",
                "/portal/purse/$serial.wise/move",
                mapOf("view" to view),
                null
            )
            parseMoveList(json.opt("data"))
        }

    suspend fun scan(index: String): Unit = withContext(Dispatchers.IO) {
        request("POST", "/portal/using", mapOf("index" to index), JSONObject())
        Unit
    }

    suspend fun getTradePage(): WaterTrade = withContext(Dispatchers.IO) {
        val json = request("GET", "/portal/trade", null, null)
        val data = json.optJSONObject("data") ?: JSONObject()
        val portal = data.optJSONObject("Portal") ?: JSONObject()
        val quote = data.optJSONObject("Quote") ?: JSONObject()
        val options = mutableListOf<WaterQuoteOption>()
        quote.optJSONArray("QuoteOption")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                options.add(
                    WaterQuoteOption(
                        num = item.optInt("Num", i + 1),
                        name = item.optString("Name", ""),
                        desc = item.optString("Desc", ""),
                        price = item.optDouble("Quote", 0.0),
                        enabled = item.optBoolean("Enabled", true)
                    )
                )
            }
        }
        WaterTrade(
            posName = portal.optString("PosName", ""),
            posNum = portal.optInt("PosNum", 0),
            purse = parsePurse(data.optJSONObject("Purse"), 0),
            options = options,
            fixed = data.optBoolean("Fixed", false),
            amount = data.optDouble("Amount", 0.0),
            posType = quote.optInt("PosType", 0),
            subTradeUsable = data.optBoolean("SubTradeUsable", true)
        )
    }

    /**
     * 下单并支付。mode=0 用钱包余额，mode=1 走支付宝（本 App 只做余额）。
     * 返回的 serial/tradeNum 用于验单和启动设备。
     */
    suspend fun payTrade(trade: WaterTrade, quoteNum: Int = 0, mode: Int = 0): WaterPayResult =
        withContext(Dispatchers.IO) {
            val query = linkedMapOf(
                "mode" to mode.toString(),
                "userCouponID" to "",
                "token" to ""
            )
            if (!trade.fixed) query["quote"] = quoteNum.toString()
            val path = if (trade.fixed) "/portal/trade" else "/portal/quote"
            val json = request("POST", path, query, JSONObject())
            val data = json.optJSONObject("data") ?: JSONObject()
            val serial = data.optString("PurseSerial", purseSerial())
            val tradeNum = data.optString("TradeNum", "")
            if (tradeNum.isBlank()) {
                throw WaterApiException(1, json.optString("msg", "下单失败，没有拿到订单号"))
            }
            WaterPayResult(serial, tradeNum)
        }

    suspend fun verifyAndStart(result: WaterPayResult, fixed: Boolean): Unit =
        withContext(Dispatchers.IO) {
            // 验单：确认支付状态已落库；即使详情字段不完整，也以接口 code=0 为准。
            request(
                "GET",
                "/portal/${result.purseSerial}.wise/purseMove/${result.tradeNum}.wise",
                null,
                null
            )
            if (!fixed) {
                request(
                    "POST",
                    "/portal/start",
                    null,
                    JSONObject().put("serial", result.purseSerial).put("tradeNum", result.tradeNum)
                )
            }
            Unit
        }

    suspend fun bindCard(cardNum: String): WaterHome = withContext(Dispatchers.IO) {
        val serial = purseSerial()
        if (serial.isBlank()) throw WaterAuthException("还没有钱包号，请先登录")
        request(
            "POST",
            "/portal/purse/$serial.wise/binding",
            mapOf("cardNum" to cardNum.trim()),
            JSONObject()
        )
        getHome(serial)
    }

    private fun parsePurse(json: JSONObject?, fallbackSiteId: Int): WaterPurse? {
        if (json == null) return null
        val serial = json.optString("Serial", "")
        if (serial.isBlank()) return null
        return WaterPurse(
            serial = serial,
            siteId = json.optInt("SiteID", fallbackSiteId),
            siteName = json.optString("SiteSimpleName", json.optString("SiteName", "")),
            name = json.optString("Name", ""),
            balance = json.optDouble("Balance", 0.0),
            subsidy = json.optDouble("Subsidy", 0.0),
            cardNum = json.optString("CardNum", ""),
            haveCard = json.optBoolean("HaveCard", false)
        )
    }

    /** 兼容 data 直接是数组、或包在 List/Records 等字段里的返回。 */
    private fun parseMoveList(data: Any?): List<WaterOrder> {
        val array = when (data) {
            is JSONArray -> data
            is JSONObject -> firstArray(
                data,
                "List", "list", "Rows", "rows", "Items", "items",
                "Moves", "moves", "Records", "records", "Data", "data"
            )
            else -> null
        } ?: return emptyList()

        return buildList {
            for (i in 0 until array.length()) {
                val raw = array.optJSONObject(i) ?: continue
                val move = raw.optJSONObject("Move") ?: raw
                val tradeNum = move.optString("TradeNum", move.optString("Serial", ""))
                val posName = move.optString(
                    "PosName",
                    move.optJSONObject("Pos")?.optString("Name", "").orEmpty()
                )
                val amount = firstDouble(move, "TradeAmount", "ActualPay", "Amount", "PayAmount")
                val createDate = move.optString(
                    "CreateDate",
                    move.optString("CreateTime", move.optString("TradeDate", ""))
                )
                val state = firstText(move, "State", "StateName")
                val tradeStatus = firstText(move, "TradeStatus", "Status")
                add(
                    WaterOrder(
                        tradeNum = tradeNum,
                        createDate = createDate,
                        posName = posName,
                        tradeType = move.optString("TradeType", ""),
                        tradeMedium = move.optString("TradeMedium", ""),
                        tradeAmount = amount,
                        state = state,
                        tradeStatus = tradeStatus
                    )
                )
            }
        }
    }

    private fun firstArray(json: JSONObject, vararg keys: String): JSONArray? {
        for (key in keys) {
            json.optJSONArray(key)?.let { return it }
        }
        return null
    }

    private fun firstDouble(json: JSONObject, vararg keys: String): Double {
        for (key in keys) {
            if (json.has(key) && !json.isNull(key)) return json.optDouble(key, 0.0)
        }
        return 0.0
    }

    private fun firstText(json: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = json.opt(key)
            when (value) {
                is JSONObject -> {
                    val name = value.optString("Name", "")
                    if (name.isNotBlank()) return name
                }
                is String -> if (value.isNotBlank()) return value
                is Number -> return value.toString()
            }
        }
        return ""
    }

    private suspend fun request(
        method: String,
        path: String,
        query: Map<String, String>?,
        body: JSONObject?
    ): JSONObject = withContext(Dispatchers.IO) {
        val url = buildString {
            append(BASE)
            append(path)
            if (!query.isNullOrEmpty()) {
                append("?")
                append(
                    query.entries.joinToString("&") { (k, v) ->
                        "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
                    }
                )
            }
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("Accept-Language", "zh-CN")
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 15; Phone) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Version/4.0 Chrome/126.0 Mobile Safari/537.36"
            )
            setRequestProperty("Origin", "https://puwise.com")
            setRequestProperty("Referer", "https://puwise.com/")
            cookie()?.takeIf { it.isNotBlank() }?.let { setRequestProperty("Cookie", it) }
        }
        try {
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json;charset=UTF-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val setCookies = conn.headerFields.entries
                .filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }
                .flatMap { it.value.orEmpty() }
            if (setCookies.isNotEmpty()) saveCookies(setCookies)

            val status = conn.responseCode
            if (status == 401 || status == 403) {
                logout()
                throw WaterAuthException("社慧通校园登录已失效，请重新用短信验证码登录")
            }
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse {
                throw WaterApiException(status, "服务器返回了无法解析的数据（HTTP $status）")
            }
            val code = json.optInt("code", -1)
            if (code == 401) {
                logout()
                throw WaterAuthException("社慧通校园登录已失效，请重新用短信验证码登录")
            }
            if (code != 0) {
                throw WaterApiException(code, json.optString("msg", "请求失败（$code）"))
            }
            json
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val BASE = "https://puwise.com/applet.api"
        private const val PREFS = "campus_water"
        private const val KEY_COOKIE = "cookie"
        private const val KEY_PURSE_SERIAL = "purse_serial"
    }
}
