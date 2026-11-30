package com.jmdx.campus.data.courier

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 拼多多 App 已登录时，从它的 WebView Cookie 库读取 m.pinduoduo.net 的登录态。
 *
 * 只在用户主动点“读取登录态”时执行；需要手机已 root，并且 Magisk/管理器给本应用授权。
 * Cookie 只写入本机 SharedPreferences，用来打开拼多多官方的身份码 H5，不对外发送。
 */
object PddCookieImporter {

    private const val APP_COOKIE_DB = "/data/data/com.xunmeng.pinduoduo/app_webview/Default/Cookies"

    fun import(context: Context): String {
        val cache = File(context.cacheDir, "pdd_app_cookies.db")
        if (cache.exists()) cache.delete()
        val src = APP_COOKIE_DB
        val dst = cache.absolutePath
        val command = "cp '$src' '$dst' && chmod 644 '$dst'"
        val su = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su")
            .firstOrNull { File(it).exists() } ?: "su"
        val process = ProcessBuilder(su, "-c", command)
            .redirectErrorStream(true)
            .start()
        val finished = process.waitFor(8, TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            throw IllegalStateException("读取拼多多登录态超时")
        }
        if (process.exitValue() != 0 || !cache.exists() || cache.length() < 1024) {
            throw IllegalStateException("没有 root 权限，或拼多多没有可读取的登录态")
        }

        val db = SQLiteDatabase.openDatabase(dst, null, SQLiteDatabase.OPEN_READONLY)
        val pairs = linkedMapOf<String, String>()
        db.rawQuery(
            "select name,value from cookies " +
                "where host_key in ('.pinduoduo.net','m.pinduoduo.net','m-ipv6.pinduoduo.net') " +
                "and value is not null and length(value)>0",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0).orEmpty()
                val value = cursor.getString(1).orEmpty()
                if (name.isBlank() || value.isBlank()) continue
                if (name.startsWith("__Secure-") || name.startsWith("__Host-")) continue
                pairs[name] = value
            }
        }
        db.close()
        cache.delete()
        if (pairs.keys.none { it == "PDDAccessToken" || it == "pdd_user_id" }) {
            throw IllegalStateException("拼多多登录态里没有用户凭证，请先在拼多多 App 登录")
        }
        return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }
}
