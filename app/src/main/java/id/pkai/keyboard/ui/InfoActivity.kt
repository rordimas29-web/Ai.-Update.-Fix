package id.pkai.keyboard.ui

import android.os.Bundle
import android.text.Html
import android.text.method.LinkMovementMethod
import android.widget.TextView
import id.pkai.keyboard.R

/** Halaman "Tentang PKAI" dan "Bantuan". */
class InfoActivity : BaseActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_info)

        val help = intent.getStringExtra(EXTRA_MODE) == "help"
        setupHeader(getString(if (help) R.string.menu_help else R.string.menu_about))

        val body = findViewById<TextView>(R.id.tvInfoBody)
        body.text = Html.fromHtml(if (help) HELP else ABOUT, Html.FROM_HTML_MODE_COMPACT)
        body.movementMethod = LinkMovementMethod.getInstance()
    }

    private val ABOUT = """
        <h3>PKAI — PROJEK KYBORD AI</h3>
        <p><b>Versi 1.0</b> · Paket <tt>id.pkai.keyboard</tt></p>
        <p>PKAI adalah keyboard Android sungguhan (InputMethodService) dengan asisten AI di dalamnya.
        Anda dapat bertanya, menerjemahkan, merangkum, dan memperbaiki kalimat langsung dari WhatsApp,
        Telegram, Chrome, Google, atau aplikasi lain tanpa berpindah aplikasi.</p>
        <p><b>Teknologi</b><br>
        • Kotlin + Android SDK native (tanpa library tambahan)<br>
        • Android InputMethodService<br>
        • Backend Vercel + Cloudflare Workers AI</p>
        <p><b>Privasi</b><br>
        • API Token Cloudflare disimpan di server, tidak pernah ada di APK.<br>
        • Hanya teks yang Anda kirim lewat tombol <i>Tanya AI</i> yang dikirim ke backend.<br>
        • Ketikan biasa di keyboard tidak dikirim ke mana pun.</p>
    """.trimIndent()

    private val HELP = """
        <h3>Mengaktifkan keyboard</h3>
        <p>1. Di dashboard tekan <b>Aktifkan Keyboard PKAI</b>, lalu nyalakan <b>PKAI Keyboard</b>.<br>
        2. Tekan <b>Pilih Keyboard</b> lalu pilih PKAI Keyboard.<br>
        3. Buka WhatsApp/Telegram/Chrome dan ketuk kolom teks.</p>

        <h3>Menghubungkan AI</h3>
        <p>1. Deploy backend (lihat README).<br>
        2. Buka <b>Pengaturan</b>, isi URL backend, tekan <b>Tes Koneksi</b>.<br>
        3. Kembali ke dashboard, tekan <b>AKTIF AI</b>.</p>

        <h3>Bertanya dari keyboard</h3>
        <p>1. Tekan tombol <b>✦ AI</b> di bilah atas keyboard.<br>
        2. Pilih mode: Jawab, Terjemah, Rangkum, Perbaiki, atau Koding.<br>
        3. Ketik pertanyaan (huruf masuk ke kolom pertanyaan selama panel AI terbuka),
        atau tekan <b>Ambil Teks</b> untuk mengambil teks dari kolom aplikasi.<br>
        4. Tekan <b>Tanya AI</b> (atau Enter).<br>
        5. Tekan <b>Masukkan Jawaban</b> untuk menempelkan jawaban ke aplikasi.<br>
        6. Tekan <b>✦ AI</b> lagi untuk kembali mengetik biasa.</p>

        <h3>Tips tombol</h3>
        <p>• Tahan ⌫ untuk menghapus terus-menerus.<br>
        • Ketuk ⇧ dua kali untuk huruf kapital terus.<br>
        • Tahan Spasi atau tekan 🌐 untuk ganti keyboard.</p>

        <h3>Masalah umum</h3>
        <p>• <b>Server terlalu lama merespons</b>: server gratis sedang bangun, tunggu 1 menit lalu coba lagi.<br>
        • <b>Token Cloudflare belum diatur</b>: isi CLOUDFLARE_API_TOKEN dan CLOUDFLARE_ACCOUNT_ID di Vercel.<br>
        • <b>Model tidak tersedia</b>: periksa CLOUDFLARE_MODEL di Vercel.<br>
        • <b>Akses ditolak</b>: samakan Token Aplikasi dengan PKAI_TOKEN di server.</p>
    """.trimIndent()
}
