package com.jmdx.campus.data.courier

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import java.util.concurrent.TimeUnit

/**
 * 只读最近 90 天的收件箱，识别快递短信。
 * 不要求用户把 App 设成默认短信应用；没有权限时由页面引导授权。
 */
class CourierSmsReader(private val context: Context) {

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasReceivePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun importRecent(store: CourierStore, days: Long = 90): Int {
        if (!hasPermission()) throw SecurityException("没有读取短信权限")
        val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days)
        var added = 0
        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE
        )
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            projection,
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(since.toString()),
            "${Telephony.Sms.DATE} DESC"
        )?.use { cursor ->
            val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
            var count = 0
            while (cursor.moveToNext() && count < 1000) {
                count++
                val address = cursor.getString(addressIdx).orEmpty()
                val body = cursor.getString(bodyIdx).orEmpty()
                val date = cursor.getLong(dateIdx)
                val parcel = CourierParser.parseSms(address, body, date) ?: continue
                if (store.upsert(parcel)) added++
            }
        }
        return added
    }
}
