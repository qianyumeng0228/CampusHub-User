package com.jmdx.campus.data.courier

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

/**
 * 本地 SQLite：包裹和身份码都只留在本机。
 *
 * 不把 Cookie、短信原文、通知原文写进来；这里只存识别后的取件信息。
 * 旧版本用 SharedPreferences，CourierStore 首次启动会把旧数据迁过来。
 */
class CourierDb(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE,
    null,
    VERSION
) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_PARCELS (
                id TEXT PRIMARY KEY,
                platform TEXT NOT NULL,
                code TEXT NOT NULL DEFAULT '',
                mail_no TEXT NOT NULL DEFAULT '',
                station TEXT NOT NULL DEFAULT '',
                address TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL DEFAULT '',
                company TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL DEFAULT 'AWAITING',
                source TEXT NOT NULL DEFAULT '',
                order_id TEXT NOT NULL DEFAULT '',
                arrived_at INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0,
                raw TEXT NOT NULL DEFAULT '',
                carrier_code TEXT NOT NULL DEFAULT '',
                station_type TEXT NOT NULL DEFAULT '',
                expire_at INTEGER NOT NULL DEFAULT 0,
                fc_cabinet TEXT NOT NULL DEFAULT '',
                fc_box_id TEXT NOT NULL DEFAULT '',
                fc_box_global_row TEXT NOT NULL DEFAULT '',
                fc_post_id TEXT NOT NULL DEFAULT '',
                fc_mobile TEXT NOT NULL DEFAULT '',
                fc_address TEXT NOT NULL DEFAULT '',
                fc_company TEXT NOT NULL DEFAULT '',
                content TEXT NOT NULL DEFAULT '',
                origin_city TEXT NOT NULL DEFAULT '',
                destination TEXT NOT NULL DEFAULT '',
                phone TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_IDENTITIES (
                platform TEXT PRIMARY KEY,
                code TEXT NOT NULL,
                expires_at INTEGER NOT NULL DEFAULT 0,
                detail TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_parcels_status ON $TABLE_PARCELS(status, arrived_at)")
        db.execSQL("CREATE INDEX idx_parcels_platform ON $TABLE_PARCELS(platform)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 增量迁移，不 drop 用户数据。
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $TABLE_PARCELS ADD COLUMN content TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE_PARCELS ADD COLUMN origin_city TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE_PARCELS ADD COLUMN destination TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE_PARCELS ADD COLUMN phone TEXT NOT NULL DEFAULT ''")
            // 旧记录的 title 实际就是顺丰/京东的包裹类型或物品名；近邻宝的 title 是柜号，不能当物品名。
            db.execSQL(
                "UPDATE $TABLE_PARCELS SET content = title " +
                    "WHERE content = '' AND platform != 'jlb' AND title != ''"
            )
            db.execSQL(
                "UPDATE $TABLE_PARCELS SET phone = fc_mobile " +
                    "WHERE phone = '' AND fc_mobile != ''"
            )
        }
    }

    fun parcels(): List<CourierParcel> {
        val result = ArrayList<CourierParcel>()
        readableDatabase.query(
            TABLE_PARCELS,
            null,
            null,
            null,
            null,
            null,
            "CASE WHEN status = 'AWAITING' THEN 0 ELSE 1 END, arrived_at DESC, updated_at DESC"
        ).use { c ->
            while (c.moveToNext()) {
                val platform = CourierPlatform.fromKey(c.getString(c.getColumnIndexOrThrow("platform")))
                    ?: continue
                result.add(
                    CourierParcel(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        platform = platform,
                        code = c.getString(c.getColumnIndexOrThrow("code")).orEmpty(),
                        mailNo = c.getString(c.getColumnIndexOrThrow("mail_no")).orEmpty(),
                        station = c.getString(c.getColumnIndexOrThrow("station")).orEmpty(),
                        address = c.getString(c.getColumnIndexOrThrow("address")).orEmpty(),
                        title = c.getString(c.getColumnIndexOrThrow("title")).orEmpty(),
                        company = c.getString(c.getColumnIndexOrThrow("company")).orEmpty(),
                        status = runCatching {
                            ParcelStatus.valueOf(c.getString(c.getColumnIndexOrThrow("status")))
                        }.getOrDefault(ParcelStatus.AWAITING),
                        source = c.getString(c.getColumnIndexOrThrow("source")).orEmpty(),
                        orderId = c.getString(c.getColumnIndexOrThrow("order_id")).orEmpty(),
                        arrivedAt = c.getLong(c.getColumnIndexOrThrow("arrived_at")),
                        updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at")),
                        raw = c.getString(c.getColumnIndexOrThrow("raw")).orEmpty(),
                        carrierCode = c.getString(c.getColumnIndexOrThrow("carrier_code")).orEmpty(),
                        stationType = c.getString(c.getColumnIndexOrThrow("station_type")).orEmpty(),
                        expireAt = c.getLong(c.getColumnIndexOrThrow("expire_at")),
                        fcCabinet = c.getString(c.getColumnIndexOrThrow("fc_cabinet")).orEmpty(),
                        fcBoxId = c.getString(c.getColumnIndexOrThrow("fc_box_id")).orEmpty(),
                        fcBoxGlobalRow = c.getString(c.getColumnIndexOrThrow("fc_box_global_row")).orEmpty(),
                        fcPostId = c.getString(c.getColumnIndexOrThrow("fc_post_id")).orEmpty(),
                        fcMobile = c.getString(c.getColumnIndexOrThrow("fc_mobile")).orEmpty(),
                        fcAddress = c.getString(c.getColumnIndexOrThrow("fc_address")).orEmpty(),
                        fcCompany = c.getString(c.getColumnIndexOrThrow("fc_company")).orEmpty(),
                        content = c.getString(c.getColumnIndexOrThrow("content")).orEmpty(),
                        originCity = c.getString(c.getColumnIndexOrThrow("origin_city")).orEmpty(),
                        destination = c.getString(c.getColumnIndexOrThrow("destination")).orEmpty(),
                        phone = c.getString(c.getColumnIndexOrThrow("phone")).orEmpty()
                    )
                )
            }
        }
        return result
    }

    fun replaceParcels(list: List<CourierParcel>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(TABLE_PARCELS, null, null)
            list.forEach { p ->
                writableDatabase.insertWithOnConflict(
                    TABLE_PARCELS,
                    null,
                    parcelValues(p),
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun clearParcels() {
        writableDatabase.delete(TABLE_PARCELS, null, null)
    }

    fun parcelCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM $TABLE_PARCELS",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun identity(platform: CourierPlatform): CourierIdentity? {
        readableDatabase.query(
            TABLE_IDENTITIES,
            null,
            "platform = ?",
            arrayOf(platform.key),
            null,
            null,
            null,
            "1"
        ).use { c ->
            if (!c.moveToFirst()) return null
            return CourierIdentity(
                platform = platform,
                code = c.getString(c.getColumnIndexOrThrow("code")).orEmpty(),
                expiresAt = c.getLong(c.getColumnIndexOrThrow("expires_at")),
                detail = c.getString(c.getColumnIndexOrThrow("detail")).orEmpty(),
                source = c.getString(c.getColumnIndexOrThrow("source")).orEmpty()
            )
        }
    }

    fun saveIdentity(identity: CourierIdentity) {
        writableDatabase.insertWithOnConflict(
            TABLE_IDENTITIES,
            null,
            ContentValues().apply {
                put("platform", identity.platform.key)
                put("code", identity.code)
                put("expires_at", identity.expiresAt)
                put("detail", identity.detail)
                put("source", identity.source)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun removeIdentity(platform: CourierPlatform) {
        writableDatabase.delete(TABLE_IDENTITIES, "platform = ?", arrayOf(platform.key))
    }

    fun hasAnyIdentity(): Boolean = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM $TABLE_IDENTITIES",
        null
    ).use { if (it.moveToFirst()) it.getInt(0) > 0 else false }

    private fun parcelValues(p: CourierParcel) = ContentValues().apply {
        put("id", p.id)
        put("platform", p.platform.key)
        put("code", p.code)
        put("mail_no", p.mailNo)
        put("station", p.station)
        put("address", p.address)
        put("title", p.title)
        put("company", p.company)
        put("status", p.status.name)
        put("source", p.source)
        put("order_id", p.orderId)
        put("arrived_at", p.arrivedAt)
        put("updated_at", p.updatedAt)
        put("raw", p.raw)
        put("carrier_code", p.carrierCode)
        put("station_type", p.stationType)
        put("expire_at", p.expireAt)
        put("fc_cabinet", p.fcCabinet)
        put("fc_box_id", p.fcBoxId)
        put("fc_box_global_row", p.fcBoxGlobalRow)
        put("fc_post_id", p.fcPostId)
        put("fc_mobile", p.fcMobile)
        put("fc_address", p.fcAddress)
        put("fc_company", p.fcCompany)
        put("content", p.content)
        put("origin_city", p.originCity)
        put("destination", p.destination)
        put("phone", p.phone)
    }

    companion object {
        private const val DATABASE = "courier_hub.db"
        private const val VERSION = 2
        private const val TABLE_PARCELS = "parcels"
        private const val TABLE_IDENTITIES = "identities"
    }
}
