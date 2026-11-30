package com.jmdx.campus.data.bodytest

import android.content.Context

object BodyTestStore {
    private const val PREF = "bodytest"
    private const val KEY = "StudentSessionId"
    private const val LOGGED_OUT = "logged_out"

    fun get(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()

    fun save(context: Context, sessionId: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, sessionId)
            .putBoolean(LOGGED_OUT, false)
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .remove(KEY)
            .putBoolean(LOGGED_OUT, true)
            .apply()
    }

    fun isLoggedOut(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(LOGGED_OUT, false)
}
