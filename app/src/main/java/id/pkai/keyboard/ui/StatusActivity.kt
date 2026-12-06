package id.pkai.keyboard.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import id.pkai.keyboard.R
import id.pkai.keyboard.data.ApiClient
import id.pkai.keyboard.data.Bg
import id.pkai.keyboard.data.KeyboardStatus
import id.pkai.keyboard.data.Prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** STATUS AI: AI aktif/nonaktif, backend, model, keyboard, dan API. */
class StatusActivity : BaseActivity() {

    private enum class Level { OK, WARN, BAD, IDLE }

    private lateinit var progress: ProgressBar
    private lateinit var btnRefresh: Button
    private lateinit var detail: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_status)
        setupHeader(getString(R.string.status_title))

        progress = findViewById(R.id.stProgress)
        btnRefresh = findViewById(R.id.btnRefresh)
        detail = findViewById(R.id.stDetail)
        btnRefresh.setOnClickListener { check() }
    }

    override fun onResume() {
        super.onResume()
        check()
    }

    private fun set(prefix: String, value: String, level: Level) {
        val (valueId, dotId) = when (prefix) {
            "stAi" -> R.id.stAiValue to R.id.stAiDot
            "stBackend" -> R.id.stBackendValue to R.id.stBackendDot
            "stModel" -> R.id.stModelValue to R.id.stModelDot
            "stKeyboard" -> R.id.stKeyboardValue to R.id.stKeyboardDot
            else -> R.id.stApiValue to R.id.stApiDot
        }
        findViewById<TextView>(valueId)?.text = value
        val color = when (level) {
            Level.OK -> R.color.pk_ok
            Level.WARN -> R.color.pk_warn
            Level.BAD -> R.color.pk_bad
            Level.IDLE -> R.color.pk_text_faint
        }
        findViewById<View>(dotId)?.backgroundTintList = ColorStateList.valueOf(getColor(color))
    }

    private fun check() {
        val aiOn = Prefs.isAiEnabled(this)
        set("stAi", if (aiOn) "Aktif" else "Nonaktif", if (aiOn) Level.OK else Level.IDLE)

        val kbLevel = when {
            KeyboardStatus.isDefault(this) -> Level.OK
            KeyboardStatus.isEnabled(this) -> Level.WARN
            else -> Level.BAD
        }
        set("stKeyboard", KeyboardStatus.describe(this), kbLevel)

        val url = Prefs.backendUrl(this)
        if (url.isBlank()) {
            set("stBackend", "URL belum diisi", Level.BAD)
            set("stModel", Prefs.lastModel(this).ifBlank { "Belum diketahui" }, Level.IDLE)
            set("stApi", "Tidak dapat dicek", Level.IDLE)
            detail.text = "Isi URL backend di menu Pengaturan."
            return
        }

        set("stBackend", "Memeriksa…", Level.IDLE)
        set("stApi", "Memeriksa…", Level.IDLE)
        progress.visibility = View.VISIBLE
        btnRefresh.isEnabled = false

        Bg.run({ ApiClient.health(url, Prefs.token(this)) }) { h ->
            if (isFinishing) return@run
            progress.visibility = View.GONE
            btnRefresh.isEnabled = true
            val time = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale("in", "ID")).format(Date())
            Prefs.setLastCheck(this, time)

            if (!h.ok) {
                set("stBackend", "Gagal terhubung", Level.BAD)
                set("stModel", Prefs.lastModel(this).ifBlank { "Belum diketahui" }, Level.IDLE)
                set("stApi", "Tidak dapat dicek", Level.BAD)
                detail.text = "URL: ${ApiClient.normalizeUrl(url)}\nWaktu: $time\n\n${h.error}" +
                    if (h.raw.isNotBlank()) "\n\n${h.raw}" else ""
                return@run
            }

            set("stBackend", "Terhubung", Level.OK)
            if (h.model.isNotBlank()) Prefs.setLastModel(this, h.model)
            val modelLevel = when (h.modelAvailable) {
                true -> Level.OK
                false -> Level.BAD
                null -> Level.WARN
            }
            set("stModel", h.model.ifBlank { "Tidak dilaporkan" }, modelLevel)

            when {
                !h.apiKeyConfigured -> set("stApi", "Token Cloudflare belum diatur", Level.BAD)
                h.modelAvailable == true -> set("stApi", "Siap digunakan", Level.OK)
                h.modelAvailable == false -> set("stApi", "Model tidak tersedia", Level.BAD)
                else -> set("stApi", "Belum terverifikasi", Level.WARN)
            }

            val notes = buildString {
                append("URL: ${ApiClient.normalizeUrl(url)}\nWaktu: $time\n")
                if (h.modelCheckError.isNotBlank()) append("\nCatatan API: ${h.modelCheckError}\n")
                append("\n${h.raw}")
            }
            detail.text = notes
        }
    }
}
