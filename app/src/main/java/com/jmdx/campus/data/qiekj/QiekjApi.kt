package com.jmdx.campus.data.qiekj

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 胖乖生活（企鹅科技）API 客户端。
 *
 * 生产环境参数全部实测：
 * - 学校：河北经贸大学 (schoolId=4947)
 * - 浴室 shopId: 202408211039120000017667171014
 * - 淋浴 machineTypeId=08（01-07 分别是别的业务）
 * - 设备 goodsId 例：1101002313（0001 号）
 * - SKU skuId 例：1055462166（1号出水口）
 *
 * 注意：/goods/normal/skus 只认 App 内真实登录 token，新注册 API token 会返回“未登录”。
 */
object QiekjApi {

    const val BASE = "https://userapi.qiekj.com/"
    const val VERSION = "1.59.3"

    const val SHOP_NAME_KEYWORD = "河北经贸"
    const val BATHROOM_SHOP_ID = "202408211039120000017667171014"
    const val BATHROOM_SHOP_NAME = "河北经贸大学浴室"
    const val MACHINE_TYPE_SHOWER = "08"
    const val MACHINE_TYPE_LAUNDRY = "00"

    data class QkDevice(val goodsId: String, val name: String, val status: Int)

    data class QkSku(val skuId: String, val name: String, val feature: String, val unit: String, val price: String = "")

    data class QkUnlock(val orderNo: String, val msgId: String)

    data class QkScan(val goodsId: String, val shopId: String, val categoryName: String, val name: String)
    data class QkShop(val shopId: String, val name: String)

    data class QkSync(val workStatus: Int, val identify: String)

    fun post(path: String, params: Map<String, String>, token: String): JSONObject {
        val body = params.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
        }
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.doOutput = true
        conn.setRequestProperty("Version", VERSION)
        conn.setRequestProperty("channel", "channel")
        conn.setRequestProperty("phoneBrand", "Redmi")
        conn.setRequestProperty("User-Agent", "okhttp/3.14.9")
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
        conn.setRequestProperty("timestamp", System.currentTimeMillis().toString())
        if (token.isNotBlank()) {
            conn.setRequestProperty("token", token)
            conn.setRequestProperty("Authorization", token)
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return runCatching { JSONObject(text) }.getOrElse {
            JSONObject().put("code", -1).put("msg", "非 JSON 响应: ${text.take(100)}")
        }
    }

    /** 发送登录验证码（App 内真实登录通道）。 */
    fun sendLoginCode(phone: String): JSONObject =
        post("common/sms/sendCode", mapOf("phone" to phone, "template" to "reg"), "")

    /** 验证码登录/注册，成功返回 token。 */
    fun loginBySms(phone: String, code: String): String? {
        val j = post(
            "user/reg",
            mapOf("channel" to "android_app", "phone" to phone, "verify" to code),
            ""
        )
        if (j.optInt("code", -1) != 0) return null
        return j.optJSONObject("data")?.optString("token")?.takeIf { it.isNotBlank() }
    }

    data class QkTokenCoinLog(
        val id: String,
        val amount: Int,
        val principalAmount: Int,
        val presentAmount: Int,
        val afterAmount: Int,
        val remark: String,
        val createdAt: String,
        val type: Int,
        val subType: Int
    )

    data class QkBalance(val tokenCoin: Int, val integral: Int, val integralAmount: String)

    /** 通用小票余额：user/balance 的 tokenCoin 单位为分；integral 是积分。 */
    fun fetchBalance(token: String): QkBalance? {
        val j = post("user/balance", mapOf("token" to token), token)
        val d = j.optJSONObject("data") ?: return null
        return QkBalance(
            tokenCoin = d.optString("tokenCoin").toIntOrNull() ?: d.optInt("tokenCoin", 0),
            integral = d.optString("integral").toIntOrNull() ?: d.optInt("integral", 0),
            integralAmount = d.optString("integralAmount")
        )
    }

    /** 通用小票明细：amount/afterAmount 单位均为分；subType=201 是消费，其余为充值/退款。 */
    fun fetchTokenCoinLogs(
        token: String,
        shopId: String = BATHROOM_SHOP_ID,
        page: Int = 1,
        pageSize: Int = 30
    ): Pair<Int, List<QkTokenCoinLog>> {
        val j = post(
            "tokenCoin/userTokenCoinLogs",
            mapOf(
                "token" to token,
                "shopId" to shopId,
                "page" to page.toString(),
                "pageSize" to pageSize.toString()
            ),
            token
        )
        val d = j.optJSONObject("data") ?: return 0 to emptyList()
        val total = d.optInt("total", 0)
        val arr = d.optJSONArray("items") ?: return total to emptyList()
        val out = mutableListOf<QkTokenCoinLog>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += QkTokenCoinLog(
                id = o.optString("id"),
                amount = o.optString("amount").toIntOrNull() ?: o.optInt("amount", 0),
                principalAmount = o.optString("principalAmount").toIntOrNull() ?: 0,
                presentAmount = o.optString("presentAmount").toIntOrNull() ?: 0,
                afterAmount = o.optString("afterAmount").toIntOrNull() ?: 0,
                remark = o.optString("remark").ifBlank { o.optString("shopName") },
                createdAt = o.optString("createdAt"),
                type = o.optInt("type", 0),
                subType = o.optInt("subType", 0)
            )
        }
        return total to out
    }

    fun searchShop(token: String, keyword: String = SHOP_NAME_KEYWORD): List<Pair<String, String>> {
        val j = post("shop/search", mapOf("shopName" to keyword, "token" to token), token)
        val arr = j.optJSONObject("data")?.optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sid = o.optString("shopId").takeIf { it.isNotBlank() && it != "null" } ?: continue
            out += sid to o.optString("shopName")
        }
        return out
    }

    /** 分页拉全量：该浴室有 500+ 台，单页 100 会漏。 */
    fun listShowerDevices(token: String, shopId: String = BATHROOM_SHOP_ID): List<QkDevice> {
        val out = mutableListOf<QkDevice>()
        for (page in 1..12) {
            var arr: org.json.JSONArray? = null
            // WAF 会偶发 405，单页失败重试两次
            for (attempt in 0..1) {
                val j = post(
                    "appointNew/near/newMachines",
                    mapOf(
                        "goodsPage" to page.toString(),
                        "pageSize" to "100",
                        "shopId" to shopId,
                        "machineTypeId" to MACHINE_TYPE_SHOWER,
                        "orgId" to "0",
                        "token" to token
                    ),
                    token
                )
                arr = j.optJSONObject("data")?.optJSONArray("items")
                if (arr != null) break
                Thread.sleep(350)
            }
            if (arr == null) {
                if (out.isEmpty()) continue else break
            }
            if (arr!!.length() == 0) break
            for (i in 0 until arr!!.length()) {
                val o = arr!!.optJSONObject(i) ?: continue
                out += QkDevice(
                    goodsId = o.optString("goodsId"),
                    name = o.optString("goodsName"),
                    status = o.optInt("deviceWorkStatus", 0)
                )
            }
            if (arr!!.length() < 100) break
            Thread.sleep(120)
        }
        return out
    }

    /** 解析胖乖生活机器二维码里的 NQT，返回 goodsId 和 shopId。 */
    fun scanQr(token: String, nqt: String): QkScan? {
        val j = post("goods/scan/v2", mapOf("NQT" to nqt, "token" to token), token)
        val d = j.optJSONObject("data") ?: return null
        val goodsId = d.optString("id")
        val shopId = d.optString("shopId")
        if (goodsId.isBlank() || shopId.isBlank()) return null
        val name = deviceDetail(token, goodsId)?.optString("name").orEmpty()
        return QkScan(goodsId, shopId, d.optString("categoryName"), name)
    }

    /** 校园洗衣楼栋：10号楼、11号楼、学府路校区等。 */
    fun laundryShops(token: String): List<QkShop> =
        searchShop(token, "河北经贸")
            .map { QkShop(it.first, it.second) }
            .filter { it.name.contains("号楼") || it.name.contains("学府路校区") }

    /** 洗衣机：machineTypeId=00。 */
    fun listLaundryDevices(token: String, shopId: String): List<QkDevice> =
        listDevices(token, shopId, MACHINE_TYPE_LAUNDRY)

    private fun listDevices(token: String, shopId: String, machineTypeId: String): List<QkDevice> {
        val out = mutableListOf<QkDevice>()
        for (page in 1..12) {
            var arr: org.json.JSONArray? = null
            for (attempt in 0..1) {
                val j = post(
                    "appointNew/near/newMachines",
                    mapOf(
                        "goodsPage" to page.toString(),
                        "pageSize" to "100",
                        "shopId" to shopId,
                        "machineTypeId" to machineTypeId,
                        "orgId" to "0",
                        "token" to token
                    ),
                    token
                )
                arr = j.optJSONObject("data")?.optJSONArray("items")
                if (arr != null) break
                Thread.sleep(350)
            }
            if (arr == null) {
                if (out.isEmpty()) continue else break
            }
            if (arr!!.length() == 0) break
            for (i in 0 until arr!!.length()) {
                val o = arr!!.optJSONObject(i) ?: continue
                out += QkDevice(
                    goodsId = o.optString("goodsId"),
                    name = o.optString("goodsName"),
                    status = o.optInt("deviceWorkStatus", 0)
                )
            }
            if (arr!!.length() < 100) break
            Thread.sleep(120)
        }
        return out
    }

    /** 启动洗衣机：选中的 SKU 就是 machineFunctionId。 */
    fun startLaundry(token: String, skuId: String): Result<QkUnlock> = runCatching {
        val j = post(
            "goods/water/unlock",
            mapOf("skuId" to skuId, "token" to token),
            token
        )
        val data = j.optJSONObject("data")
        val msgId = data?.optString("msgId").orEmpty().ifBlank { j.optString("msgId") }
        val code = j.optString("code")
        if (msgId.isBlank()) {
            error(j.optString("msg").ifBlank { "启动失败" })
        }
        if (code.isNotBlank() && code != "0" && code != "200" && data == null) {
            error(j.optString("msg").ifBlank { "启动失败" })
        }
        QkUnlock(orderNo = data?.optString("orderNo").orEmpty(), msgId = msgId)
    }

    /** 浴区：positionId 200097214=男浴室，200097222=女浴池。 */
    fun positionLabel(positionId: String): String = when (positionId) {
        "200097214" -> "男浴室"
        "200097222" -> "女浴池"
        else -> ""
    }

    fun listSkus(token: String, goodsId: String): List<QkSku> {
        val j = post("goods/normal/skus", mapOf("goodsId" to goodsId, "token" to token), token)
        val arr = j.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<QkSku>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += QkSku(
                skuId = o.optString("skuId"),
                name = o.optString("name"),
                feature = o.optString("feature"),
                unit = o.optString("unit"),
                price = o.optString("price")
            )
        }
        return out
    }

    fun deviceDetail(token: String, goodsId: String): JSONObject? =
        post("goods/normal/details", mapOf("goodsId" to goodsId, "token" to token), token)
            .optJSONObject("data")

    private const val PROMOTIONS =
        """[{"assetId":"0","oldPromotionId":"","orgId":"0","promotionId":"0","promotionType":"-6"},{"assetId":"0","oldPromotionId":"","orgId":"0","promotionId":"0","promotionType":"-7"},{"assetId":"0","oldPromotionId":"0","orgId":"0","promotionId":"0","promotionType":"8"}]"""

    /** 完整开洗前置链：积分风控 → 后付开通 → 位置风控 → 解锁 */
    fun startShower(token: String, skuId: String, goodsId: String): Result<QkUnlock> = runCatching {
        val detail = deviceDetail(token, goodsId)
        val imei = detail?.optString("deviceId").orEmpty()

        post("userIntegral/checkUserIsRisk", mapOf("token" to token), token)
        post("payChannelRoute/addUserAfterPayChannel", mapOf("method" to "15", "token" to token), token)
        if (imei.isNotBlank()) {
            post("orderRisk/isCheckLocation", mapOf("categoryCode" to "04", "imei" to imei, "token" to token), token)
        }
        val j = post("goods/shower/unlock", mapOf("skuId" to skuId, "promotions" to PROMOTIONS, "token" to token), token)
        val data = j.optJSONObject("data")
        val code = j.optString("code")
        val ok = data != null || code == "0" || code == "200" || code.isEmpty()
        if (!ok) error(j.optString("msg").ifBlank { "解锁失败" })
        val src = data ?: j
        val msgId = src.optString("msgId").ifBlank { j.optString("msgId") }
        if (msgId.isBlank()) error(j.optString("msg").ifBlank { "解锁未返回 msgId" })
        QkUnlock(orderNo = src.optString("orderNo"), msgId = msgId)
    }

    /** 解锁后轮询：接口只吃 msgId，state=="OK" 表示设备已连通可出水。 */
    fun syncShower(token: String, msgId: String): QkSync {
        val j = post("machine/msg/sync", mapOf("msgId" to msgId, "token" to token), token)
        val d = j.optJSONObject("data")
        val state = d?.optString("state") ?: j.optString("state")
        val code = j.optString("code")
        return QkSync(
            workStatus = if (state == "OK" || code == "05") 2 else 1,
            identify = state
        )
    }

    fun createAfterPay(token: String, orderNo: String): String? =
        post("order/afterPay/creating", mapOf("orderNo" to orderNo, "token" to token), token)
            .optJSONObject("data")?.optString("orderId")

    fun orderDetail(token: String, orderId: String): JSONObject? =
        post("order/detail", mapOf("orderId" to orderId, "token" to token), token)
            .optJSONObject("data")
}
