package id.pkai.keyboard.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Penyimpanan pengaturan PKAI. Dipakai bersama oleh aplikasi dan keyboard
 * (keduanya berjalan di proses yang sama).
 */
object Prefs {
    const val FILE = "pkai_prefs"
    const val KEY_AI_ENABLED = "ai_enabled"
    const val KEY_BACKEND_URL = "backend_url"
    const val KEY_TOKEN = "app_token"
    const val KEY_VIBRATE = "vibrate"
    const val KEY_LAST_MODEL = "last_model"
    const val KEY_LAST_CHECK = "last_check"
    const val DEFAULT_BACKEND_URL = "https://ai-brcy.vercel.app"

    fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isAiEnabled(ctx: Context) = sp(ctx).getBoolean(KEY_AI_ENABLED, false)
    fun setAiEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(KEY_AI_ENABLED, v).apply()

    fun backendUrl(ctx: Context) = sp(ctx).getString(KEY_BACKEND_URL, DEFAULT_BACKEND_URL) ?: DEFAULT_BACKEND_URL
    fun setBackendUrl(ctx: Context, v: String) = sp(ctx).edit().putString(KEY_BACKEND_URL, v).apply()

    fun token(ctx: Context) = sp(ctx).getString(KEY_TOKEN, "") ?: ""
    fun setToken(ctx: Context, v: String) = sp(ctx).edit().putString(KEY_TOKEN, v).apply()

    fun vibrate(ctx: Context) = sp(ctx).getBoolean(KEY_VIBRATE, true)
    fun setVibrate(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(KEY_VIBRATE, v).apply()

    fun lastModel(ctx: Context) = sp(ctx).getString(KEY_LAST_MODEL, "") ?: ""
    fun setLastModel(ctx: Context, v: String) = sp(ctx).edit().putString(KEY_LAST_MODEL, v).apply()

    fun lastCheck(ctx: Context) = sp(ctx).getString(KEY_LAST_CHECK, "") ?: ""
    fun setLastCheck(ctx: Context, v: String) = sp(ctx).edit().putString(KEY_LAST_CHECK, v).apply()
}
