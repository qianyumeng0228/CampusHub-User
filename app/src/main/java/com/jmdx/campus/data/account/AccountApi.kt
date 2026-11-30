package com.jmdx.campus.data.account

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AccountApi {
    private const val BASE = "https://shizukux-hw.xiaoyuanqiang.xyz/account"

    data class Session(
        val token: String,
        val email: String,
        val plan: String = "free",
        val active: Boolean = false,
        val expiresAt: Long = 0,
    )

    private fun post(path: String, payload: JSONObject, token: String = ""): JSONObject {
        val conn = (URL("$BASE/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val text = (if (conn.responseCode >= 400) conn.errorStream else conn.inputStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return runCatching { JSONObject(text) }.getOrElse { JSONObject().put("error", "网络异常") }
    }

    fun register(email: String, password: String): JSONObject =
        post("register", JSONObject().put("email", email).put("password", password))

    fun verify(email: String, code: String): JSONObject =
        post("verify", JSONObject().put("email", email).put("code", code))

    fun login(email: String, password: String): JSONObject =
        post("login", JSONObject().put("email", email).put("password", password))

    fun forgot(email: String): JSONObject =
        post("forgot", JSONObject().put("email", email))

    fun reset(email: String, code: String, password: String): JSONObject =
        post("reset", JSONObject().put("email", email).put("code", code).put("password", password))

    fun logout(token: String): JSONObject = post("logout", JSONObject(), token)

    fun membership(token: String): JSONObject = get("membership", token)

    fun plans(): JSONObject = get("plans", "")

    fun startTrial(token: String): JSONObject = post("membership/trial", JSONObject(), token)

    fun redeem(token: String, code: String): JSONObject =
        post("membership/redeem", JSONObject().put("code", code), token)

    private fun get(path: String, token: String): JSONObject {
        val conn = (URL("$BASE/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("Authorization", "Bearer $token")
        }
        val text = (if (conn.responseCode >= 400) conn.errorStream else conn.inputStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return runCatching { JSONObject(text) }.getOrElse { JSONObject().put("error", "网络异常") }
    }

    fun me(token: String): JSONObject {
        val conn = (URL("$BASE/me").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("Authorization", "Bearer $token")
        }
        val text = (if (conn.responseCode >= 400) conn.errorStream else conn.inputStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return runCatching { JSONObject(text) }.getOrElse { JSONObject() }
    }
}

object AccountStore {
    private const val PREFS = "campus_account"
    private const val KEY_TOKEN = "token"
    private const val KEY_EMAIL = "email"
    private const val KEY_PLAN = "plan"
    private const val KEY_ACTIVE = "active"
    private const val KEY_EXPIRES = "expires"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun token(context: Context): String = prefs(context).getString(KEY_TOKEN, "").orEmpty()
    fun email(context: Context): String = prefs(context).getString(KEY_EMAIL, "").orEmpty()
    fun plan(context: Context): String = prefs(context).getString(KEY_PLAN, "free").orEmpty()
    fun active(context: Context): Boolean = prefs(context).getBoolean(KEY_ACTIVE, false)
    fun expiresAt(context: Context): Long = prefs(context).getLong(KEY_EXPIRES, 0L)

    fun save(context: Context, session: AccountApi.Session) {
        prefs(context).edit()
            .putString(KEY_TOKEN, session.token)
            .putString(KEY_EMAIL, session.email)
            .putString(KEY_PLAN, session.plan)
            .putBoolean(KEY_ACTIVE, session.active)
            .putLong(KEY_EXPIRES, session.expiresAt)
            .apply()
    }

    fun updateMembership(context: Context, plan: String, active: Boolean, expiresAt: Long) {
        prefs(context).edit().putString(KEY_PLAN, plan).putBoolean(KEY_ACTIVE, active).putLong(KEY_EXPIRES, expiresAt).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
