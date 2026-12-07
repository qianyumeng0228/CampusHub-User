package com.jmdx.campus.data.courier

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher

/**
 * 真实平台接口：
 * - 菜鸟包裹/淘宝身份码：淘宝 MTOP（需要淘宝登录态）
 * - 丰巢：小程序 JWT 登录，查待取件/订单列表
 *
 * 京东/拼多多由 WebView 官方订单页解析，不在这里伪造接口。
 */
class CourierApi(context: Context) {

    private val appContext = context.applicationContext
    private val store = CourierStore(appContext)

    // ---------- 公共 ----------

    private data class HttpResult(
        val status: Int,
        val body: String,
        val headers: Map<String, List<String>>
    ) {
        fun header(name: String): String =
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value?.firstOrNull().orEmpty()

        fun setCookies(): List<String> =
            headers.entries.firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }
                ?.value.orEmpty()
    }

    private fun http(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutSeconds: Int = 20
    ): HttpResult {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeoutSeconds * 1000
            readTimeout = timeoutSeconds * 1000
            instanceFollowRedirects = true
            headers.forEach { (k, v) -> if (v.isNotEmpty()) setRequestProperty(k, v) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json;charset=UTF-8")
            }
        }
        if (body != null) {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val status = conn.responseCode
        val stream: InputStream = if (status in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { input ->
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
        }.orEmpty()
        val result = HttpResult(status, text, conn.headerFields.orEmpty())
        conn.disconnect()
        return result
    }

    private fun md5Hex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    // ---------- 淘宝 MTOP / 菜鸟 ----------

    private fun taobaoCookie(): String {
        val cookie = store.cookie(CourierPlatform.CAINIAO)
        if (cookie.isBlank()) throw CourierAuthException("还没有淘宝登录态，先登录淘宝")
        return cookie
    }

    private fun mtopToken(cookie: String): String {
        for (pair in cookie.split(";")) {
            val kv = pair.trim().split("=", limit = 2)
            if (kv.size == 2 && kv[0] == "_m_h5_tk") {
                return kv[1].substringBefore("_")
            }
        }
        return ""
    }

    private fun mergeCookie(old: String, setCookies: List<String>): String {
        val map = linkedMapOf<String, String>()
        old.split(";").forEach { pair ->
            val kv = pair.trim().split("=", limit = 2)
            if (kv.size == 2 && kv[0].isNotBlank()) map[kv[0]] = kv[1]
        }
        setCookies.forEach { raw ->
            Regex("(_m_h5_tk|cookie2|sgcookie)=([^;]+)").findAll(raw).forEach { hit ->
                val name = hit.groupValues[1]
                val value = hit.groupValues[2]
                if (name == "_m_h5_tk" || name == "cookie2" || name == "sgcookie") {
                    map[name] = value
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun updateTaobaoCookie(result: HttpResult) {
        val setCookies = result.setCookies()
        if (setCookies.isEmpty()) return
        val merged = mergeCookie(store.cookie(CourierPlatform.CAINIAO), setCookies)
        store.saveCookie(CourierPlatform.CAINIAO, merged)
    }

    private fun primeTaobaoToken() {
        val cookie = store.cookie(CourierPlatform.CAINIAO)
        if (cookie.isBlank()) throw CourierAuthException("还没有淘宝登录态，先登录淘宝")
        val result = http(
            url = "https://h5.m.taobao.com/",
            headers = mapOf(
                "Cookie" to cookie,
                "User-Agent" to MTOP_UA,
                "Referer" to "https://h5.m.taobao.com/"
            )
        )
        updateTaobaoCookie(result)
    }

    private fun mtopCall(api: String, data: JSONObject, retry: Int = 0): JSONObject {
        var cookie = taobaoCookie()
        var token = mtopToken(cookie)
        if (token.isEmpty()) {
            primeTaobaoToken()
            cookie = taobaoCookie()
            token = mtopToken(cookie)
        }
        if (token.isBlank()) throw CourierAuthException("淘宝登录态缺少 _m_h5_tk，请重新登录淘宝")

        val t = System.currentTimeMillis().toString()
        val body = data.toString()
        val sign = md5Hex("$token&$t&${MTOP_APP_KEY}&$body")
        val url = buildString {
            append("https://h5api.m.taobao.com/h5/")
            append(api.lowercase(Locale.ROOT))
            append("/1.0/?jsv=2.7.4&appKey=").append(MTOP_APP_KEY)
            append("&t=").append(t)
            append("&sign=").append(sign)
            append("&api=").append(enc(api))
            append("&v=1.0&type=originaljson&dataType=json&data=").append(enc(body))
        }
        val result = http(
            url = url,
            headers = mapOf(
                "Cookie" to cookie,
                "User-Agent" to MTOP_UA,
                "Referer" to "https://h5.m.taobao.com/",
                "Accept" to "application/json"
            )
        )
        updateTaobaoCookie(result)
        val json = runCatching { JSONObject(result.body) }.getOrElse {
            throw CourierApiException("淘宝网关返回异常（HTTP ${result.status}）")
        }
        val ret = json.optJSONArray("ret")?.optString(0).orEmpty()
            .ifBlank { json.optString("ret") }
        if (ret.startsWith("SUCCESS")) return json
        val retriable = listOf("TOKEN", "SESSION", "ILLEGAL_ACCESS", "TRAFFIC_LIMIT")
            .any { ret.uppercase(Locale.ROOT).contains(it) }
        if (retriable && retry < 2) {
            primeTaobaoToken()
            return mtopCall(api, data, retry + 1)
        }
        if (ret.contains("TOKEN") || ret.contains("SESSION")) {
            throw CourierAuthException("淘宝登录态过期：$ret")
        }
        throw CourierApiException(ret.ifBlank { "淘宝接口没有返回内容" })
    }

    /** 菜鸟待取件：只收有取件码的件，在途件不新建空壳。 */
    fun syncCainiao(): CourierSyncReport {
        val json = mtopCall(
            "mtop.cainiao.lpc.packageservice.queryPdsPackageDataList",
            JSONObject().apply {
                put("pageSize", 50)
                put("currentPage", 1)
                put("needTemporality", false)
                put("needDynInfo", true)
            }
        )
        val payload = mtopPayload(json)
        val list = findPackageList(payload, 0)
            ?: throw CourierApiException("菜鸟返回里没有包裹列表，接口可能改版了")

        var added = 0
        var updated = 0
        var awaiting = 0
        for (item in list) {
            val mailNo = firstString(item, MAIL_KEYS)
            val code = firstString(item, CODE_KEYS)
            val station = stationOf(item)
            val company = firstString(item, COMPANY_KEYS)
            val title = firstString(item, TITLE_KEYS)
            val status = firstString(item, STATUS_KEYS)
            val whenTime = firstDate(item, TIME_KEYS)

            if (code.isBlank()) {
                if (mailNo.isNotBlank()) {
                    // 已有记录补驿站/状态
                    store.parcels().firstOrNull { it.mailNo == mailNo }?.let { old ->
                        store.upsert(old.copy(station = station.ifBlank { old.station }, raw = status.ifBlank { old.raw }))
                        updated++
                    }
                }
                continue
            }
            awaiting++
            val parcel = CourierParcel(
                id = "cainiao:${mailNo.ifBlank { code }}",
                platform = CourierPlatform.CAINIAO,
                code = code,
                mailNo = mailNo,
                station = station.ifBlank { "菜鸟驿站" },
                company = company.ifBlank { "菜鸟驿站" },
                title = title.ifBlank { "菜鸟包裹" },
                status = ParcelStatus.AWAITING,
                source = "菜鸟",
                arrivedAt = whenTime ?: System.currentTimeMillis(),
                raw = status
            )
            if (store.upsert(parcel)) added++ else updated++
        }
        store.lastSyncAt = System.currentTimeMillis()
        val message = when {
            awaiting == 0 && list.isNotEmpty() -> "菜鸟没有待取件（${list.size} 条记录）"
            awaiting == 0 -> "菜鸟没有待取件"
            else -> "菜鸟待取 $awaiting 件 · 新增 $added · 更新 $updated"
        }
        return CourierSyncReport(CourierPlatform.CAINIAO, added, updated, message)
    }

    /**
     * 淘宝身份码（菜鸟驿站取件首选）；[kind] 为 CAINIAO 时取菜鸟接口，TAOBAO 时取淘宝接口。
     * UI 默认显示 TAOBAO 版本，并在文案里明确“菜鸟 App 的身份码可能不识别”。
     */
    fun fetchIdentity(kind: IdentityKind): CourierIdentity {
        val json = when (kind) {
            IdentityKind.CAINIAO -> mtopCall(
                "mtop.cainiao.nbpickup.identitycode.get",
                JSONObject().apply {
                    put("appName", "GUOGUO")
                    put("verifyVersion", "V2")
                }
            )
            IdentityKind.TAOBAO -> mtopCall(
                "mtop.cainiao.pickup.identity.getIdentityMessage",
                JSONObject()
            )
        }

        return when (kind) {
            IdentityKind.CAINIAO -> {
                val model = (mtopPayload(json) as? JSONObject)?.optJSONObject("model")
                    ?: (mtopPayload(json) as? JSONObject)
                val code = model?.optString("identityCode").orEmpty()
                if (code.isBlank()) throw CourierApiException("菜鸟接口没有返回身份码")
                val seconds = model?.optDouble("expireTime", 600.0) ?: 600.0
                CourierIdentity(
                    platform = CourierPlatform.CAINIAO,
                    code = code,
                    expiresAt = System.currentTimeMillis() +
                        TimeUnit.SECONDS.toMillis(seconds.toLong().coerceAtLeast(60)),
                    detail = model?.optString("fullname").orEmpty(),
                    source = "菜鸟"
                )
            }
            IdentityKind.TAOBAO -> {
                val payload = mtopPayload(json)
                val code = findIdentityCode(payload, 0)
                    ?: throw CourierApiException("淘宝接口没有返回身份码")
                val seconds = findExpireSeconds(payload, 0) ?: 300
                CourierIdentity(
                    platform = CourierPlatform.CAINIAO,
                    code = code,
                    expiresAt = System.currentTimeMillis() +
                        TimeUnit.SECONDS.toMillis(seconds.coerceAtLeast(60).toLong()),
                    detail = "",
                    source = "淘宝"
                )
            }
        }
    }

    // ---------- 丰巢 ----------

    private fun fcUa(ip: String = store.fcIp()): String =
        "channel=xiaomi,ip=$ip,os=15,deviceType=2211133C,platform=Android," +
            "resolution=1080*2296,versionCode=6007000,versionName=6.7.0," +
            "timestamp=${System.currentTimeMillis()}"

    private fun fcHttp(
        path: String,
        method: String = "GET",
        auth: String? = null,
        body: JSONObject? = null,
        extra: Map<String, String> = emptyMap()
    ): HttpResult {
        val headers = linkedMapOf(
            "User-Agent" to fcUa(),
            "FC_USER_FLAG" to "",
            "pinpoint-spanid" to "1",
            "pinpoint-sampled" to "true",
            "pinpoint-pspanid" to "-1"
        )
        extra.forEach { (k, v) -> if (v.isNotBlank()) headers[k] = v }
        if (!auth.isNullOrBlank()) headers["Authorization"] = auth
        return http(
            url = FC_BASE + path,
            method = method,
            headers = headers,
            body = body?.toString()
        )
    }

    private fun fcOk(json: JSONObject?): Boolean {
        if (json == null) return false
        val code = json.optInt("code", -1)
        return code == 0 || code == 150_100_000 || json.optBoolean("success", false)
    }

    private fun fcMessage(json: JSONObject?, status: Int): String =
        json?.optString("msg").orEmpty()
            .ifBlank { json?.optString("message").orEmpty() }
            .ifBlank { "HTTP $status" }

    fun sendFengchaoCode(mobileInput: String): String {
        val mobile = mobileInput.filter { it.isDigit() }
        if (mobile.length != 11 || !mobile.startsWith("1")) {
            throw CourierApiException("手机号格式不对")
        }
        val check = fcHttp(
            "/v1/account/secureCheckMobile?mobile=$mobile&type=11&opCode=$FC_OP&nationCode=86"
        )
        val json = runCatching { JSONObject(check.body) }.getOrNull()
        val data = json?.optJSONObject("data") ?: throw CourierApiException(
            "丰巢接口无响应（${check.status}）"
        )
        if (data.optBoolean("needSliderCode", false)) {
            throw CourierApiException("丰巢要求滑块验证，请先在丰巢 App 登录一次")
        }
        val keyOrder = data.optString("keyOrder").split(",").map { it.trim() }
        val pubKey = keyOrder.mapIndexedNotNull { index, key ->
            if (index >= 5) null else data.optString("key$key").takeIf { it.isNotBlank() }
        }.joinToString("")
        if (pubKey.length < 100) throw CourierApiException("取签名公钥失败")
        val ts = data.optString("timestamp")
        val ip = data.optString("clientIp")
        val rc = data.optString("requestCode")

        val md5text = "86$mobile" + "11" + ts + ip + rc + FC_OP
        val sign = "86$mobile" + md5Hex(md5text)
        val encrypted = rsaPkcs1(sign, pubKey)
        val encEsc = enc(encrypted)
        val res = fcHttp(
            "/v1/account/secureSendCode?mobile=$mobile&type=11&opCode=$FC_OP&nationCode=86" +
                "&sliderTicket=&sliderRandstr=&sign=$encEsc",
            method = "POST"
        )
        val resJson = runCatching { JSONObject(res.body) }.getOrNull()
        if (!fcOk(resJson)) throw CourierApiException("发码失败：${fcMessage(resJson, res.status)}")
        store.saveFcPending(
            JSONObject().apply {
                put("pubKey", pubKey)
                put("ts", ts)
                put("ip", ip)
                put("rc", rc)
            }.toString(),
            ip
        )
        return "验证码已发送到 ${mobile.take(3)}****${mobile.takeLast(4)}"
    }

    fun loginFengchao(mobileInput: String, codeInput: String): String {
        val mobile = mobileInput.filter { it.isDigit() }
        val code = codeInput.filter { it.isDigit() }
        if (code.length < 4) throw CourierApiException("验证码不对")
        val pending = runCatching { JSONObject(store.fcPending()) }.getOrNull()
            ?: throw CourierApiException("请先获取验证码")
        val pubKey = pending.optString("pubKey")
        if (pubKey.isBlank()) throw CourierApiException("请先获取验证码")
        val ts = pending.optString("ts")
        val ip = pending.optString("ip")
        val rc = pending.optString("rc")
        val md5text = "86$mobile" + code + "01" + ts + ip + rc + FC_OP
        val sign = "86$mobile" + md5Hex(md5text)
        val encrypted = rsaPkcs1(sign, pubKey)
        val encEsc = enc(encrypted)
        val res = fcHttp(
            "/v1/account/secureLoginByPhone?mobile=$mobile&verifyCode=$code&channel=0&type=1" +
                "&weiXinUser=&nationCode=86&opCode=$FC_OP&sign=$encEsc",
            method = "POST"
        )
        val json = runCatching { JSONObject(res.body) }.getOrNull()
        val auth = res.header("Authorization")
        if (auth.isBlank()) throw CourierApiException("登录失败：${fcMessage(json, res.status)}")
        store.saveFengchao(
            token = auth,
            mobile = mobile,
            flag = res.header("FC_USER_FLAG"),
            uauth = res.header("FC_USER_AUTH")
        )
        store.clearFcPending()
        return "丰巢已登录"
    }

    private data class FcRaw(
        val item: JSONObject,
        val context: List<JSONObject>,
        val fromPick: Boolean
    )

    private fun fcWechatHttp(
        path: String,
        body: String = "{}",
        token: String = store.fcToken(),
        uid: String = store.fcUid()
    ): HttpResult {
        val headers = linkedMapOf(
            "Authorization" to token,
            "Cookie" to "fc_uid=$uid",
            "content-type" to "application/json",
            "Accept" to "application/json",
            "User-Agent" to FC_WEB_UA
        )
        return http(
            url = FC_WEB_BASE + path,
            method = "POST",
            headers = headers,
            body = body
        )
    }

    private fun fcWechatJson(result: HttpResult, action: String): JSONObject {
        val json = runCatching { JSONObject(result.body) }.getOrNull()
        val code = json?.optInt("code", -1) ?: -1
        if (result.status == 401 || result.status == 403 || code == 401) {
            store.clearCookie(CourierPlatform.FC)
            throw CourierAuthException("丰巢登录已失效，请重新粘贴 JWT")
        }
        if (json == null || !json.optBoolean("success", false)) {
            val message = json?.optString("msg").orEmpty()
                .ifBlank { json?.optString("message").orEmpty() }
                .ifBlank { "HTTP ${result.status}" }
            throw CourierApiException("$action 失败：$message")
        }
        return json
    }

    private fun fcJwtToken(input: String): String {
        var token = input.trim().removeSurrounding("\"").removeSurrounding("'")
        token = token.replace(Regex("(?i)^authorization\\s*:\\s*"), "")
        token = token.replace(Regex("(?i)^bearer\\s+"), "")
        token = token.replace(Regex("\\s+"), "")
        if (token.count { it == '.' } < 2 || token.length < 40) {
            throw CourierApiException("JWT 格式不对，请复制丰巢小程序的 Authorization 整段")
        }
        return token
    }

    private fun fcUidFromJwt(token: String): String {
        val parts = token.split(".")
        if (parts.size < 2) return ""
        return runCatching {
            val segment = parts[1]
            val padded = segment + "=".repeat((4 - segment.length % 4) % 4)
            val payload = String(
                Base64.decode(
                    padded,
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                ),
                Charsets.UTF_8
            )
            val inner = JSONObject(payload).optString("token")
            Regex("wechatapp\\.([0-9]+)").find(inner)?.groupValues?.getOrNull(1).orEmpty()
        }.getOrDefault("")
    }

    /**
     * 丰巢小程序 JWT 登录。手机号登录属于旧 App 体系，当前微信小程序接口用 JWT。
     */
    fun loginFengchaoJwt(jwtInput: String, uidInput: String = ""): String {
        val token = fcJwtToken(jwtInput)
        var uid = uidInput.filter { it.isDigit() }
        if (uid.isBlank()) uid = fcUidFromJwt(token)
        if (uid.isBlank()) {
            throw CourierApiException("没有从 JWT 解析出 fc_uid，请补填 fc_uid")
        }
        val result = fcWechatHttp(
            "/base/personalCenter/userInfo",
            "{}",
            token,
            uid
        )
        val json = fcWechatJson(result, "丰巢登录")
        val data = json.optJSONObject("data")
            ?: throw CourierApiException("丰巢登录返回缺少用户信息")
        val userId = data.optString("userId")
        if (userId.isNotBlank() && userId != uid) {
            throw CourierApiException("JWT 和 fc_uid 不是同一个账号")
        }
        val mobile = data.optString("mobile").filter { it.isDigit() }
        store.saveFengchaoWechat(token, mobile, uid)
        return if (mobile.length == 11) {
            "丰巢已登录：${mobile.take(3)}****${mobile.takeLast(4)}"
        } else {
            "丰巢已登录"
        }
    }

    private fun fcText(objectJson: JSONObject, keys: List<String>): String {
        for (key in keys) {
            val value = objectJson.opt(key)
            if (value == null || value == JSONObject.NULL) continue
            val text = when (value) {
                is String -> value.trim()
                is Number -> value.toString()
                else -> ""
            }
            if (text.isNotBlank()) return text
        }
        return ""
    }

    private fun fcTextFromSources(raw: FcRaw, keys: List<String>): String {
        fcText(raw.item, keys).takeIf { it.isNotBlank() }?.let { return it }
        for (parent in raw.context.asReversed()) {
            fcText(parent, keys).takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    private fun fcLooksLikePackage(obj: JSONObject): Boolean {
        val id = fcText(obj, listOf("expressId", "expressNo", "waybillNo", "mailNo", "billCode", "orderId", "packageId"))
        if (id.isNotBlank()) return true
        val code = fcText(obj, listOf("pickupCode", "pickCode", "code", "takeCode", "verifyCode", "password"))
        val cabinet = fcText(obj, listOf("cabinetCode", "boxId", "cabinetName"))
        return code.isNotBlank() && cabinet.isNotBlank()
    }

    private fun fcCollectPackages(
        node: Any?,
        ancestors: List<JSONObject>,
        out: MutableList<FcRaw>,
        fromPick: Boolean
    ) {
        when (node) {
            is JSONObject -> {
                if (fcLooksLikePackage(node)) {
                    out.add(FcRaw(node, ancestors.takeLast(3), fromPick))
                }
                val next = (ancestors + node).takeLast(4)
                for (key in node.keys()) {
                    fcCollectPackages(node.opt(key), next, out, fromPick)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    fcCollectPackages(node.opt(i), ancestors, out, fromPick)
                }
            }
        }
    }

    private fun fcTime(value: Any?): Long? {
        if (value == null || value == JSONObject.NULL) return null
        if (value is Number) {
            val number = value.toLong()
            return when {
                number > 1_000_000_000_000L -> number
                number > 1_000_000_000L -> number * 1000L
                else -> null
            }
        }
        return parseDate(value.toString())
            ?: parseDate(value.toString().replace(".000", ""))
    }

    private fun fcStatusOf(raw: FcRaw, code: String): ParcelStatus {
        val text = fcTextFromSources(
            raw,
            listOf(
                "statusName", "expressStatusName", "orderStatusName", "pickStatusName",
                "statusDesc", "statusMsg", "stateName", "orderStatus", "expressStatus", "status"
            )
        )
        if (text.contains("已取") || text.contains("已签收") ||
            text.contains("已完成") || text.contains("取出") || text.contains("关闭")
        ) return ParcelStatus.PICKED
        if (text.contains("待取") || text.contains("在柜") ||
            text.contains("未取") || text.contains("待领取")
        ) return ParcelStatus.AWAITING
        if (text.contains("在途") || text.contains("运输") || text.contains("派送")) {
            return ParcelStatus.TRANSIT
        }
        if (raw.fromPick) return ParcelStatus.AWAITING
        return if (code.isNotBlank()) ParcelStatus.AWAITING else ParcelStatus.PICKED
    }

    private fun fcStationOf(raw: FcRaw): String {
        val name = fcTextFromSources(
            raw,
            listOf("cabinetName", "stationName", "boxName", "placeName", "siteName")
        )
        if (name.isNotBlank()) return name
        val address = fcTextFromSources(raw, listOf("address", "cabinetAddress", "pickupAddress"))
        if (address.isNotBlank()) return address
        return "丰巢快递柜"
    }

    private fun syncFengchaoWechat(): CourierSyncReport {
        val pickJson = fcWechatJson(
            fcWechatHttp("/post/express/toPickList", """{"pageNo":1,"pageSize":20}"""),
            "丰巢待取件"
        )
        val orderJson = runCatching {
            fcWechatJson(
                fcWechatHttp("/post/express/pageQuery4Mini", """{"pageNo":1,"pageSize":20}"""),
                "丰巢订单列表"
            )
        }.getOrNull()

        val rawItems = mutableListOf<FcRaw>()
        fcCollectPackages(pickJson.opt("data"), emptyList(), rawItems, true)
        if (orderJson != null) {
            fcCollectPackages(orderJson.opt("data"), emptyList(), rawItems, false)
        }

        val merged = LinkedHashMap<String, FcRaw>()
        for (raw in rawItems) {
            val expressId = fcTextFromSources(
                raw,
                listOf("expressId", "expressNo", "waybillNo", "mailNo", "billCode", "orderId", "packageId", "id")
            )
            val code = fcTextFromSources(
                raw,
                listOf("pickupCode", "pickCode", "code", "takeCode", "verifyCode", "password", "accessCode")
            )
            val key = expressId.ifBlank { code }
            if (key.isBlank()) continue
            val old = merged[key]
            if (old == null || (raw.fromPick && !old.fromPick)) {
                merged[key] = raw
            }
        }

        var added = 0
        var updated = 0
        var waiting = 0
        var picked = 0
        var transit = 0
        for ((key, raw) in merged) {
            val expressId = fcTextFromSources(
                raw,
                listOf("expressId", "expressNo", "waybillNo", "mailNo", "billCode", "orderId", "packageId", "id")
            ).ifBlank { key }
            val code = fcTextFromSources(
                raw,
                listOf("pickupCode", "pickCode", "code", "takeCode", "verifyCode", "password", "accessCode")
            )
            val status = fcStatusOf(raw, code)
            when (status) {
                ParcelStatus.AWAITING -> waiting++
                ParcelStatus.PICKED -> picked++
                ParcelStatus.TRANSIT -> transit++
            }
            val station = fcStationOf(raw)
            val company = fcTextFromSources(
                raw,
                listOf("companyName", "expressCompany", "company", "brandName", "courierCompany")
            ).ifBlank { "丰巢" }
            val mobile = fcTextFromSources(
                raw,
                listOf("clientMobile", "recipientMobile", "mobile", "phone")
            )
            val address = fcTextFromSources(raw, listOf("address", "cabinetAddress", "pickupAddress"))
            val whenAt = fcTime(
                fcTextFromSources(
                    raw,
                    listOf("sendTm", "storeTm", "inTime", "arriveTime", "putTime", "createTime", "orderTime", "time")
                ).let { if (it.isNotBlank()) it else null }
            ) ?: System.currentTimeMillis()
            val parcel = CourierParcel(
                id = "fc:$expressId",
                platform = CourierPlatform.FC,
                code = code,
                mailNo = expressId,
                station = station,
                address = address,
                title = if (status == ParcelStatus.AWAITING) "丰巢在柜" else company,
                company = company,
                status = status,
                source = "丰巢小程序",
                arrivedAt = whenAt,
                fcCabinet = fcTextFromSources(raw, listOf("cabinetCode")),
                fcBoxId = fcTextFromSources(raw, listOf("boxId", "boxNo")),
                fcBoxGlobalRow = fcTextFromSources(raw, listOf("boxGlobalRow", "localBoxGlobalRow")),
                fcPostId = fcTextFromSources(raw, listOf("postId", "postNo")),
                fcMobile = mobile,
                fcAddress = address,
                fcCompany = company
            )
            if (store.upsert(parcel)) added++ else updated++
        }
        store.lastSyncAt = System.currentTimeMillis()
        val message = if (merged.isEmpty()) {
            "丰巢没有查到取件记录"
        } else {
            "丰巢 ${merged.size} 件 · 待取 $waiting · 在途 $transit · 已取 $picked"
        }
        return CourierSyncReport(CourierPlatform.FC, added, updated, message)
    }

    fun syncFengchao(): CourierSyncReport {
        if (!store.hasFengchao()) throw CourierAuthException("丰巢还没有登录")
        return if (store.fcApi() == "wechat" || (store.fcUid().isNotBlank() && store.fcToken().count { it == '.' } >= 2)) {
            syncFengchaoWechat()
        } else {
            syncFengchaoConsumer()
        }
    }

    private fun syncFengchaoConsumer(): CourierSyncReport {
        val res = fcHttp(
            "/post/mobilePick/queryWaitPick?channelCode=ANDROID_FC_APP",
            auth = store.fcToken()
        )
        val json = runCatching { JSONObject(res.body) }.getOrNull()
        if (!fcOk(json)) {
            if (res.status == 401 || json?.optInt("code") == 401) {
                store.clearCookie(CourierPlatform.FC)
                throw CourierAuthException("丰巢登录已失效，请重新授权")
            }
            throw CourierApiException("丰巢查件失败：${fcMessage(json, res.status)}")
        }
        val data = json?.optJSONObject("data") ?: JSONObject()
        val cabinets = data.optJSONArray("cabinets") ?: JSONArray()
        var added = 0
        var updated = 0
        var total = 0
        for (ci in 0 until cabinets.length()) {
            val cab = cabinets.optJSONObject(ci) ?: continue
            val boxes = cab.optJSONArray("boxes") ?: JSONArray()
            for (bi in 0 until boxes.length()) {
                val box = boxes.optJSONObject(bi) ?: continue
                val packages = box.optJSONArray("packages") ?: JSONArray()
                for (pi in 0 until packages.length()) {
                    val pkg = packages.optJSONObject(pi) ?: continue
                    total++
                    val expressId = pkg.optString("expressId")
                    val code = pkg.optString("code")
                    if (code.isBlank()) continue
                    val parcel = CourierParcel(
                        id = "fc:${expressId.ifBlank { code }}",
                        platform = CourierPlatform.FC,
                        code = code,
                        mailNo = expressId,
                        station = cab.optString("cabinetCode").ifBlank { "丰巢快递柜" },
                        address = cab.optString("address"),
                        title = pkg.optString("companyName").ifBlank { "丰巢在柜" },
                        company = pkg.optString("companyName").ifBlank { "丰巢" },
                        status = ParcelStatus.AWAITING,
                        source = "丰巢",
                        arrivedAt = parseDate(pkg.opt("sendTm")) ?: System.currentTimeMillis(),
                        fcCabinet = cab.optString("cabinetCode"),
                        fcBoxId = box.optString("boxId"),
                        fcBoxGlobalRow = pkg.optString("boxGlobalRow"),
                        fcPostId = pkg.optString("postId"),
                        fcMobile = pkg.optString("clientMobile"),
                        fcAddress = cab.optString("address"),
                        fcCompany = pkg.optString("companyName")
                    )
                    if (store.upsert(parcel)) added++ else updated++
                }
            }
        }
        store.lastSyncAt = System.currentTimeMillis()
        return CourierSyncReport(
            CourierPlatform.FC,
            added,
            updated,
            if (total == 0) "丰巢没有在柜件" else "丰巢 $total 件在柜 · 新增 $added · 更新 $updated"
        )
    }

    fun openFengchaoBox(parcel: CourierParcel): String {
        if (!store.hasFengchao()) throw CourierAuthException("丰巢还没有登录")
        if (parcel.fcCabinet.isBlank() || (parcel.fcBoxId.isBlank() && parcel.code.isBlank())) {
            throw CourierApiException("缺少柜机信息，请先刷新丰巢")
        }
        val body = JSONObject().apply {
            put("cabinetCode", parcel.fcCabinet)
            put("channel", "APP-ANDRIOD")
            put("clientMobile", parcel.fcMobile.ifBlank { store.fcMobile() })
            put("cmdkType", "1")
            put("expressId", parcel.mailNo)
            put("localActivityId", "")
            put("localAddress", parcel.fcAddress)
            put("localAllBoxIdList", JSONArray())
            put("localBoxGlobalRow", parcel.fcBoxGlobalRow)
            put("localCode", parcel.code)
            put("localCurrBoxId", parcel.fcBoxId)
            put("localDigitizationStatus", 0)
            put("localFromSource", "2")
            put("localOneClickOpenCabinetValidTime", "")
            put("localOrderId", "")
            put("localPopupTimeout", 120)
            put("localRefusePackages", JSONArray())
            put("localRefuseSessionTokenTime", 120)
            put("localScanFirst", true)
            put("localScanTotal", 0)
            put("localSource", "0")
            put("localSupportVisual", false)
            put("mobilePickType", "APP-ANDRIOD")
            put("pickType", "ANDROID_PICK_MOBILE_APP")
            put("postId", parcel.fcPostId)
        }
        val extra = mutableMapOf<String, String>()
        if (store.fcFlag().isNotBlank()) {
            extra["FLAG"] = store.fcFlag()
            extra["FC_USER_FLAG"] = store.fcFlag()
        }
        if (store.fcUauth().isNotBlank()) extra["FC_USER_AUTH"] = store.fcUauth()
        val res = fcHttp(
            "/post/clientGet/openBox",
            method = "POST",
            auth = store.fcToken(),
            body = body,
            extra = extra
        )
        val json = runCatching { JSONObject(res.body) }.getOrNull()
        if (res.status == 401 || json?.optInt("code") == 401) {
            store.clearCookie(CourierPlatform.FC)
            throw CourierAuthException("丰巢登录已失效，请重新授权")
        }
        if (!fcOk(json)) throw CourierApiException("丰巢开柜失败：${fcMessage(json, res.status)}")
        return "开柜指令已发送"
    }

    // ---------- 顺丰小程序 ----------

    private fun sfNormalizeSuuid(input: String): String {
        val suuid = input.trim().lowercase(Locale.ROOT)
        if (!suuid.matches(Regex("^[0-9a-f]{32}$"))) {
            throw CourierApiException("suuid 应为 32 位十六进制，请从顺丰小程序请求头完整复制")
        }
        return suuid
    }

    private fun sfDeviceId(): String {
        val old = store.sfDeviceId
        if (old.isNotBlank()) return old
        val generated = "campus-hub-${System.currentTimeMillis()}-${UUID.randomUUID().toString().replace("-", "")}"
        store.sfDeviceId = generated
        return generated
    }

    private fun sfNonce(): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val random = SecureRandom()
        return buildString(32) {
            repeat(32) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    private fun sfHeaders(body: String, suuid: String, deviceId: String): Map<String, String> {
        val nonce = sfNonce()
        val raw = "appId=$SF_APP_ID&nonceStr=$nonce&requestBody=$body&key=$SF_SIGN_KEY"
        val sign = md5Hex(raw).uppercase(Locale.ROOT)
        return mapOf(
            "appId" to SF_APP_ID,
            "suuid" to suuid,
            "deviceId" to deviceId,
            "nonceStr" to nonce,
            "sign" to sign,
            "wxapp-version" to "V17.83",
            "envVersion" to "release",
            "content-type" to "application/json",
            "Accept" to "application/json",
            "User-Agent" to SF_UA
        )
    }

    private fun sfPost(path: String, body: String, suuid: String, deviceId: String): JSONObject {
        val result = http(
            url = SF_BASE + path,
            method = "POST",
            headers = sfHeaders(body, suuid, deviceId),
            body = body,
            timeoutSeconds = 25
        )
        val json = runCatching { JSONObject(result.body) }.getOrElse {
            throw CourierApiException("顺丰接口返回异常（HTTP ${result.status}）")
        }
        if (!json.optBoolean("success", false)) {
            val message = json.optString("errorMsg")
                .ifBlank { json.optString("message") }
                .ifBlank { json.optString("msg") }
                .ifBlank { "顺丰登录态已失效，请重新填写小程序 suuid" }
            throw CourierAuthException(message)
        }
        return json
    }

    /**
     * 顺丰速运小程序登录态。
     * suuid 来自小程序请求头；手机号留空时自动使用 wxMemIsBind 返回的绑定手机号。
     */
    fun loginSf(suuidInput: String, mobileInput: String = ""): String {
        val suuid = sfNormalizeSuuid(suuidInput)
        val deviceId = sfDeviceId()
        val bind = sfPost("/wxopen/weixin/wxMemIsBind", "{}", suuid, deviceId)
        val boundMobile = bind.optJSONObject("obj")?.optString("mobile").orEmpty()
            .filter { it.isDigit() }
        val mobile = mobileInput.filter { it.isDigit() }
            .ifBlank { boundMobile }
        if (mobile.length != 11 || !mobile.startsWith("1")) {
            throw CourierApiException("顺丰没有返回绑定手机号，请补填 11 位手机号")
        }
        store.sfSuuid = suuid
        store.sfMobile = mobile
        store.sfDeviceId = deviceId
        return "顺丰已登录：${mobile.take(3)}****${mobile.takeLast(4)}"
    }

    /**
     * 顺丰运单列表 + 路由。
     * 列表接口必须有 accountMobile；路由接口批量补取件码和驿站。
     */
    fun syncSf(): CourierSyncReport {
        val suuid = store.sfSuuid.ifBlank {
            throw CourierAuthException("顺丰还没有登录，先填小程序 suuid")
        }
        val deviceId = sfDeviceId()
        var mobile = store.sfMobile.filter { it.isDigit() }
        if (mobile.length != 11) {
            val bind = sfPost("/wxopen/weixin/wxMemIsBind", "{}", suuid, deviceId)
            mobile = bind.optJSONObject("obj")?.optString("mobile").orEmpty()
                .filter { it.isDigit() }
            if (mobile.length != 11) {
                throw CourierAuthException("顺丰登录态缺少绑定手机号，请重新登录")
            }
            store.sfMobile = mobile
        }

        val all = LinkedHashMap<String, JSONObject>()
        var page = 1
        while (page <= 5) {
            val body = JSONObject().apply {
                put("dataType", 0)
                put("pageNo", page)
                put("pageRows", 20)
                put("supportWaybillStatusNew", true)
                put("accountMobile", mobile)
                put("orderStatusList", JSONArray())
                put("payTypeList", JSONArray())
                put("keyWord", "")
                put("selectedFamily", false)
                put("userInfos", JSONArray())
                put("queryLastRouter", true)
            }.toString()
            val json = sfPost(
                "/cx-wechat-query/query/member-multiple-account-waybill/query",
                body,
                suuid,
                deviceId
            )
            val pageObj = json.optJSONObject("obj") ?: break
            val list = pageObj.optJSONArray("dataList") ?: break
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val no = item.optString("waybillno").ifBlank { item.optString("waybillNo") }
                if (no.isNotBlank()) all[no] = item
            }
            if (list.length() < 20 || !pageObj.optBoolean("hasMore", false)) break
            page++
        }

        if (all.isEmpty()) {
            store.lastSyncAt = System.currentTimeMillis()
            return CourierSyncReport(CourierPlatform.SF, 0, 0, "顺丰没有查到运单")
        }

        // 路由按批查询，避免每件都发一次请求。
        val bills = HashMap<String, JSONObject>()
        for (chunk in all.keys.chunked(30)) {
            val routeBody = JSONObject().apply {
                put("waybillNos", JSONArray(chunk))
                put("aiPredictFlag", true)
                put("queryCheckCodeCache", true)
            }.toString()
            val route = runCatching { sfPost(
                "/cx-wechat-query/query/waybill/queryWayBillByWaybillNo",
                routeBody, suuid, deviceId
            ) }.getOrNull() ?: continue
            val billList = route.optJSONObject("obj")?.optJSONArray("billResults") ?: continue
            for (i in 0 until billList.length()) {
                val bill = billList.optJSONObject(i) ?: continue
                val no = bill.optString("waybillNo")
                if (no.isNotBlank()) bills[no] = bill
            }
        }

        var added = 0
        var updated = 0
        var awaiting = 0
        var transit = 0
        var picked = 0
        for ((no, item) in all) {
            val bill = bills[no]
            val latestBar = sfLatestBar(bill)
            val statusMessage = item.optString("waybillStatusMessage")
                .ifBlank { bill?.optString("waybillStatusMessage").orEmpty() }
                .ifBlank { latestBar?.optString("remark").orEmpty() }
            val code = sfPickupCode(item, bill, latestBar)
            val status = sfStatus(
                statusMessage,
                code,
                item.optString("waybillStatus"),
                item.optString("endTime")
            )
            when (status) {
                ParcelStatus.AWAITING -> awaiting++
                ParcelStatus.TRANSIT -> transit++
                ParcelStatus.PICKED -> picked++
            }
            val station = sfStation(item, latestBar)
            val title = firstString(item, listOf("productDisplayName", "productName", "productCode"))
                .ifBlank { "顺丰包裹" }
            val whenTime = sfCompactTime(item.opt("orderTime"))
                ?: parseDate(item.optString("receivedTime"))
                ?: sfBarTime(latestBar)
                ?: System.currentTimeMillis()
            val parcel = CourierParcel(
                id = "sf:$no",
                platform = CourierPlatform.SF,
                code = code,
                mailNo = no,
                station = station,
                title = title,
                company = "顺丰速运",
                status = status,
                source = "顺丰小程序",
                orderId = no,
                arrivedAt = whenTime,
                raw = item.toString(),
                carrierCode = "shunfeng",
                stationType = sfStationType(statusMessage, latestBar)
            )
            if (store.upsert(parcel)) added++ else updated++
        }
        store.lastSyncAt = System.currentTimeMillis()
        val message = "顺丰 ${all.size} 件 · 待取 $awaiting · 在途 $transit · 已签收 $picked"
        return CourierSyncReport(CourierPlatform.SF, added, updated, message)
    }

    private fun sfLatestBar(bill: JSONObject?): JSONObject? {
        val bars = bill?.optJSONArray("barNewList") ?: return null
        var latest: JSONObject? = null
        var latestTime = ""
        for (i in 0 until bars.length()) {
            val bar = bars.optJSONObject(i) ?: continue
            val stamp = bar.optString("barScanDt") + " " + bar.optString("barScanTm")
            if (stamp > latestTime) {
                latestTime = stamp
                latest = bar
            }
        }
        return latest
    }

    private fun sfBarTime(bar: JSONObject?): Long? {
        if (bar == null) return null
        val date = bar.optString("barScanDt")
        val time = bar.optString("barScanTm")
        return parseDate("$date $time")
    }

    private fun sfStatus(
        message: String,
        code: String,
        rawStatus: String,
        endTime: String
    ): ParcelStatus {
        val text = message.trim()
        if (text.contains("已签收") || text.contains("已派送成功") ||
            text.contains("已取件") || text.contains("签收成功")
        ) return ParcelStatus.PICKED
        if (rawStatus == "4" && endTime.isNotBlank() && text.isBlank()) {
            return ParcelStatus.PICKED
        }
        if (code.isNotBlank() || text.contains("待取") || text.contains("自取") ||
            text.contains("暂存") || text.contains("快递柜") || text.contains("驿站") ||
            text.contains("已入柜") || text.contains("上架") || text.contains("待领取") ||
            text.contains("可取件")
        ) return ParcelStatus.AWAITING
        return ParcelStatus.TRANSIT
    }

    private fun sfStationType(message: String, bar: JSONObject?): String {
        val text = message + " " + bar?.optString("remark").orEmpty()
        return when {
            text.contains("快递柜") || text.contains("丰巢") -> "快递柜"
            text.contains("驿站") || text.contains("暂存") || text.contains("自取") -> "驿站"
            else -> ""
        }
    }

    private fun sfStation(item: JSONObject, bar: JSONObject?): String {
        val router = item.optJSONObject("deliveryTmAndLastRouter")
            ?.optJSONObject("lastestRouter")
        for (source in listOfNotNull(bar, router)) {
            val hit = firstString(source, listOf("cvsName", "zoneName", "zoneTypeName", "distName"))
            if (hit.isNotBlank()) return hit
        }
        return firstString(item, listOf("cvsName", "zoneName", "destZoneName", "destinationCityName"))
            .ifBlank { "顺丰速运" }
    }

    private fun sfPickupCode(item: JSONObject, bill: JSONObject?, bar: JSONObject?): String {
        val direct = firstString(item, listOf("pickupCode", "accessCode"))
            .ifBlank { bill?.optString("pickupCode").orEmpty() }
            .ifBlank { sfFindPickupCode(bill?.opt("pickupInfoCollection")) }
            .ifBlank { sfFindPickupCode(item.opt("pickupInfoCollection")) }
        if (direct.isNotBlank()) return direct
        val texts = listOf(
            bar?.optString("remark").orEmpty(),
            item.optJSONObject("deliveryTmAndLastRouter")
                ?.optJSONObject("lastestRouter")?.optString("remark").orEmpty(),
            item.optString("remark")
        )
        for (text in texts) {
            sfCodeFromText(text)?.let { return it }
        }
        return ""
    }

    private fun sfFindPickupCode(node: Any?, depth: Int = 0): String {
        if (depth > 4 || node == null || node == JSONObject.NULL) return ""
        if (node is JSONObject) {
            for (key in listOf("pickupCode", "takeCode", "pickupNo", "pickCode")) {
                val value = node.optString(key).trim()
                if (value.length in 3..16) return value
            }
            for (key in node.keys()) {
                if (key.contains("pickup", ignoreCase = true) || key.contains("code", ignoreCase = true)) {
                    val hit = sfFindPickupCode(node.opt(key), depth + 1)
                    if (hit.isNotBlank()) return hit
                }
            }
        }
        if (node is JSONArray) {
            for (i in 0 until node.length()) {
                val hit = sfFindPickupCode(node.opt(i), depth + 1)
                if (hit.isNotBlank()) return hit
            }
        }
        return ""
    }

    private fun sfCodeFromText(text: String): String? {
        if (text.isBlank()) return null
        val patterns = listOf(
            Regex("(?:取件码|取货码|取件密码)[：:\\s]*[【\\[]?([A-Za-z0-9-]{3,16})"),
            Regex("凭[「“]?([A-Za-z0-9-]{4,16})[」”]?")
        )
        for (pattern in patterns) {
            val hit = pattern.find(text)?.groupValues?.getOrNull(1)?.trim()
            if (!hit.isNullOrBlank()) return hit
        }
        return null
    }

    private fun sfCompactTime(value: Any?): Long? {
        if (value == null || value == JSONObject.NULL) return null
        val digits = when (value) {
            is Number -> value.toLong().toString()
            else -> value.toString()
        }.filter { it.isDigit() }
        if (digits.length >= 14) {
            val d = digits.take(14)
            return parseDate(
                "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)} " +
                    "${d.substring(8, 10)}:${d.substring(10, 12)}:${d.substring(12, 14)}"
            )
        }
        return parseDate(value.toString())
    }

    // ---------- 近邻宝小程序 ----------

    private fun jlbRawGet(path: String, params: Map<String, String> = emptyMap()): JSONObject {
        val query = params.entries.joinToString("&") {
            "${enc(it.key)}=${enc(it.value)}"
        }
        val url = JLB_BASE + path + if (query.isBlank()) "" else "?$query"
        val result = http(
            url = url,
            headers = mapOf(
                "Accept" to "application/json",
                "Content-Type" to "application/x-www-form-urlencoded;charset=UTF-8",
                "sessionId" to store.jlbSession,
                "User-Agent" to JLB_UA
            )
        )
        if (result.status !in 200..299) {
            throw CourierApiException("近邻宝服务异常（HTTP ${result.status}）")
        }
        return runCatching { JSONObject(result.body) }.getOrElse {
            throw CourierApiException("近邻宝返回不是 JSON（HTTP ${result.status}）")
        }
    }

    private fun jlbFail(json: JSONObject): Nothing {
        val code = json.optInt("code", -1)
        val msg = json.optString("msg").ifBlank { "近邻宝接口失败（$code）" }
        val auth = code == 401 || code == 403 ||
            msg.contains("登录") || msg.contains("session", ignoreCase = true) ||
            msg.contains("失效") || msg.contains("过期")
        if (auth) throw CourierAuthException("近邻宝登录已失效：$msg")
        throw CourierApiException(msg)
    }

    private fun jlbGet(path: String, params: Map<String, String> = emptyMap()): JSONObject {
        val json = jlbRawGet(path, params)
        if (json.optInt("code", -1) != 0) jlbFail(json)
        return json
    }

    private fun jlbSession(): String {
        val session = store.jlbSession
        if (session.isBlank()) throw CourierAuthException("近邻宝还没有登录，先填 sessionId")
        return session
    }

    /** 用小程序登录后的 sessionId 校验并保存。 */
    fun loginJlb(sessionInput: String): String {
        val session = sessionInput.trim()
        if (session.length < 10) throw CourierApiException("sessionId 太短，检查是否复制完整")
        val previous = store.jlbSession
        store.jlbSession = session
        return runCatching {
            val body = jlbGet("/info").optJSONObject("body")
            val who = body?.optString("nick").orEmpty()
                .ifBlank { body?.optString("phone").orEmpty() }
            "近邻宝已登录" + if (who.isBlank()) "" else "：$who"
        }.getOrElse {
            store.jlbSession = previous
            throw it
        }
    }

    private fun jlbStationId(raw: String): String {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
        return firstString(json, listOf("stationId", "station_id"))
            .ifBlank { json.optJSONObject("station")?.optString("id").orEmpty() }
    }

    private fun jlbCheckOpen(orderId: String): Boolean {
        repeat(8) {
            Thread.sleep(700)
            val check = runCatching {
                jlbRawGet("/order/cabPickupCheck", mapOf("orderId" to orderId))
            }.getOrNull() ?: return@repeat
            if (check.optInt("code", -1) == 0) {
                val body = check.optJSONObject("body")
                if (body?.optBoolean("is_pickup", false) == true ||
                    body?.optString("is_pickup").equals("true", ignoreCase = true)
                ) return true
            }
        }
        return false
    }

    /**
     * 近邻宝：身份码 + 待取件。
     * `unPickupList` 不传 stationId 时返回当前账号全部待取件；
     * 列表项用 openCode 作为取件码，expCode 是运单号。
     */
    fun syncJlb(): CourierSyncReport {
        jlbSession()
        val identityJson = jlbGet("/order/getIdentityCode")
        val identityBody = identityJson.optJSONObject("body")
            ?: throw CourierApiException("近邻宝身份码返回为空")
        val fullCode = identityBody.optString("fullCode")
        if (fullCode.isBlank()) throw CourierApiException("近邻宝没有返回身份码 fullCode")
        val simpleCode = identityBody.optString("simpleCode")
        store.saveIdentity(
            CourierIdentity(
                platform = CourierPlatform.JLB,
                code = fullCode,
                detail = if (simpleCode.isBlank()) "" else "简码 $simpleCode",
                source = "近邻宝小程序"
            )
        )

        val items = ArrayList<JSONObject>()
        var page = 1
        while (page <= 10) {
            val body = jlbGet(
                "/order/unPickupList",
                mapOf("pageIndex" to page.toString(), "pageSize" to "20")
            ).optJSONObject("body") ?: break
            val list = body.optJSONArray("list") ?: break
            for (i in 0 until list.length()) {
                list.optJSONObject(i)?.let(items::add)
            }
            val total = body.optInt("count", 0)
            if (list.length() == 0 || (total > 0 && items.size >= total)) break
            page++
        }

        var added = 0
        var updated = 0
        for (item in items) {
            val orderId = firstString(item, listOf("orderId", "order_id"))
            val code = firstString(item, listOf("openCode", "pickupCode", "pickup_code", "code"))
            val mailNo = firstString(item, listOf("expCode", "mailNo", "mail_no", "waybillCode"))
            if (orderId.isBlank() && code.isBlank() && mailNo.isBlank()) continue
            val company = firstString(item, listOf("expressName", "expName", "companyName"))
            val address = firstString(item, listOf("addr", "address", "stationName"))
            val shelf = firstString(item, listOf("shelvesNo", "shelfNo", "cellDesc"))
            val storageType = item.optString("storageType")
            val parcel = CourierParcel(
                id = "jlb:${orderId.ifBlank { mailNo.ifBlank { code } }}",
                platform = CourierPlatform.JLB,
                code = code,
                mailNo = mailNo,
                station = address.ifBlank { "近邻宝" },
                address = address,
                title = if (shelf.isBlank()) "近邻宝包裹" else "货架 $shelf",
                company = company.ifBlank { "近邻宝" },
                status = ParcelStatus.AWAITING,
                source = "近邻宝小程序",
                orderId = orderId,
                arrivedAt = firstDate(item, listOf("createTime", "arriveTime", "inTime", "updateTime"))
                    ?: System.currentTimeMillis(),
                raw = item.toString(),
                stationType = if (storageType == "3" || storageType == "4") "柜机" else "货架"
            )
            if (store.upsert(parcel)) added++ else updated++
        }
        store.lastSyncAt = System.currentTimeMillis()
        val message = if (items.isEmpty()) {
            "近邻宝身份码已更新，待取 0 件"
        } else {
            "近邻宝待取 ${items.size} 件 · 新增 $added · 更新 $updated"
        }
        return CourierSyncReport(CourierPlatform.JLB, added, updated, message)
    }

    /** 一键开箱：先查详情拿 stationId，再 cabPickupQuick；15115 自动重开。 */
    fun openJlbBox(parcel: CourierParcel): String {
        jlbSession()
        var orderId = parcel.orderId
        if (orderId.isBlank()) {
            orderId = runCatching { JSONObject(parcel.raw).optString("orderId") }.getOrDefault("")
        }
        if (orderId.isBlank()) throw CourierApiException("缺少近邻宝 orderId，请先同步")
        var stationId = jlbStationId(parcel.raw)
        if (stationId.isBlank()) {
            val info = jlbGet("/order/orderInfo", mapOf("orderId" to orderId))
            stationId = info.optJSONObject("body")?.optString("stationId").orEmpty()
        }
        if (stationId.isBlank()) throw CourierApiException("缺少近邻宝 stationId，请先同步")

        val quick = jlbRawGet(
            "/order/cabPickupQuick",
            mapOf("orderId" to orderId, "stationId" to stationId)
        )
        return when (val code = quick.optInt("code", -1)) {
            0 -> {
                if (jlbCheckOpen(orderId)) "近邻宝箱门已打开"
                else "近邻宝开箱指令已发送，暂未确认箱门状态"
            }
            15115 -> {
                val reopen = jlbRawGet("/order/cabPickupReopen", mapOf("orderId" to orderId))
                if (reopen.optInt("code", -1) == 0) {
                    "近邻宝箱门已重新打开"
                } else {
                    throw CourierApiException(
                        reopen.optString("msg").ifBlank { "近邻宝重新开箱失败（${reopen.optInt("code", -1)}）" }
                    )
                }
            }
            40000, 40001, 40002, 40003 -> throw CourierApiException("近邻宝开箱网络失败（$code），请重试")
            else -> throw CourierApiException(
                quick.optString("msg").ifBlank { "近邻宝开箱失败（$code）" }
            )
        }
    }

    // ---------- MTOP 解析 ----------

    private fun mtopPayload(json: JSONObject): Any? {
        val raw = json.opt("data") ?: return null
        val data = when (raw) {
            is JSONObject -> raw
            is String -> runCatching { JSONObject(raw) }.getOrNull()
            else -> raw
        }
        if (data is JSONObject && data.has("data")) return data.opt("data")
        return data
    }

    private fun findPackageList(node: Any?, depth: Int): List<JSONObject>? {
        if (depth > 5 || node == null || node == JSONObject.NULL) return null
        when (node) {
            is JSONObject -> {
                for (key in PACKAGE_LIST_KEYS) {
                    val value = node.opt(key) ?: continue
                    val direct = asObjectList(value)
                    if (direct != null && direct.isNotEmpty()) return direct
                    val inner = findPackageList(value, depth + 1)
                    if (inner != null) return inner
                }
                var best: List<JSONObject>? = null
                for (key in node.keys()) {
                    val value = node.opt(key)
                    val direct = asObjectList(value)
                    if (direct != null && direct.size > (best?.size ?: 0)) best = direct
                    else {
                        val inner = findPackageList(value, depth + 1)
                        if (inner != null && inner.size > (best?.size ?: 0)) best = inner
                    }
                }
                return best
            }
            is JSONArray -> {
                var best: List<JSONObject>? = null
                for (i in 0 until node.length()) {
                    val inner = findPackageList(node.opt(i), depth + 1)
                    if (inner != null && inner.size > (best?.size ?: 0)) best = inner
                }
                return best
            }
        }
        return null
    }

    private fun asObjectList(value: Any?): List<JSONObject>? {
        val arr = value as? JSONArray ?: return null
        val list = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(obj)
        }
        return list
    }

    private fun firstString(obj: JSONObject, keys: List<String>): String {
        for (key in keys) {
            val value = obj.opt(key) ?: continue
            if (value == JSONObject.NULL) continue
            val text = when (value) {
                is String -> value
                is Number -> value.toString()
                else -> ""
            }.trim()
            if (text.isNotEmpty() && text != "null" && text != "0") return text
        }
        return ""
    }

    private fun stationOf(obj: JSONObject): String {
        for (key in STATION_DICT_KEYS) {
            val nested = obj.optJSONObject(key) ?: continue
            val hit = firstString(nested, STATION_KEYS)
            if (hit.isNotBlank()) return hit
        }
        return firstString(obj, STATION_KEYS)
    }

    private fun firstDate(obj: JSONObject, keys: List<String>): Long? {
        for (key in keys) {
            val value = obj.opt(key) ?: continue
            val date = when (value) {
                is Number -> parseDate(value.toDouble())
                is String -> parseDate(value)
                else -> null
            }
            if (date != null) return date
        }
        return null
    }

    private fun parseDate(value: Any?): Long? = when (value) {
        is Number -> parseDate(value.toDouble())
        is String -> parseDate(value)
        else -> null
    }

    private fun parseDate(value: Double): Long? {
        if (value <= 0) return null
        val millis = if (value > 10_000_000_000) value.toLong() else (value * 1000).toLong()
        val date = Date(millis)
        val year = SimpleDateFormat("yyyy", Locale.CHINA).format(date).toIntOrNull() ?: 0
        return if (year in 2017..2100) millis else null
    }

    private fun parseDate(value: String): Long? {
        val text = value.trim()
        if (text.isEmpty()) return null
        text.toDoubleOrNull()?.let { return parseDate(it) }
        val formats = listOf(
            "yyyy-MM-dd HH:mm:ss.SSS", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd",
            "yyyy/MM/dd HH:mm:ss", "yyyy/MM/dd HH:mm", "yyyy/MM/dd",
            "yyyyMMddHHmmss"
        )
        for (fmt in formats) {
            runCatching {
                val sdf = SimpleDateFormat(fmt, Locale.CHINA)
                sdf.timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                return sdf.parse(text)?.time
            }
        }
        return null
    }

    private fun findIdentityCode(node: Any?, depth: Int): String? {
        if (depth > 6 || node == null || node == JSONObject.NULL) return null
        if (node is String) {
            return node.takeIf { it.matches(Regex("^[A-Z]{2}[0-9A-Z]{8,26}$")) }
        }
        if (node is JSONArray) {
            for (i in 0 until node.length()) {
                findIdentityCode(node.opt(i), depth + 1)?.let { return it }
            }
            return null
        }
        if (node is JSONObject) {
            val preferred = node.keys().asSequence()
                .filter { it.lowercase(Locale.ROOT).contains("code") || it.lowercase(Locale.ROOT).contains("identity") }
                .toList()
            for (key in preferred + node.keys().asSequence().toList()) {
                findIdentityCode(node.opt(key), depth + 1)?.let { return it }
            }
        }
        return null
    }

    private fun findExpireSeconds(node: Any?, depth: Int): Int? {
        if (depth > 6 || node == null || node == JSONObject.NULL) return null
        if (node is JSONObject) {
            for (key in node.keys()) {
                if (key.lowercase(Locale.ROOT).contains("expire")) {
                    val n = node.optDouble(key, 0.0)
                    if (n > 0) return if (n > 1_000_000) (n / 1000).toInt() else n.toInt()
                }
            }
            for (key in node.keys()) {
                findExpireSeconds(node.opt(key), depth + 1)?.let { return it }
            }
        }
        if (node is JSONArray) {
            for (i in 0 until node.length()) {
                findExpireSeconds(node.opt(i), depth + 1)?.let { return it }
            }
        }
        return null
    }

    private fun rsaPkcs1(text: String, spkiBase64: String): String {
        val cleaned = spkiBase64.replace(Regex("[^A-Za-z0-9+/=]"), "")
        val bytes = Base64.decode(cleaned, Base64.DEFAULT)
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return Base64.encodeToString(cipher.doFinal(text.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    companion object {
        private const val MTOP_APP_KEY = "12574478"
        private const val JLB_BASE = "https://yz-api.jinlb.cn/openapi/miniapp/user"
        private const val JLB_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        private const val MTOP_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        private const val FC_BASE = "https://consumer.fcbox.com"
        private const val FC_WEB_BASE = "https://webchatapp.fcbox.com"
        private const val FC_WEB_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Mobile/15E148 MicroMessenger/8.0.50 NetType/WIFI Language/zh_CN"
        private const val FC_OP = "30b2718363204beeae98b7d03a75c3a4"

        private const val SF_BASE = "https://ucmp.sf-express.com"
        private const val SF_APP_ID = "wxapp-valid-0328"
        private const val SF_SIGN_KEY = "2b08f7f6bf564a1dada1570535fd44ba"
        private const val SF_UA =
            "Mozilla/5.0 (iPad; CPU OS 15_4 like Mac OS X) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Mobile/15E148 MicroMessenger/8.0.26 " +
                "NetType/WIFI Language/zh_CN miniProgram/wxd4185d00bf7e08ac"

        private val PACKAGE_LIST_KEYS = listOf(
            "packages", "packageList", "packageInfoList", "packageDataList",
            "list", "datas", "data", "items", "result", "results"
        )
        private val MAIL_KEYS = listOf(
            "mailNo", "mail_no", "waybillCode", "waybill_code", "billCode",
            "bill_code", "expressNo", "express_no", "mailNumber", "trackingNumber", "nu"
        )
        private val CODE_KEYS = listOf(
            "pickupCode", "pickup_code", "takeCode", "take_code", "pickCode",
            "pick_code", "receiveCode", "receive_code", "pickupNum", "pickup_num",
            "stationCode", "station_code", "codeText", "code_text", "code"
        )
        private val STATION_DICT_KEYS = listOf(
            "packageStation", "package_station", "station", "pickupPoint",
            "pickup_point", "stationInfo"
        )
        private val STATION_KEYS = listOf(
            "pointName", "point_name", "stationName", "station_name",
            "pickupPointName", "packageStationName", "name"
        )
        private val COMPANY_KEYS = listOf(
            "cpName", "cp_name", "companyName", "company_name",
            "expressCompanyName", "logisticsName"
        )
        private val TITLE_KEYS = listOf(
            "title", "tradeOrderTitle", "trade_order_title", "goodsTitle",
            "itemTitle", "productName", "tradeTitle", "desc"
        )
        private val STATUS_KEYS = listOf(
            "statusDesc", "status_desc", "statusText", "status_name",
            "stateDesc", "state_desc", "status"
        )
        private val TIME_KEYS = listOf(
            "arriveTime", "arrivedTime", "arrive_time", "arrived_time",
            "gmtModified", "modifyTime", "updateTime", "createTime",
            "mailTime", "sendTime", "takeTime"
        )
    }
}

enum class IdentityKind {
    TAOBAO,
    CAINIAO
}

data class CourierWebResult(
    val added: Int,
    val updated: Int,
    val message: String
)
