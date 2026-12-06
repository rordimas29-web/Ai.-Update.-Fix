package id.pkai.keyboard.ui

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import id.pkai.keyboard.R
import id.pkai.keyboard.data.ApiClient
import id.pkai.keyboard.data.Bg
import id.pkai.keyboard.data.Prefs

/** Pengaturan: URL backend, token aplikasi, dan getaran keyboard. */
class SettingsActivity : BaseActivity() {

    private lateinit var etUrl: EditText
    private lateinit var etToken: EditText
    private lateinit var swVibrate: Switch
    private lateinit var tvResult: TextView
    private lateinit var btnTest: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setupHeader(getString(R.string.settings_title))

        etUrl = findViewById(R.id.etUrl)
        etToken = findViewById(R.id.etToken)
        swVibrate = findViewById(R.id.swVibrate)
        tvResult = findViewById(R.id.tvTestResult)
        btnTest = findViewById(R.id.btnTest)

        etUrl.setText(Prefs.backendUrl(this))
        etToken.setText(Prefs.token(this))
        swVibrate.isChecked = Prefs.vibrate(this)

        findViewById<Button>(R.id.btnSave).setOnClickListener { save(showToast = true) }
        btnTest.setOnClickListener { if (save(showToast = false)) test() }
    }

    /** Menyimpan pengaturan. Mengembalikan false jika URL tidak valid. */
    private fun save(showToast: Boolean): Boolean {
        val raw = etUrl.text.toString()
        val url = ApiClient.normalizeUrl(raw)
        if (raw.isNotBlank() && !android.util.Patterns.WEB_URL.matcher(url).matches()) {
            etUrl.error = "Format URL tidak valid"
            return false
        }
        etUrl.setText(url)
        Prefs.setBackendUrl(this, url)
        Prefs.setToken(this, etToken.text.toString().trim())
        Prefs.setVibrate(this, swVibrate.isChecked)
        if (showToast) toast(getString(R.string.settings_saved))
        return true
    }

    private fun test() {
        val url = Prefs.backendUrl(this)
        tvResult.visibility = View.VISIBLE
        if (url.isBlank()) {
            tvResult.text = "Isi URL backend terlebih dahulu."
            return
        }
        tvResult.text = "Menghubungi $url …\n(Server gratis bisa butuh hingga 1 menit untuk bangun.)"
        btnTest.isEnabled = false
        Bg.run({ ApiClient.health(url, Prefs.token(this)) }) { h ->
            if (isFinishing) return@run
            btnTest.isEnabled = true
            tvResult.text = if (h.ok) {
                if (h.model.isNotBlank()) Prefs.setLastModel(this, h.model)
                buildString {
                    append("✓ Backend terhubung\n")
                    append("Model: ${h.model.ifBlank { "-" }}\n")
                    append("Token Cloudflare di server: ${if (h.apiKeyConfigured) "ada" else "BELUM diatur"}\n")
                    append("Model tersedia: ${when (h.modelAvailable) { true -> "ya"; false -> "TIDAK"; null -> "belum dicek" }}")
                    if (h.modelCheckError.isNotBlank()) append("\nCatatan: ${h.modelCheckError}")
                }
            } else {
                "✗ Gagal: ${h.error}"
            }
        }
    }
}
