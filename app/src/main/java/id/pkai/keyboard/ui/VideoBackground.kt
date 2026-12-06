package id.pkai.keyboard.ui

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView

/**
 * Video background menu utama PKAI.
 *
 * - Diputar otomatis, berulang tanpa henti (loop), dengan suara.
 * - Ditampilkan fullscreen dengan "center-crop" agar tidak gepeng.
 * - [pause] dipanggil saat Activity onPause (video & suara langsung berhenti).
 * - [release] dipanggil saat onStop untuk membebaskan decoder & RAM;
 *   posisi terakhir diingat agar bisa dilanjutkan saat kembali.
 * - Hanya satu MediaPlayer yang dipakai; decoding memakai hardware decoder perangkat.
 */
class VideoBackground(
    private val context: Context,
    private val textureView: TextureView,
    private val rawResId: Int
) : TextureView.SurfaceTextureListener {

    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var wantPlaying = false
    private var videoW = 0
    private var videoH = 0
    var position = 0
        private set

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()

    // Saat ada telepon / aplikasi lain mengambil audio, video dijeda dan dilanjutkan kembali.
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> if (wantPlaying) player?.takeIf { prepared }?.start()
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.takeIf { prepared && it.isPlaying }?.pause()
        }
    }
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener(focusListener)
        .build()

    init {
        textureView.surfaceTextureListener = this
        textureView.isOpaque = false
    }

    fun restorePosition(pos: Int) {
        position = pos.coerceAtLeast(0)
    }

    /** Dipanggil di onResume: memutar video (membuat player bila perlu). */
    fun play() {
        wantPlaying = true
        val p = player
        if (p == null) {
            if (textureView.isAvailable) createPlayer(textureView.surfaceTexture!!)
            // Jika surface belum siap, player dibuat di onSurfaceTextureAvailable.
            return
        }
        if (prepared && !p.isPlaying) {
            requestFocus()
            p.start()
        }
    }

    /** Dipanggil di onPause: video dan suara berhenti seketika. */
    fun pause() {
        wantPlaying = false
        player?.let {
            if (prepared) {
                if (it.isPlaying) it.pause()
                position = it.currentPosition
            }
        }
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    /** Dipanggil di onStop/onDestroy: membebaskan decoder video dan memori. */
    fun release() {
        wantPlaying = false
        player?.let {
            try {
                if (prepared) position = it.currentPosition
                it.stop()
            } catch (_: Exception) { }
            it.release()
        }
        player = null
        prepared = false
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    private fun createPlayer(texture: SurfaceTexture) {
        surface?.release()
        val s = Surface(texture)
        surface = s
        val mp = MediaPlayer()
        player = mp
        prepared = false
        try {
            mp.setAudioAttributes(attributes)
            mp.setDataSource(context, Uri.parse("android.resource://${context.packageName}/$rawResId"))
            mp.setSurface(s)
            mp.isLooping = true          // LOOP tanpa henti
            mp.setVolume(1f, 1f)         // suara ikut diputar
            mp.setOnVideoSizeChangedListener { _, w, h ->
                videoW = w; videoH = h
                applyCenterCrop()
            }
            mp.setOnPreparedListener { ready ->
                prepared = true
                if (position > 0) ready.seekTo(position)
                if (wantPlaying) {
                    requestFocus()
                    ready.start()
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                Log.w("PKAI", "Video error what=$what extra=$extra")
                release()
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.w("PKAI", "Gagal memutar video background", e)
            release()
        }
    }

    private fun requestFocus() {
        audioManager.requestAudioFocus(focusRequest)
    }

    /** Skala video agar memenuhi layar tanpa gepeng (sisi berlebih dipotong). */
    private fun applyCenterCrop() {
        val vw = textureView.width.toFloat()
        val vh = textureView.height.toFloat()
        if (vw <= 0f || vh <= 0f || videoW <= 0 || videoH <= 0) return
        val scale = maxOf(vw / videoW, vh / videoH)
        val sx = videoW * scale / vw
        val sy = videoH * scale / vh
        val m = Matrix()
        m.setScale(sx, sy, vw / 2f, vh / 2f)
        textureView.setTransform(m)
    }

    // ---------- TextureView.SurfaceTextureListener ----------

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        if (wantPlaying && player == null) createPlayer(texture)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        applyCenterCrop()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        // Simpan keinginan memutar: bila surface muncul lagi saat menu masih aktif, video lanjut.
        val keep = wantPlaying
        release()
        wantPlaying = keep
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
}
