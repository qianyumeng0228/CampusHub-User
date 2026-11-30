package com.jmdx.campus.data.stailin

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class StailinAccount(
    val token: String,
    val name: String,
    val studentId: String,
    val stationName: String,
)

/** 本机保存多个斯泰麟账号，token 只存在本机。 */
object StailinStore {
    private const val PREFS = "campus_stailin"
    private const val KEY_TOKEN = "token"
    private const val KEY_ACCOUNTS = "accounts"

    const val MINI_SHARE_TEXT = "#小程序://斯泰麟运动/TH57lVZDxhA4Yde"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun token(context: Context): String =
        prefs(context).getString(KEY_TOKEN, "").orEmpty().trim()

    fun saveToken(context: Context, token: String) {
        prefs(context).edit().putString(KEY_TOKEN, token.trim()).apply()
    }

    fun accounts(context: Context): List<StailinAccount> {
        val raw = prefs(context).getString(KEY_ACCOUNTS, "").orEmpty()
        val result = mutableListOf<StailinAccount>()
        if (raw.isNotBlank()) {
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val t = o.optString("token")
                    if (t.isNotBlank()) {
                        result.add(
                            StailinAccount(
                                token = t,
                                name = o.optString("name"),
                                studentId = o.optString("studentId"),
                                stationName = o.optString("stationName"),
                            )
                        )
                    }
                }
            }
        }
        val active = token(context)
        if (result.isEmpty() && active.isNotBlank()) {
            result.add(StailinAccount(active, "", "", ""))
        }
        return result
    }

    fun upsertAccount(context: Context, account: StailinAccount) {
        if (account.token.isBlank()) return
        val list = accounts(context).filter { it.token != account.token }.toMutableList()
        list.add(account)
        saveAccounts(context, list)
    }

    fun setActive(context: Context, token: String) {
        if (token.isNotBlank()) saveToken(context, token)
    }

    fun removeAccount(context: Context, token: String) {
        val remaining = accounts(context).filter { it.token != token }
        saveAccounts(context, remaining)
        if (this.token(context) == token) {
            if (remaining.isNotEmpty()) saveToken(context, remaining.first().token)
            else prefs(context).edit().remove(KEY_TOKEN).apply()
        }
    }

    fun clearToken(context: Context) {
        prefs(context).edit().remove(KEY_TOKEN).apply()
    }

    private fun saveAccounts(context: Context, list: List<StailinAccount>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("token", it.token)
                    .put("name", it.name)
                    .put("studentId", it.studentId)
                    .put("stationName", it.stationName)
            )
        }
        prefs(context).edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }
}
