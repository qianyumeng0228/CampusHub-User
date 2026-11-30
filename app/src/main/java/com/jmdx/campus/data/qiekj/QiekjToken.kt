package com.jmdx.campus.data.qiekj

import android.content.Context
import java.io.File

/**
 * 胖乖生活登录 token 来源链：
 *  1) App 私有文件 files/qiekj_token.txt（adb run-as 预置 / 手动粘贴保存）
 *  2) SharedPreferences 缓存
 *  3) su 读胖乖 App MMKV（/data/data/com.qiekj.user/files/mmkv/mmkv.default）
 *
 * 新注册的 API token 调 /goods/normal/skus 会返回“未登录”，必须用胖乖 App 内真实登录 token。
 */
object QiekjToken {

    private const val MMKV_PATH = "/data/data/com.qiekj.user/files/mmkv/mmkv.default"
    private const val PREF = "qiekj"
    private const val KEY = "token"

    private val TOKEN_REGEX = Regex("token[\\x00-\\x20]+([a-f0-9]{32})")
    private val HEX32 = Regex("([a-f0-9]{32})")

    fun read(context: Context): String? {
        // 1) 私有文件
        runCatching {
            val f = File(context.filesDir, "qiekj_token.txt")
            if (f.isFile) {
                val t = f.readText().trim()
                if (t.length == 32) return t
            }
        }
        // 2) 缓存
        runCatching {
            val t = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
            if (!t.isNullOrBlank() && t.length == 32) return t
        }
        // 3) su 读胖乖 MMKV（需在 KernelSU 里给本 App 授权 root）
        for (su in listOf("su", "/system/bin/su", "/debug_ramdisk/su", "/data/adb/ksu/bin/su")) {
            runCatching {
                val p = Runtime.getRuntime().exec(arrayOf(su, "-c", "cat $MMKV_PATH"))
                val bytes = p.inputStream.readBytes()
                val code = p.waitFor()
                if (code == 0) parse(bytes)?.let {
                    save(context, it)
                    return it
                }
            }
        }
        return null
    }

    fun save(context: Context, token: String) {
        runCatching {
            context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, token.trim()).apply()
        }
        runCatching {
            File(context.filesDir, "qiekj_token.txt").writeText(token.trim())
        }
    }

    private fun parse(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val text = String(bytes, Charsets.ISO_8859_1)
        TOKEN_REGEX.find(text)?.groupValues?.get(1)?.let { return it }
        return HEX32.findAll(text).map { it.groupValues[1] }.toList().lastOrNull()
    }
}
