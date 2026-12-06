package id.pkai.keyboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import id.pkai.keyboard.R

/** Activity dasar: menangani inset layar (Android 15 edge-to-edge), header, dan transisi. */
abstract class BaseActivity : Activity() {

    override fun setContentView(layoutResID: Int) {
        super.setContentView(layoutResID)
        applySystemInsets()
    }

    /**
     * View yang diberi padding sesuai status bar / navigation bar.
     * Default: seluruh konten. MainActivity menimpanya agar video tetap fullscreen.
     */
    protected open fun insetsTarget(): View? = findViewById(android.R.id.content)

    private fun applySystemInsets() {
        val content = insetsTarget() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            content.setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                insets
            }
            content.requestApplyInsets()
        }
    }

    /** Menyiapkan header dengan tombol kembali. */
    protected fun setupHeader(title: String) {
        findViewById<TextView>(R.id.tvHeaderTitle)?.text = title
        findViewById<ImageView>(R.id.btnBack)?.setOnClickListener { finish() }
    }

    protected fun open(cls: Class<*>, extra: Pair<String, String>? = null) {
        val i = Intent(this, cls)
        if (extra != null) i.putExtra(extra.first, extra.second)
        startActivity(i)
    }

    protected fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    protected fun dialog(title: String, message: String, positive: String = "OK", onPositive: (() -> Unit)? = null) {
        val b = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(positive) { _, _ -> onPositive?.invoke() }
        if (onPositive != null) b.setNegativeButton("Batal", null)
        b.show()
    }
}
