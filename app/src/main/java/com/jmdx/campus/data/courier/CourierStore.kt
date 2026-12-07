package com.jmdx.campus.data.courier

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 只存本机：包裹、取件码、身份码、平台登录态都不上传服务器。
 *
 * 包裹和身份码在 SQLite；Cookie / 企业接口配置在应用私有 SharedPreferences。
 * 卸载应用即清除，不写日志、不导出。
 */
class CourierStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val db = CourierDb(appContext)

    init {
        migrateFromPrefs()
    }

    // ---------- 包裹 ----------

    fun parcels(): List<CourierParcel> = db.parcels()

    fun awaiting(): List<CourierParcel> = parcels().filter { it.status == ParcelStatus.AWAITING }

    fun counts(platform: CourierPlatform? = null): CourierCounts {
        val list = parcels().filter { platform == null || it.platform == platform }
        return CourierCounts(
            awaiting = list.count { it.status == ParcelStatus.AWAITING },
            transit = list.count { it.status == ParcelStatus.TRANSIT },
            picked = list.count { it.status == ParcelStatus.PICKED }
        )
    }

    /** 返回 true 表示新增，false 表示更新。 */
    @Synchronized
    fun upsert(parcel: CourierParcel): Boolean {
        val list = parcels().toMutableList()
        val index = list.indexOfFirst { existing ->
            (parcel.orderId.isNotBlank() && existing.orderId == parcel.orderId) ||
                (parcel.mailNo.isNotBlank() && existing.mailNo == parcel.mailNo) ||
                (parcel.code.isNotBlank() && existing.platform == parcel.platform && existing.code == parcel.code) ||
                existing.id == parcel.id
        }
        if (index < 0) {
            list.add(parcel)
            persist(list)
            return true
        }
        val old = list[index]
        val merged = old.copy(
            platform = parcel.platform,
            code = parcel.code.ifBlank { old.code },
            mailNo = parcel.mailNo.ifBlank { old.mailNo },
            station = parcel.station.ifBlank { old.station },
            address = parcel.address.ifBlank { old.address },
            title = parcel.title.ifBlank { old.title },
            company = parcel.company.ifBlank { old.company },
            status = mergeStatus(old.status, parcel.status),
            source = parcel.source.ifBlank { old.source },
            orderId = parcel.orderId.ifBlank { old.orderId },
            arrivedAt = if (old.arrivedAt <= 0) parcel.arrivedAt else old.arrivedAt,
            updatedAt = System.currentTimeMillis(),
            raw = parcel.raw.ifBlank { old.raw },
            carrierCode = parcel.carrierCode.ifBlank { old.carrierCode },
            stationType = parcel.stationType.ifBlank { old.stationType },
            expireAt = if (parcel.expireAt > 0) parcel.expireAt else old.expireAt,
            fcCabinet = parcel.fcCabinet.ifBlank { old.fcCabinet },
            fcBoxId = parcel.fcBoxId.ifBlank { old.fcBoxId },
            fcBoxGlobalRow = parcel.fcBoxGlobalRow.ifBlank { old.fcBoxGlobalRow },
            fcPostId = parcel.fcPostId.ifBlank { old.fcPostId },
            fcMobile = parcel.fcMobile.ifBlank { old.fcMobile },
            fcAddress = parcel.fcAddress.ifBlank { old.fcAddress },
            fcCompany = parcel.fcCompany.ifBlank { old.fcCompany },
            content = parcel.content.ifBlank { old.content },
            originCity = parcel.originCity.ifBlank { old.originCity },
            destination = parcel.destination.ifBlank { old.destination },
            phone = parcel.phone.ifBlank { old.phone }
        )
        list[index] = merged
        persist(list)
        return false
    }

    @Synchronized
    fun markPicked(id: String) {
        val list = parcels().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) {
            list[i] = list[i].copy(status = ParcelStatus.PICKED, updatedAt = System.currentTimeMillis())
            persist(list)
        }
    }

    @Synchronized
    fun updateParcel(parcel: CourierParcel) {
        val list = parcels().toMutableList()
        val i = list.indexOfFirst { it.id == parcel.id }
        if (i >= 0) {
            list[i] = parcel.copy(updatedAt = System.currentTimeMillis())
            persist(list)
        }
    }

    @Synchronized
    fun remove(id: String) {
        val list = parcels().filterNot { it.id == id }
        persist(list)
    }

    @Synchronized
    fun clearParcels() {
        db.clearParcels()
    }

    private fun persist(list: List<CourierParcel>) {
        db.replaceParcels(list)
    }

    private fun mergeStatus(old: ParcelStatus, new: ParcelStatus): ParcelStatus {
        if (old == ParcelStatus.PICKED) return old
        if (new == ParcelStatus.PICKED) return new
        if (new == ParcelStatus.AWAITING) return new
        return old
    }

    // ---------- 身份码 ----------

    fun identity(platform: CourierPlatform): CourierIdentity? = db.identity(platform)

    fun saveIdentity(identity: CourierIdentity) {
        db.saveIdentity(identity)
    }

    fun removeIdentity(platform: CourierPlatform) {
        db.removeIdentity(platform)
    }

    // ---------- 平台登录态 ----------

    fun cookie(platform: CourierPlatform): String =
        prefs.getString("cookie_${platform.key}", "").orEmpty()

    fun saveCookie(platform: CourierPlatform, cookie: String) {
        prefs.edit().putString("cookie_${platform.key}", cookie).apply()
    }

    fun clearCookie(platform: CourierPlatform) {
        prefs.edit().remove("cookie_${platform.key}").apply()
        if (platform == CourierPlatform.FC) {
            prefs.edit()
                .remove("fc_token").remove("fc_mobile").remove("fc_flag")
                .remove("fc_uauth").remove("fc_pending").remove("fc_ip")
                .remove("fc_uid").remove("fc_api").apply()
        }
    }

    fun hasCookie(platform: CourierPlatform): Boolean = cookie(platform).isNotBlank()

    // ---------- 近邻宝小程序 ----------

    var jlbSession: String
        get() = prefs.getString("jlb_session_id", "").orEmpty()
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove("jlb_session_id").apply()
            } else {
                prefs.edit().putString("jlb_session_id", value).apply()
            }
        }

    fun hasJlb(): Boolean = jlbSession.isNotBlank()

    fun clearJlb() {
        prefs.edit().remove("jlb_session_id").apply()
    }

    // ---------- 顺丰小程序 ----------

    var sfSuuid: String
        get() = prefs.getString("sf_suuid", "").orEmpty()
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove("sf_suuid").apply()
            } else {
                prefs.edit().putString("sf_suuid", value).apply()
            }
        }

    var sfMobile: String
        get() = prefs.getString("sf_mobile", "").orEmpty()
        set(value) {
            prefs.edit().putString("sf_mobile", value.filter { it.isDigit() }).apply()
        }

    var sfDeviceId: String
        get() = prefs.getString("sf_device_id", "").orEmpty()
        set(value) {
            prefs.edit().putString("sf_device_id", value).apply()
        }

    fun hasSf(): Boolean = sfSuuid.isNotBlank()

    fun clearSf() {
        prefs.edit().remove("sf_suuid").remove("sf_mobile").apply()
    }

    fun fcToken(): String = prefs.getString("fc_token", "").orEmpty()
    fun fcMobile(): String = prefs.getString("fc_mobile", "").orEmpty()
    fun fcUid(): String = prefs.getString("fc_uid", "").orEmpty()
    fun fcApi(): String = prefs.getString("fc_api", "").orEmpty()
    fun fcFlag(): String = prefs.getString("fc_flag", "").orEmpty()
    fun fcUauth(): String = prefs.getString("fc_uauth", "").orEmpty()
    fun fcPending(): String = prefs.getString("fc_pending", "").orEmpty()
    fun fcIp(): String = prefs.getString("fc_ip", "").orEmpty()

    fun saveFengchao(
        token: String,
        mobile: String,
        flag: String = fcFlag(),
        uauth: String = fcUauth()
    ) {
        prefs.edit()
            .putString("fc_token", token)
            .putString("fc_mobile", mobile)
            .putString("fc_flag", flag)
            .putString("fc_uauth", uauth)
            .putString("fc_api", "consumer")
            .apply()
    }

    fun saveFengchaoWechat(token: String, mobile: String, uid: String) {
        prefs.edit()
            .putString("fc_token", token)
            .putString("fc_mobile", mobile)
            .putString("fc_uid", uid)
            .putString("fc_api", "wechat")
            .remove("fc_flag")
            .remove("fc_uauth")
            .apply()
    }

    fun saveFcPending(json: String, ip: String) {
        prefs.edit().putString("fc_pending", json).putString("fc_ip", ip).apply()
    }

    fun clearFcPending() {
        prefs.edit().remove("fc_pending").remove("fc_ip").apply()
    }

    fun hasFengchao(): Boolean = fcToken().isNotBlank()

    // ---------- 企业接口（快递100 / 快递鸟） ----------

    var enterpriseProvider: String
        get() = prefs.getString("enterprise_provider", "").orEmpty()
        set(value) = prefs.edit().putString("enterprise_provider", value).apply()

    var enterpriseKey: String
        get() = prefs.getString("enterprise_key", "").orEmpty()
        set(value) = prefs.edit().putString("enterprise_key", value).apply()

    var enterpriseSecret: String
        get() = prefs.getString("enterprise_secret", "").orEmpty()
        set(value) = prefs.edit().putString("enterprise_secret", value).apply()

    var enterpriseCustomer: String
        get() = prefs.getString("enterprise_customer", "").orEmpty()
        set(value) = prefs.edit().putString("enterprise_customer", value).apply()

    var enterpriseCallback: String
        get() = prefs.getString("enterprise_callback", "").orEmpty()
        set(value) = prefs.edit().putString("enterprise_callback", value).apply()

    fun hasEnterprise(): Boolean =
        enterpriseProvider.isNotBlank() && enterpriseKey.isNotBlank() &&
            (enterpriseSecret.isNotBlank() || enterpriseCustomer.isNotBlank())

    // ---------- 设置 ----------

    var smsEnabled: Boolean
        get() = prefs.getBoolean("sms_enabled", false)
        set(value) = prefs.edit().putBoolean("sms_enabled", value).apply()

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean("notifications_enabled", false)
        set(value) = prefs.edit().putBoolean("notifications_enabled", value).apply()

    var lastSyncAt: Long
        get() = prefs.getLong("last_sync_at", 0L)
        set(value) = prefs.edit().putLong("last_sync_at", value).apply()

    // ---------- 旧 SharedPreferences 迁移 ----------

    private fun migrateFromPrefs() {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        runCatching {
            if (db.parcelCount() == 0) {
                val raw = prefs.getString(KEY_PARCELS, null)
                if (!raw.isNullOrBlank()) {
                    val arr = JSONArray(raw)
                    val list = (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.let(::parseLegacyParcel)
                    }
                    if (list.isNotEmpty()) db.replaceParcels(list)
                }
            }
            if (!db.hasAnyIdentity()) {
                val raw = prefs.getString(KEY_IDENTITIES, null)
                if (!raw.isNullOrBlank()) {
                    val obj = JSONObject(raw)
                    for (platform in CourierPlatform.entries) {
                        val item = obj.optJSONObject(platform.key) ?: continue
                        val code = item.optString("code")
                        if (code.isBlank()) continue
                        db.saveIdentity(
                            CourierIdentity(
                                platform = platform,
                                code = code,
                                expiresAt = item.optLong("expiresAt", 0L),
                                detail = item.optString("detail"),
                                source = item.optString("source")
                            )
                        )
                    }
                }
            }
            // 迁移成功后清掉旧副本；以后清空包裹不会被旧数据复活。
            prefs.edit()
                .putBoolean(KEY_MIGRATED, true)
                .remove(KEY_PARCELS)
                .remove(KEY_IDENTITIES)
                .apply()
        }
    }

    private fun parseLegacyParcel(o: JSONObject): CourierParcel? {
        val platform = CourierPlatform.fromKey(o.optString("platform")) ?: return null
        return CourierParcel(
            id = o.optString("id", UUID.randomUUID().toString()),
            platform = platform,
            code = o.optString("code"),
            mailNo = o.optString("mailNo"),
            station = o.optString("station"),
            address = o.optString("address"),
            title = o.optString("title"),
            company = o.optString("company"),
            status = runCatching { ParcelStatus.valueOf(o.optString("status")) }
                .getOrDefault(ParcelStatus.AWAITING),
            source = o.optString("source"),
            orderId = o.optString("orderId"),
            arrivedAt = o.optLong("arrivedAt", 0L),
            updatedAt = o.optLong("updatedAt", 0L),
            raw = o.optString("raw"),
            carrierCode = o.optString("carrierCode"),
            stationType = o.optString("stationType"),
            expireAt = o.optLong("expireAt", 0L),
            fcCabinet = o.optString("fcCabinet"),
            fcBoxId = o.optString("fcBoxId"),
            fcBoxGlobalRow = o.optString("fcBoxGlobalRow"),
            fcPostId = o.optString("fcPostId"),
            fcMobile = o.optString("fcMobile"),
            fcAddress = o.optString("fcAddress"),
            fcCompany = o.optString("fcCompany")
        )
    }

    companion object {
        private const val PREFS = "courier_hub"
        private const val KEY_PARCELS = "parcels"
        private const val KEY_IDENTITIES = "identities"
        private const val KEY_MIGRATED = "migrated_to_sqlite"
    }
}
