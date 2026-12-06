package id.pkai.keyboard.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.TextureView
import android.view.View
import android.view.animation.AnimationUtils
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import id.pkai.keyboard.R
import id.pkai.keyboard.data.ApiClient
import id.pkai.keyboard.data.Bg
import id.pkai.keyboard.data.KeyboardStatus
import id.pkai.keyboard.data.Prefs

/** Dashboard utama: AKTIF AI, STATUS AI, HENTIKAN AI + menu. */
class MainActivity : BaseActivity() {

    companion object {
        private const val KEY_VIDEO_POS = "video_pos"
    }

    private lateinit var statusText: TextView
    private lateinit var statusDot: View
    private lateinit var activateBadge: TextView
    private lateinit var kbStatusText: TextView
    private lateinit var video: VideoBackground

    // Video tampil di belakang status bar & navigation bar; hanya konten yang diberi padding.
    override fun insetsTarget(): View? = findViewById(R.id.mainScroll)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
        }
        setContentView(R.layout.activity_main)

        // Video background: mp4 di res/raw/menu_bg.mp4
        video = VideoBackground(this, findViewById<TextureView>(R.id.videoBg), R.raw.menu_bg)
        video.restorePosition(savedInstanceState?.getInt(KEY_VIDEO_POS) ?: 0)

        statusText = findViewById(R.id.statusText)
        statusDot = findViewById(R.id.statusDot)
        activateBadge = findViewById(R.id.activateBadge)
        kbStatusText = findViewById(R.id.kbStatusText)

        findViewById<View>(R.id.cardActivate).setOnClickListener { activateAi() }
        findViewById<View>(R.id.cardStatus).setOnClickListener { open(StatusActivity::class.java) }
        findViewById<View>(R.id.cardStop).setOnClickListener { stopAi() }

        findViewById<View>(R.id.btnEnableKeyboard).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<View>(R.id.btnPickKeyboard).setOnClickListener {
            if (!KeyboardStatus.isEnabled(this)) {
                dialog("Keyboard belum aktif",
                    "Aktifkan dulu \"PKAI Keyboard\" di pengaturan Android, lalu pilih keyboard.",
                    "Buka Pengaturan") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
            } else {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            }
        }

        findViewById<View>(R.id.menuSettings).setOnClickListener { open(SettingsActivity::class.java) }
        findViewById<View>(R.id.menuAbout).setOnClickListener { open(InfoActivity::class.java, InfoActivity.EXTRA_MODE to "about") }
        findViewById<View>(R.id.menuHelp).setOnClickListener { open(InfoActivity::class.java, InfoActivity.EXTRA_MODE to "help") }

        findViewById<View>(R.id.mainContent).startAnimation(AnimationUtils.loadAnimation(this, R.anim.rise_in))
    }

    override fun onResume() {
        super.onResume()
        render()
        video.play()          // otomatis diputar setiap masuk menu utama
    }

    override fun onPause() {
        video.pause()         // keluar / pindah aplikasi / layar mati: video & suara berhenti
        super.onPause()
    }

    override fun onStop() {
        video.release()       // bebaskan decoder & RAM selama menu tidak terlihat
        super.onStop()
    }

    override fun onDestroy() {
        video.release()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_VIDEO_POS, video.position)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Setelah dialog pemilih keyboard ditutup, status keyboard perlu diperbarui.
        if (hasFocus) render()
    }

    private fun render() {
        val on = Prefs.isAiEnabled(this)
        statusText.text = if (on) "AI Aktif" else "AI Nonaktif"
        statusDot.backgroundTintList = ColorStateList.valueOf(getColor(if (on) R.color.pk_ok else R.color.pk_text_faint))
        activateBadge.text = if (on) "ON" else "OFF"
        kbStatusText.text = "Keyboard: " + KeyboardStatus.describe(this)
    }

    private fun activateAi() {
        val url = Prefs.backendUrl(this)
        if (url.isBlank()) {
            dialog("URL backend kosong",
                "Isi URL backend PKAI terlebih dahulu di Pengaturan agar AI bisa menjawab.",
                "Buka Pengaturan") { open(SettingsActivity::class.java) }
            return
        }
        Prefs.setAiEnabled(this, true)
        render()
        toast("AI diaktifkan. Memeriksa backend…")
        Bg.run({ ApiClient.health(url, Prefs.token(this)) }) { h ->
            if (isFinishing) return@run
            if (h.ok) {
                if (h.model.isNotBlank()) Prefs.setLastModel(this, h.model)
                val warn = when {
                    !h.apiKeyConfigured -> "\n\nPeringatan: CLOUDFLARE_API_TOKEN atau CLOUDFLARE_ACCOUNT_ID belum diatur di server."
                    h.modelAvailable == false -> "\n\nPeringatan: model \"${h.model}\" tidak tersedia untuk API key ini."
                    else -> ""
                }
                dialog("AI aktif", "Backend terhubung.\nModel: ${h.model.ifBlank { "-" }}$warn")
            } else {
                dialog("AI aktif, backend bermasalah",
                    "AI sudah diaktifkan, tetapi backend belum bisa dihubungi:\n\n${h.error}")
            }
        }
    }

    private fun stopAi() {
        if (!Prefs.isAiEnabled(this)) {
            toast("AI sudah nonaktif. Keyboard dasar tetap bisa dipakai.")
            return
        }
        dialog("Hentikan AI?",
            "Permintaan AI yang sedang berjalan akan dibatalkan dan fitur AI di keyboard dimatikan. Keyboard dasar tetap bisa dipakai.",
            "Hentikan") {
            Prefs.setAiEnabled(this, false)
            render()
            toast("AI dihentikan")
        }
    }
}
