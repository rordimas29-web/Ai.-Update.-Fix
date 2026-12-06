package id.pkai.keyboard.data

import android.content.Context
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

/** Memeriksa apakah PKAI sudah diaktifkan / dipilih sebagai keyboard Android. */
object KeyboardStatus {

    fun isEnabled(ctx: Context): Boolean {
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == ctx.packageName }
    }

    fun isDefault(ctx: Context): Boolean {
        val id = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: return false
        return id.startsWith(ctx.packageName + "/")
    }

    fun describe(ctx: Context): String = when {
        isDefault(ctx) -> "Aktif & sedang dipakai"
        isEnabled(ctx) -> "Aktif, belum dipilih"
        else -> "Belum diaktifkan"
    }
}
