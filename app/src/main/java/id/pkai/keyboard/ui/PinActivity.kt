package id.pkai.keyboard.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.TextView
import id.pkai.keyboard.R

/** Halaman PIN: wajib dilewati sebelum masuk ke menu utama. */
class PinActivity : BaseActivity() {

    companion object {
        private const val PIN = "2026"
        private const val PIN_LENGTH = 4
    }

    private val entered = StringBuilder()
    private lateinit var dots: List<View>
    private lateinit var errorText: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var locked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pin)

        dots = listOf(R.id.dot1, R.id.dot2, R.id.dot3, R.id.dot4).map { findViewById(it) }
        errorText = findViewById(R.id.pinError)

        val digitIds = listOf(
            R.id.key0, R.id.key1, R.id.key2, R.id.key3, R.id.key4,
            R.id.key5, R.id.key6, R.id.key7, R.id.key8, R.id.key9
        )
        digitIds.forEachIndexed { digit, id ->
            findViewById<View>(id).setOnClickListener { v -> tap(v); addDigit(digit) }
        }
        findViewById<View>(R.id.keyDel).setOnClickListener { v -> tap(v); deleteDigit() }
        findViewById<View>(R.id.keyDel).setOnLongClickListener { entered.clear(); renderDots(); true }
        findViewById<View>(R.id.keyOk).setOnClickListener { v -> tap(v); confirm() }

        findViewById<View>(R.id.pinRoot).startAnimation(AnimationUtils.loadAnimation(this, R.anim.rise_in))
        renderDots()
    }

    private fun tap(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun addDigit(d: Int) {
        if (locked || entered.length >= PIN_LENGTH) return
        errorText.visibility = View.INVISIBLE
        entered.append(d)
        renderDots()
    }

    private fun deleteDigit() {
        if (locked || entered.isEmpty()) return
        entered.deleteCharAt(entered.length - 1)
        errorText.visibility = View.INVISIBLE
        renderDots()
    }

    private fun confirm() {
        if (locked) return
        if (entered.length < PIN_LENGTH) {
            showError(getString(R.string.pin_short))
            return
        }
        if (entered.toString() == PIN) {
            dots.forEach { it.setBackgroundResource(R.drawable.pin_dot_filled) }
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        } else {
            showError(getString(R.string.pin_wrong))
            dots.forEach { it.setBackgroundResource(R.drawable.pin_dot_error) }
            locked = true
            handler.postDelayed({
                entered.clear()
                locked = false
                renderDots()
            }, 700)
        }
    }

    private fun showError(msg: String) {
        errorText.text = msg
        errorText.visibility = View.VISIBLE
        findViewById<View>(R.id.pinDots).startAnimation(AnimationUtils.loadAnimation(this, R.anim.shake))
        buzz()
    }

    private fun buzz() {
        try {
            val vib: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) { }
    }

    private fun renderDots() {
        dots.forEachIndexed { i, v ->
            v.setBackgroundResource(if (i < entered.length) R.drawable.pin_dot_filled else R.drawable.pin_dot_empty)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
