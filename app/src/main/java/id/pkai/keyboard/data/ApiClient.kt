package id.pkai.keyboard.data

import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Hasil pertanyaan ke backend. */
data class AskResult(
    val ok: Boolean,
    val answer: String = "",
    val model: String = "",
    val error: String = ""
)

/** Hasil pemeriksaan GET /health. */
data class HealthResult(
    val ok: Boolean,
    val httpCode: Int = 0,
    val model: String = "",
    val apiKeyConfigured: Boolean = false,
    val modelAvailable: Boolean? = null,
    val modelCheckError: String = "",
    val tokenRequired: Boolean = false,
    val raw: String = "",
    val error: String = ""
)

/** Penanda pembatalan: memutus koneksi HTTP yang sedang berjalan. */
class CancelToken {
    @Volatile var cancelled = false
        private set
    @Volatile private var conn: HttpURLConnection? = null

    fun attach(c: HttpURLConnection) {
        conn = c
        if (cancelled) c.disconnect()
    }

    fun cancel() {
        cancelled = true
        try { conn?.disconnect() } catch (_: Exception) { }
    }
}

/**
 * Klien HTTP sederhana tanpa library pihak ketiga.
 * Semua fungsi bersifat blocking: panggil dari thread latar (lihat [Bg]).
 */
object ApiClient {
    private const val CONNECT_TIMEOUT = 20_000
    // Server gratis (mis. Render) bisa butuh ~1 menit untuk "bangun".
    private const val READ_TIMEOUT = 90_000

    /** Rapikan URL: tambahkan https:// bila perlu dan hapus "/" di akhir. */
    fun normalizeUrl(input: String): String {
        var u = input.trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) u = "https://$u"
        while (u.endsWith("/")) u = u.dropLast(1)
        return u
    }

    fun ask(
        baseUrl: String,
        token: String,
        question: String,
        mode: String,
        cancel: CancelToken? = null
    ): AskResult {
        val url = normalizeUrl(baseUrl)
        if (url.isEmpty()) return AskResult(false, error = "URL backend belum diisi. Buka PKAI → Pengaturan.")
        val body = JSONObject().put("question", question).put("mode", mode).toString()
        return try {
            val (code, text) = request("$url/api/ask", "POST", token, body, cancel)
            val json = parseJson(text)
            if (code in 200..299 && json != null && json.optString("answer").isNotBlank()) {
                AskResult(true, json.optString("answer").trim(), json.optString("model"))
            } else {
                AskResult(false, error = serverError(code, json, text))
            }
        } catch (e: Exception) {
            if (cancel?.cancelled == true) AskResult(false, error = "Permintaan dibatalkan.")
            else AskResult(false, error = networkError(e))
        }
    }

    fun health(baseUrl: String, token: String): HealthResult {
        val url = normalizeUrl(baseUrl)
        if (url.isEmpty()) return HealthResult(false, error = "URL backend belum diisi.")
        return try {
            val (code, text) = request("$url/health?check=1", "GET", token, null, null)
            val json = parseJson(text)
            if (code in 200..299 && json != null) {
                HealthResult(
                    ok = json.optString("status") == "ok",
                    httpCode = code,
                    model = json.optString("model"),
                    apiKeyConfigured = json.optBoolean("apiKeyConfigured", false),
                    modelAvailable = if (json.has("modelAvailable") && !json.isNull("modelAvailable"))
                        json.optBoolean("modelAvailable") else null,
                    modelCheckError = json.optString("modelCheckError", ""),
                    tokenRequired = json.optBoolean("tokenRequired", false),
                    raw = json.toString(2)
                )
            } else {
                HealthResult(false, httpCode = code, raw = text.take(600), error = serverError(code, json, text))
            }
        } catch (e: Exception) {
            HealthResult(false, error = networkError(e))
        }
    }

    private fun request(
        url: String, method: String, token: String, body: String?, cancel: CancelToken?
    ): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        cancel?.attach(conn)
        try {
            conn.requestMethod = method
            conn.connectTimeout = CONNECT_TIMEOUT
            conn.readTimeout = READ_TIMEOUT
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "PKAI-Android/1.0")
            if (token.isNotBlank()) conn.setRequestProperty("X-PKAI-Token", token.trim())
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun parseJson(text: String): JSONObject? =
        try { JSONObject(text) } catch (_: Exception) { null }

    private fun serverError(code: Int, json: JSONObject?, text: String): String {
        val msg = json?.optString("error").orEmpty()
        if (msg.isNotBlank()) return msg
        return when (code) {
            401, 403 -> "Akses ditolak server (HTTP $code). Periksa Token Aplikasi."
            404 -> "Alamat tidak ditemukan (HTTP 404). Periksa URL backend."
            429 -> "Terlalu banyak permintaan. Tunggu sebentar lalu coba lagi."
            in 500..599 -> "Server sedang bermasalah (HTTP $code)."
            else -> if (text.isBlank()) "Respons kosong dari server (HTTP $code)."
            else "Respons tidak dikenali dari server (HTTP $code)."
        }
    }

    private fun networkError(e: Exception): String = when (e) {
        is UnknownHostException -> "Server tidak ditemukan. Periksa internet dan URL backend."
        is SocketTimeoutException -> "Server terlalu lama merespons. Server gratis mungkin sedang bangun, coba lagi ±1 menit."
        is ConnectException -> "Tidak bisa terhubung ke server. Pastikan backend sedang berjalan."
        is SSLException -> "Koneksi aman (HTTPS) gagal. Periksa URL backend."
        is IOException -> "Gangguan jaringan: ${e.message ?: "tidak diketahui"}"
        else -> "Kesalahan: ${e.message ?: e.javaClass.simpleName}"
    }
}
