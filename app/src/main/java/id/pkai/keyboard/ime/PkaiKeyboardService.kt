package id.pkai.keyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import id.pkai.keyboard.R
import id.pkai.keyboard.data.ApiClient
import id.pkai.keyboard.data.Bg
import id.pkai.keyboard.data.CancelToken
import id.pkai.keyboard.data.Prefs
import java.util.concurrent.Future

/**
 * Keyboard sistem PKAI.
 *
 * - Mode biasa: tombol mengetik langsung ke aplikasi (WhatsApp, Telegram, Chrome, dll.).
 * - Panel AI terbuka: tombol mengetik ke "kolom pertanyaan" milik keyboard,
 *   lalu jawaban AI bisa dimasukkan ke aplikasi dengan tombol "Masukkan Jawaban".
 */
class PkaiKeyboardService : InputMethodService(), SharedPreferences.OnSharedPreferenceChangeListener {

    // ---------- Model tombol ----------
    private enum class Type { CHAR, SHIFT, DEL, SYM, ABC, AI, SPACE, ENTER }

    private data class Key(val type: Type, val label: String = "", val weight: Float = 1f)

    private enum class Layer { LETTERS, SYMBOLS }
    private enum class Shift { OFF, ONCE, LOCK }

    private data class Mode(val id: String, val label: String)

    private val modes = listOf(
        Mode("jawab", "Jawab"),
        Mode("terjemah", "Terjemah"),
        Mode("rangkum", "Rangkum"),
        Mode("perbaiki", "Perbaiki"),
        Mode("kode", "Koding")
    )

    // ---------- Status ----------
    private var layer = Layer.LETTERS
    private var shift = Shift.OFF
    private var lastShiftTap = 0L
    private var aiPanelOpen = false
    private var currentMode = "jawab"
    private val question = StringBuilder()
    private var lastAnswer = ""
    private var requestSeq = 0
    private var inflight: Future<*>? = null
    private var cancelToken: CancelToken? = null

    // ---------- View ----------
    private var root: View? = null
    private lateinit var keysContainer: LinearLayout
    private lateinit var aiPanel: LinearLayout
    private lateinit var chipRow: LinearLayout
    private lateinit var tvQuestion: TextView
    private lateinit var tvAnswer: TextView
    private lateinit var answerScroll: ScrollView
    private lateinit var tvAiState: TextView
    private lateinit var btnAiToggle: View
    private lateinit var btnAsk: View
    private lateinit var askProgress: ProgressBar
    private lateinit var askIcon: ImageView
    private lateinit var askLabel: TextView
    private lateinit var btnInsert: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    // =====================================================================
    // Siklus hidup
    // =====================================================================

    override fun onCreate() {
        super.onCreate()
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(this)
    }

    override fun onDestroy() {
        Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(this)
        cancelRequest()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @SuppressLint("InflateParams")
    override fun onCreateInputView(): View {
        val v = LayoutInflater.from(this).inflate(R.layout.keyboard_view, null)
        root = v
        keysContainer = v.findViewById(R.id.keysContainer)
        aiPanel = v.findViewById(R.id.aiPanel)
        chipRow = v.findViewById(R.id.chipRow)
        tvQuestion = v.findViewById(R.id.tvQuestion)
        tvAnswer = v.findViewById(R.id.tvAnswer)
        answerScroll = v.findViewById(R.id.answerScroll)
        tvAiState = v.findViewById(R.id.tvAiState)
        btnAiToggle = v.findViewById(R.id.btnAiToggle)
        btnAsk = v.findViewById(R.id.btnAsk)
        askProgress = v.findViewById(R.id.askProgress)
        askIcon = v.findViewById(R.id.askIcon)
        askLabel = v.findViewById(R.id.askLabel)
        btnInsert = v.findViewById(R.id.btnInsert)

        btnAiToggle.setOnClickListener { haptic(it); toggleAiPanel() }
        v.findViewById<View>(R.id.btnSwitchIme).setOnClickListener { haptic(it); switchKeyboard() }
        v.findViewById<View>(R.id.btnHide).setOnClickListener { haptic(it); requestHideSelf(0) }
        v.findViewById<View>(R.id.btnClearQuestion).setOnClickListener { haptic(it); clearQuestion() }
        v.findViewById<View>(R.id.btnTakeText).setOnClickListener { haptic(it); takeTextFromApp() }
        btnAsk.setOnClickListener { haptic(it); askAi() }
        btnInsert.setOnClickListener { haptic(it); insertAnswer() }

        buildChips()

        // Android 15+: pastikan tombol tidak tertutup bilah navigasi.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val basePad = v.paddingBottom
            v.setOnApplyWindowInsetsListener { view, insets ->
                val nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, basePad + nav)
                insets
            }
        }

        buildKeys()
        renderAiState()
        renderAiPanel()
        return v
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (root == null) return
        // Huruf kapital otomatis di awal kolom kalimat.
        if (layer == Layer.LETTERS && shift != Shift.LOCK) {
            shift = if (shouldAutoCap(info)) Shift.ONCE else Shift.OFF
        }
        buildKeys()
        renderAiState()
        renderAiPanel()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopRepeat()
        super.onFinishInputView(finishingInput)
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key != Prefs.KEY_AI_ENABLED || root == null) return
        handler.post {
            if (!Prefs.isAiEnabled(this)) {
                // HENTIKAN AI: batalkan permintaan berjalan.
                if (inflight != null) showAnswerText("Permintaan AI dihentikan.", dim = true)
                cancelRequest()
                setLoading(false)
            }
            renderAiState()
            renderAiPanel()
        }
    }

    // =====================================================================
    // Pembuatan tombol
    // =====================================================================

    private fun rowsFor(l: Layer): List<List<Key>> {
        fun chars(s: String) = s.map { Key(Type.CHAR, it.toString()) }
        val numberRow = chars("1234567890")
        val bottom = { switch: Key ->
            listOf(switch, Key(Type.AI, "AI"), Key(Type.CHAR, ","), Key(Type.SPACE, "", 4f),
                Key(Type.CHAR, "."), Key(Type.ENTER, "", 1.5f))
        }
        return when (l) {
            Layer.LETTERS -> listOf(
                numberRow,
                chars("qwertyuiop"),
                chars("asdfghjkl"),
                listOf(Key(Type.SHIFT, "", 1.5f)) + chars("zxcvbnm") + Key(Type.DEL, "", 1.5f),
                bottom(Key(Type.SYM, "?123", 1.5f))
            )
            Layer.SYMBOLS -> listOf(
                numberRow,
                chars("@#\$_&-+()/"),
                chars("*\"':;!?=%"),
                chars("~`^[]{}<>\\") + Key(Type.DEL, "", 1.5f),
                bottom(Key(Type.ABC, "ABC", 1.5f))
            )
        }
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    private fun buildKeys() {
        keysContainer.removeAllViews()
        rowsFor(layer).forEachIndexed { index, row ->
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(if (index == 0) 44f else 52f)
                )
            }
            // Baris "asdfghjkl" diberi jarak agar sejajar seperti keyboard asli.
            val isHomeRow = layer == Layer.LETTERS && index == 2
            if (isHomeRow) rowView.addView(spacer(0.5f))
            row.forEach { rowView.addView(makeKeyView(it, small = index == 0)) }
            if (isHomeRow) rowView.addView(spacer(0.5f))
            keysContainer.addView(rowView)
        }
    }

    private fun spacer(weight: Float) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeKeyView(key: Key, small: Boolean): View {
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, key.weight)
        val iconRes = when (key.type) {
            Type.SHIFT -> R.drawable.ic_shift
            Type.DEL -> R.drawable.ic_backspace
            Type.ENTER -> enterIcon()
            else -> 0
        }

        val view: View = if (iconRes != 0) {
            ImageView(this).apply {
                setImageResource(iconRes)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                val pad = dp(15f)
                setPadding(pad, pad, pad, pad)
                setColorFilter(getColor(
                    if (key.type == Type.SHIFT && shift != Shift.OFF) R.color.pk_orange_neon else R.color.pk_text))
                contentDescription = when (key.type) {
                    Type.SHIFT -> "Shift"; Type.DEL -> "Hapus"; else -> "Enter"
                }
            }
        } else {
            TextView(this).apply {
                gravity = Gravity.CENTER
                setTextColor(getColor(R.color.pk_text))
                text = when (key.type) {
                    Type.CHAR -> displayChar(key.label)
                    Type.SPACE -> "PKAI"
                    Type.ENTER -> enterLabel()
                    else -> key.label
                }
                when (key.type) {
                    Type.CHAR -> setTextSize(TypedValue.COMPLEX_UNIT_SP, if (small) 17f else 21f)
                    Type.SPACE -> {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        letterSpacing = 0.3f
                        setTextColor(getColor(R.color.pk_text_faint))
                    }
                    Type.AI -> {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    }
                    else -> setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                }
            }
        }

        view.layoutParams = lp
        view.setBackgroundResource(
            when (key.type) {
                Type.CHAR, Type.SPACE -> R.drawable.kb_key_bg
                Type.ENTER, Type.AI -> R.drawable.kb_key_accent_bg
                else -> R.drawable.kb_key_func_bg
            }
        )
        if (key.type == Type.SHIFT) view.isActivated = shift == Shift.LOCK
        if (key.type == Type.AI) view.isActivated = aiPanelOpen
        view.isClickable = true

        when (key.type) {
            Type.DEL -> view.setOnTouchListener { v, ev -> handleRepeatTouch(v, ev) }
            Type.SPACE -> {
                view.setOnClickListener { haptic(it); onKey(key) }
                view.setOnLongClickListener { haptic(it); showPicker(); true }
            }
            else -> view.setOnClickListener { haptic(it); onKey(key) }
        }
        return view
    }

    private fun displayChar(c: String): String =
        if (layer == Layer.LETTERS && shift != Shift.OFF) c.uppercase() else c

    // =====================================================================
    // Penanganan tombol
    // =====================================================================

    private fun onKey(key: Key) {
        when (key.type) {
            Type.CHAR -> typeText(displayChar(key.label)).also { afterChar() }
            Type.SPACE -> typeText(" ")
            Type.DEL -> deleteOne()
            Type.ENTER -> pressEnter()
            Type.SHIFT -> toggleShift()
            Type.SYM -> { layer = Layer.SYMBOLS; buildKeys() }
            Type.ABC -> { layer = Layer.LETTERS; buildKeys() }
            Type.AI -> toggleAiPanel()
        }
    }

    private fun afterChar() {
        if (shift == Shift.ONCE) {
            shift = Shift.OFF
            buildKeys()
        }
    }

    private fun toggleShift() {
        val now = System.currentTimeMillis()
        shift = when {
            shift == Shift.LOCK -> Shift.OFF
            now - lastShiftTap < 350 -> Shift.LOCK
            shift == Shift.ONCE -> Shift.OFF
            else -> Shift.ONCE
        }
        lastShiftTap = now
        buildKeys()
    }

    /** Mengetik ke kolom pertanyaan (panel AI terbuka) atau ke aplikasi. */
    private fun typeText(text: String) {
        if (aiPanelOpen) {
            question.append(text)
            renderQuestion()
        } else {
            currentInputConnection?.commitText(text, 1)
        }
    }

    private fun deleteOne() {
        if (aiPanelOpen) {
            if (question.isNotEmpty()) {
                // Hapus satu karakter (aman untuk emoji / surrogate pair).
                val end = question.length
                val start = Character.offsetByCodePoints(question, end, -1)
                question.delete(start, end)
                renderQuestion()
            }
            return
        }
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }

    private fun pressEnter() {
        if (aiPanelOpen) {
            askAi()
            return
        }
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noEnterAction = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun enterAction(): Int {
        val info = currentInputEditorInfo ?: return EditorInfo.IME_ACTION_NONE
        if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return EditorInfo.IME_ACTION_NONE
        return info.imeOptions and EditorInfo.IME_MASK_ACTION
    }

    private fun enterLabel(): String = when (enterAction()) {
        EditorInfo.IME_ACTION_SEARCH -> "Cari"
        EditorInfo.IME_ACTION_SEND -> "Kirim"
        EditorInfo.IME_ACTION_GO -> "Buka"
        EditorInfo.IME_ACTION_NEXT -> "Lanjut"
        EditorInfo.IME_ACTION_DONE -> "Selesai"
        else -> ""
    }

    /** Ikon enter hanya dipakai bila tidak ada label aksi (mis. baris baru). */
    private fun enterIcon(): Int =
        if (aiPanelOpen || enterLabel().isEmpty()) R.drawable.ic_enter else 0

    private fun shouldAutoCap(info: EditorInfo?): Boolean {
        if (info == null) return false
        val cls = info.inputType and EditorInfo.TYPE_MASK_CLASS
        if (cls != EditorInfo.TYPE_CLASS_TEXT) return false
        val caps = currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0
        return caps != 0
    }

    // Tahan tombol hapus = hapus berulang.
    private fun handleRepeatTouch(v: View, ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.isPressed = true
                haptic(v)
                deleteOne()
                val r = object : Runnable {
                    override fun run() {
                        deleteOne()
                        handler.postDelayed(this, 55)
                    }
                }
                repeatRunnable = r
                handler.postDelayed(r, 420)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.isPressed = false
                stopRepeat()
                if (ev.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            }
        }
        return true
    }

    private fun stopRepeat() {
        repeatRunnable?.let { handler.removeCallbacks(it) }
        repeatRunnable = null
    }

    private fun haptic(v: View) {
        if (Prefs.vibrate(this)) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun switchKeyboard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!switchToNextInputMethod(false)) showPicker()
        } else {
            showPicker()
        }
    }

    private fun showPicker() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    // =====================================================================
    // Panel AI
    // =====================================================================

    private fun buildChips() {
        chipRow.removeAllViews()
        modes.forEach { m ->
            val chip = TextView(this).apply {
                text = m.label
                gravity = Gravity.CENTER
                setTextColor(getColor(R.color.pk_text))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(14f), 0, dp(14f), 0)
                setBackgroundResource(R.drawable.kb_chip_bg)
                isSelected = m.id == currentMode
                tag = m.id
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
                ).apply { marginEnd = dp(6f) }
                setOnClickListener {
                    haptic(it)
                    currentMode = m.id
                    for (i in 0 until chipRow.childCount) {
                        val c = chipRow.getChildAt(i)
                        c.isSelected = c.tag == currentMode
                    }
                }
            }
            chipRow.addView(chip)
        }
    }

    private fun toggleAiPanel() {
        aiPanelOpen = !aiPanelOpen
        if (aiPanelOpen && layer == Layer.LETTERS && shift == Shift.OFF && question.isEmpty()) {
            shift = Shift.ONCE
        }
        renderAiPanel()
        buildKeys()
    }

    private fun renderAiState() {
        val on = Prefs.isAiEnabled(this)
        tvAiState.text = if (on) "AI ON" else "AI OFF"
        tvAiState.setTextColor(getColor(if (on) R.color.pk_orange_neon else R.color.pk_text_faint))
        btnAiToggle.isSelected = aiPanelOpen
    }

    private fun renderAiPanel() {
        aiPanel.visibility = if (aiPanelOpen) View.VISIBLE else View.GONE
        btnAiToggle.isSelected = aiPanelOpen
        if (!aiPanelOpen) return
        renderQuestion()
        val on = Prefs.isAiEnabled(this)
        if (!on && inflight == null) {
            showAnswerText(getString(R.string.kb_ai_off), dim = true)
        } else if (on && lastAnswer.isEmpty() && inflight == null &&
            tvAnswer.text.toString() == getString(R.string.kb_ai_off)) {
            showAnswerText(getString(R.string.kb_answer_placeholder), dim = true)
        }
        btnInsert.isEnabled = lastAnswer.isNotEmpty()
        btnInsert.alpha = if (lastAnswer.isNotEmpty()) 1f else 0.45f
    }

    private fun renderQuestion() {
        if (question.isEmpty()) {
            tvQuestion.text = ""
        } else {
            val s = question.toString()
            // Tampilkan bagian akhir bila pertanyaan panjang, plus kursor.
            tvQuestion.text = (if (s.length > 220) "…" + s.takeLast(220) else s) + "▏"
        }
    }

    private fun clearQuestion() {
        question.setLength(0)
        renderQuestion()
    }

    /** Mengambil teks terpilih / teks sebelum kursor dari aplikasi ke kolom pertanyaan. */
    private fun takeTextFromApp() {
        val ic = currentInputConnection
        val selected = ic?.getSelectedText(0)?.toString().orEmpty()
        val text = if (selected.isNotBlank()) selected
        else ic?.getTextBeforeCursor(2000, 0)?.toString().orEmpty()
        if (text.isBlank()) {
            showAnswerText("Tidak ada teks di kolom aplikasi untuk diambil.", dim = true)
            return
        }
        question.setLength(0)
        question.append(text.trim())
        renderQuestion()
    }

    private fun askAi() {
        if (inflight != null) {
            // Tombol berfungsi sebagai "Batal" saat sedang memproses.
            cancelRequest()
            setLoading(false)
            showAnswerText("Permintaan dibatalkan.", dim = true)
            return
        }
        if (!Prefs.isAiEnabled(this)) {
            showAnswerText(getString(R.string.kb_ai_off), dim = true)
            return
        }
        val url = Prefs.backendUrl(this)
        if (url.isBlank()) {
            showAnswerText(getString(R.string.kb_no_url), dim = true)
            return
        }
        val q = question.toString().trim()
        if (q.isEmpty()) {
            showAnswerText(getString(R.string.kb_empty_question), dim = true)
            return
        }

        val seq = ++requestSeq
        val token = CancelToken()
        cancelToken = token
        setLoading(true)
        showAnswerText(getString(R.string.kb_thinking), dim = true)

        inflight = Bg.run({ ApiClient.ask(url, Prefs.token(this), q, currentMode, token) }) { res ->
            if (seq != requestSeq || root == null) return@run
            inflight = null
            cancelToken = null
            setLoading(false)
            if (!Prefs.isAiEnabled(this)) {
                showAnswerText("Permintaan AI dihentikan.", dim = true)
                return@run
            }
            if (res.ok) {
                lastAnswer = res.answer
                if (res.model.isNotBlank()) Prefs.setLastModel(this, res.model)
                showAnswerText(res.answer, dim = false)
            } else {
                showAnswerText("⚠ " + res.error, dim = true)
            }
            renderAiPanel()
        }
    }

    private fun cancelRequest() {
        requestSeq++
        cancelToken?.cancel()
        cancelToken = null
        inflight?.cancel(true)
        inflight = null
    }

    private fun setLoading(loading: Boolean) {
        askProgress.visibility = if (loading) View.VISIBLE else View.GONE
        askIcon.visibility = if (loading) View.GONE else View.VISIBLE
        askLabel.text = if (loading) "Batal" else getString(R.string.kb_ask)
    }

    private fun showAnswerText(text: String, dim: Boolean) {
        tvAnswer.text = text
        tvAnswer.setTextColor(getColor(if (dim) R.color.pk_text_dim else R.color.pk_text))
        answerScroll.post { answerScroll.scrollTo(0, 0) }
    }

    /** "Masukkan Jawaban": menempelkan jawaban ke kolom teks aplikasi. */
    private fun insertAnswer() {
        if (lastAnswer.isEmpty()) return
        val ic = currentInputConnection ?: return
        ic.commitText(lastAnswer, 1)
        btnInsert.text = "✓ Jawaban dimasukkan"
        handler.postDelayed({ btnInsert.text = getString(R.string.kb_insert) }, 1500)
    }
}
