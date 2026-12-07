package com.jmdx.campus.data.courier

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils

/**
 * 可选的通知读取：顺丰等平台已经改成 App 推送，不再发短信。
 *
 * 只处理标题/正文里带“快递、取件、驿站、柜、单号”等关键词的通知；
 * 原文只在本机内存中解析，落盘的是聚合后的取件码。
 */
class CourierNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        val title = textOf(notification, Notification.EXTRA_TITLE)
        val body = textOf(notification, Notification.EXTRA_TEXT)
        val merged = "$title\n$body"
        if (merged.isBlank()) return
        if (!likelyCourier(merged)) return
        val parcel = CourierParser.parseNotification(
            packageName = pkg,
            title = title,
            text = body,
            date = sbn.postTime
        ) ?: return
        CourierStore(applicationContext).also { store ->
            store.upsert(parcel)
            store.notificationsEnabled = true
        }
    }

    private fun textOf(notification: Notification, key: String): String {
        val extra = notification.extras ?: return ""
        val value = extra.getCharSequence(key) ?: return ""
        return value.toString().trim()
    }

    private fun likelyCourier(text: String): Boolean {
        val words = listOf(
            "快递", "包裹", "取件", "取货", "驿站", "丰巢", "近邻宝",
            "菜鸟", "京东", "顺丰", "拼多多", "多多", "德邦", "妈妈驿站",
            "兔喜", "中通", "圆通", "柜", "单号", "运单"
        )
        return words.any { text.contains(it, ignoreCase = true) }
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, CourierNotificationListener::class.java)
                .flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            return enabled.split(':').any { TextUtils.equals(it, expected) }
        }
    }
}
