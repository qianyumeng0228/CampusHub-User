package com.jmdx.campus.data.courier

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * 监听系统新短信，自动识别快递取件码。
 * 只处理能解析出取件码/运单号的短信，原文不落盘。
 */
class CourierSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return
        val body = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        val address = messages.firstOrNull()?.originatingAddress.orEmpty()
        val date = messages.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
        val parcel = CourierParser.parseSms(address, body, date) ?: return
        val store = CourierStore(context.applicationContext)
        store.upsert(parcel)
        store.smsEnabled = true
        context.sendBroadcast(
            Intent(ACTION_SMS_PARCEL).setPackage(context.packageName)
        )
    }

    companion object {
        const val ACTION_SMS_PARCEL = "com.jmdx.campus.action.SMS_PARCEL"
    }
}
