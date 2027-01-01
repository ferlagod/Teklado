// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Size
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.core.content.FileProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.ferlagod.teklado.R
import com.ferlagod.teklado.data.Clip
import com.ferlagod.teklado.data.ClipRules
import com.ferlagod.teklado.data.Prefs
import com.ferlagod.teklado.data.Shortcuts
import com.ferlagod.teklado.data.Store
import com.ferlagod.teklado.engine.Languages
import com.ferlagod.teklado.engine.NoWords
import com.ferlagod.teklado.engine.Result
import com.ferlagod.teklado.engine.Stroke
import com.ferlagod.teklado.engine.Suggestion
import com.ferlagod.teklado.engine.Tap
import com.ferlagod.teklado.engine.UndoLog
import com.ferlagod.teklado.engine.capFirst
import com.ferlagod.teklado.engine.fold
import com.ferlagod.teklado.engine.isJoiner
import com.ferlagod.teklado.engine.low
import com.ferlagod.teklado.engine.up
import com.ferlagod.teklado.keyboard.Code
import com.ferlagod.teklado.keyboard.KbTheme
import com.ferlagod.teklado.keyboard.KeyboardListener
import com.ferlagod.teklado.keyboard.KeyboardView
import com.ferlagod.teklado.keyboard.LayoutSpec
import com.ferlagod.teklado.keyboard.Layouts
import com.ferlagod.teklado.keyboard.OverlayView
import com.ferlagod.teklado.settings.SettingsActivity
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class TekladoService : InputMethodService(), KeyboardListener, Strip.Actions, PanelHost, Voice.Callback, SharedPreferences.OnSharedPreferenceChangeListener {
    private enum class Mode { LETTERS, SYMBOLS, SYMBOLS2, NUMPAD, PHONE, MORSE }

    override lateinit var prefs: Prefs
    override lateinit var store: Store
    private lateinit var engine: Engine
    private lateinit var voice: Voice
    private lateinit var translate: Translate
    private val h = Handler(Looper.getMainLooper())

    // Vistas
    private var root: FrameLayout? = null
    private lateinit var card: FrameLayout
    private lateinit var column: LinearLayout
    private lateinit var strip: Strip
    private lateinit var extra: FrameLayout
    private lateinit var body: FrameLayout
    private lateinit var kb: KeyboardView
    private lateinit var ui: Ui
    private var navPad = 0
    private var rebuild = false
    private var panel: View? = null

    // Estado del campo
    private var mode = Mode.LETTERS
    private var lang = "es"
    private var noSuggest = false
    private var noLearn = false
    private var field = 0
    private var inner: EditText? = null
    private var innerIc: InputConnection? = null
    private var onInner: ((String) -> Unit)? = null

    // Estado de escritura
    private val taps = ArrayList<Tap>()
    private var composing = ""
    private var glided = false
    private var result: Result? = null
    private var resultFor = ""
    private var seq = 0
    private var selStart = 0
    private var selEnd = 0
    private var autoSpace = false
    private var undo: Triple<String, String, String>? = null
    private var lastSpace = 0L
    private var lastShift = 0L
    private var manualShift = false
    private var swipeEnd = -1
    private var morse = ""
    private var voiceShown = ""
    /** Palabra deslizada que se acaba de cerrar, con su espacio: borrar la quita entera. */
    private var lastGlide: String? = null
    private var previewing = false
    /** Ctrl y Alt pulsados en la fila de programador; valen para la siguiente tecla. */
    private var meta = 0
    private val log = UndoLog()
    private var lastMark = 0

    // Ventana y dispositivo
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var fold: Fold? = null
    override lateinit var win: WindowState
    private lateinit var overlay: OverlayView
    private var locked = false
    private val keyguard get() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    private val hardKb get() = resources.configuration.let { prefs.compactHardKb && it.keyboard == Configuration.KEYBOARD_QWERTY && it.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO }

    /** Lo último copiado, para pegarlo de un toque durante un minuto. Solo en memoria. */
    private class Copied(val text: String, val label: String, val time: Long)
    private var copied: Copied? = null
    private var copiedHidden = false
    private var trFrom = ""; private var trTo = ""

    private val ic: InputConnection? get() = innerIc ?: currentInputConnection
    private val private get() = prefs.incognito || noLearn

    // ------------------------------------------------------------ Ciclo de vida
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { saveClip() }

    override fun onCreate() {
        super.onCreate()
        win = WindowState.of(this, null); prefs = Prefs(this); engine = Engine.get(this); store = engine.store; voice = Voice(this, this); translate = Translate(this)
        lang = prefs.activeLang.takeIf { it in prefs.languages } ?: prefs.languages.first()
        engine.configure(prefs, lang); store.loadContacts(prefs.contacts)
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        getSystemService(ClipboardManager::class.java).addPrimaryClipChangedListener(clipListener)
        prepareEmoji()
        // Sin bisagra, o en móviles que no informan de ella, simplemente no llega nada.
        scope.launch { runCatching { WindowInfoTracker.getOrCreate(this@TekladoService).windowLayoutInfo(this@TekladoService as Context).collect { i ->
            val n = i.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()?.let { Fold(it.orientation == FoldingFeature.Orientation.VERTICAL, it.state == FoldingFeature.State.HALF_OPENED, it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom) }
            if (n != fold) { fold = n; win = WindowState.of(this@TekladoService, fold); rebuild = true; h.removeCallbacks(refreshRun); h.post(refreshRun) }
        } } }
    }

    override fun onDestroy() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this); voice.stop(); translate.close(); scope.cancel(); h.removeCallbacksAndMessages(null)
        getSystemService(ClipboardManager::class.java).removePrimaryClipChangedListener(clipListener)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences, key: String?) {
        when (key) {
            "recentEmoji", "emojiTones", "floatX", "floatY", "activeLang", "translateFrom", "translateTo" -> return
            // Mientras se ajusta la altura, el control debe seguir en pantalla.
            "heightPct", "heightPctLand" -> if (openTag() == "resize" && isInputViewShown) { resizeRows(); return }
            "langs", "multilingual" -> { if (lang !in prefs.languages) lang = prefs.languages.first(); engine.configure(prefs, lang); prepareEmoji() }
            "contacts" -> store.loadContacts(prefs.contacts)
        }
        rebuild = true
        // Los cambios hechos desde Ajustes se ven al instante si el teclado está abierto.
        h.removeCallbacks(refreshRun); h.post(refreshRun)
    }
    private val refreshRun = Runnable { if (isInputViewShown && rebuild) { rebuildView() } }

    private fun prepareEmoji() { val l = prefs.languages; engine.heavy.execute { runCatching { EmojiData.prepare(this, l) } } }

    /** Android rehace el teclado al girar o desplegar; aquí se conserva el panel que estuviera abierto. */
    override fun onConfigurationChanged(c: Configuration) {
        val open = openTag(); ic?.finishComposingText(); resetWord(); win = WindowState.of(this, fold)
        super.onConfigurationChanged(c)
        if (isInputViewShown) reopen(open)
        h.post(measureRun)
    }

    /** Al girar, las medidas de la ventana pueden llegar después del aviso: se comprueban de nuevo y, si han cambiado, se rehace el teclado. */
    private val measureRun = Runnable { WindowState.of(this, fold).let { if (it != win) { win = it; rebuild = true; refreshRun.run() } } }

    override fun onEvaluateFullscreenMode() = false
    override fun onEvaluateInputViewShown() = super.onEvaluateInputViewShown() || hardKb
    override fun onCreateInputView(): View = build()

    private fun rebuildView() { val open = openTag(); setInputView(build()); closePanel(); applyMode(); updateShift(); reopen(open); chips() }
    private fun openTag() = if (!::kb.isInitialized) null else panel?.tag as? String ?: if (extra.childCount > 0 && inner == null) "resize" else null
    private fun reopen(t: String?) { when (t) { "tools" -> toolsMenu(); "clip" -> tool(Tool.CLIPBOARD); "edit" -> tool(Tool.EDIT); "emoji" -> tool(Tool.EMOJI); "ink" -> tool(Tool.HAND); "resize" -> tool(Tool.RESIZE) } }

    private fun rowPx() = win.rowDp(4 + (if (prefs.numberRow) 1 else 0) + if (prefs.programmerRow) 1 else 0, if (win.landscapePhone) prefs.heightPctLand else prefs.heightPct, prefs.floating) * ui.dp
    private fun resizeRows() { kb.rowHeight = rowPx(); kb.requestLayout() }

    private fun build(): View {
        rebuild = false; closeInner(false); panel = null
        val theme = KbTheme.load(this, prefs); ui = Ui(this, theme)
        val r = object : FrameLayout(this) {
            override fun onMeasure(w: Int, hh: Int) = super.onMeasure(w, if (prefs.floating) MeasureSpec.makeMeasureSpec(floatArea(), MeasureSpec.EXACTLY) else hh)
        }
        overlay = OverlayView(this); strip = Strip(this, this); extra = FrameLayout(this); body = FrameLayout(this)
        kb = KeyboardView(this, overlay, this).apply {
            this.theme = theme; glide = prefs.glide; preview = prefs.preview; split = win.large && prefs.split && !prefs.floating && !oneHanded
            hinge = win.hinge?.let { it.left..it.right }; longMs = prefs.longPressMs.toLong(); cursorStep = 9 * ui.dp * 100 / prefs.cursorSensitivity; deleteStep = 24 * ui.dp * 100 / prefs.deleteSwipeSensitivity
            rowHeight = rowPx()
        }
        body.addView(kb, FrameLayout.LayoutParams(-1, -2))
        column = ui.col().apply { addView(strip, ui.lp(-1, 44)); addView(extra, ui.lp(-1, -2)); addView(body, ui.lp(-1, -2)) }
        card = FrameLayout(this).apply { background = theme.background(); addView(column, FrameLayout.LayoutParams(-1, -2)) }
        // La capa cubre la barra y las teclas; las ventanas emergentes pueden invadir la barra.
        val stack = FrameLayout(this).apply { addView(card, FrameLayout.LayoutParams(-1, -2)) }
        overlay.isClickable = false
        card.addView(overlay, FrameLayout.LayoutParams(-1, -1)); column.viewTreeObserver.addOnGlobalLayoutListener { if (overlay.height != card.height) overlay.requestLayout() }
        if (prefs.floating) floating(r, stack) else if (oneHanded) oneHand(stack)
        r.addView(stack, if (prefs.floating) floatParams() else FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        r.setOnApplyWindowInsetsListener { _, i ->
            navPad = if (prefs.floating) 0 else if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement()).bottom else @Suppress("DEPRECATION") i.systemWindowInsetBottom
            if (!prefs.floating) navPad += ui.px(prefs.bottomPadDp)
            column.setPadding(0, 0, 0, navPad); i
        }
        column.setPadding(0, 0, 0, navPad)
        r.addOnLayoutChangeListener { _, l, _, rr, _, ol, _, or, _ -> if (or > ol && rr - l != or - ol) { h.removeCallbacks(measureRun); h.post(measureRun) } }
        root = r; buildStrip()
        window.window?.let { w ->
            @Suppress("DEPRECATION")
            w.navigationBarColor = 0
            if (Build.VERSION.SDK_INT >= 30) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS.let { m -> w.insetsController?.setSystemBarsAppearance(if (theme.dark) 0 else m, m) }
            if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        }
        return r
    }

    private val oneHanded get() = prefs.oneHand != 0 && win.oneHandAllowed
    private fun buildStrip() = strip.build(ui.t, prefs.toolbar, private, activeTools(), if (win.large && !prefs.floating && !oneHanded) 640 else 0)
    private fun activeTools() = buildSet { if (prefs.incognito) add(Tool.INCOGNITO); if (prefs.floating) add(Tool.FLOATING); if (prefs.oneHand != 0) add(Tool.ONE_HAND); if (prefs.split && win.large) add(Tool.SPLIT) }

    private fun oneHand(stack: FrameLayout) {
        val left = prefs.oneHand == 1; val w = (win.widthPx * if (win.large) .6f else .8f).toInt(); val near = if (left) Gravity.LEFT else Gravity.RIGHT
        column.layoutParams = FrameLayout.LayoutParams(w, -2, near)
        (overlay.layoutParams as FrameLayout.LayoutParams).apply { width = w; gravity = near }
        val side = ui.col().apply {
            gravity = Gravity.CENTER
            addView(ui.icon(if (left) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left, getString(R.string.swap_side)) { prefs.oneHand = if (left) 2 else 1 }, ui.lp(48, 48, 0f, 4))
            addView(ui.icon(R.drawable.ic_expand, getString(R.string.full_keyboard)) { prefs.oneHand = 0 }, ui.lp(48, 48, 0f, 4))
        }
        stack.addView(side, FrameLayout.LayoutParams(win.widthPx - w, -1, if (left) Gravity.RIGHT else Gravity.LEFT))
    }

    // ------------------------------------------------------------ Flotante
    private fun floatArea(): Int = win.heightPx
    private fun floatParams(): FrameLayout.LayoutParams {
        val w = min(ui.px(prefs.floatW), win.widthPx)
        return FrameLayout.LayoutParams(w, -2).apply {
            leftMargin = if (prefs.floatX < 0) (win.widthPx - w) / 2 else prefs.floatX.coerceIn(0, win.widthPx - w)
            topMargin = if (prefs.floatY < 0) (floatArea() * .45f).toInt() else prefs.floatY.coerceIn(0, max(0, floatArea() - ui.px(200)))
        }
    }

    private fun floating(r: FrameLayout, stack: FrameLayout) {
        stack.elevation = 10 * ui.dp; stack.background = ui.shape(ui.t.bg, 18); stack.clipToOutline = true
        val grip = ui.row().apply {
            addView(ui.icon(R.drawable.ic_keyboard, getString(R.string.dock), pad = 6) { prefs.floating = false }, ui.lp(36, 30))
            addView(FrameLayout(context).apply { addView(View(context).apply { background = ui.shape(ui.t.hint, 3) }, FrameLayout.LayoutParams(ui.px(56), ui.px(5), Gravity.CENTER)); contentDescription = getString(R.string.move_keyboard); drag { dx, dy, end -> moveFloat(r, stack, dx, dy, end) } }, ui.lp(0, 30, 1f))
            addView(ui.icon(R.drawable.ic_expand, getString(R.string.resize_keyboard), pad = 6) {}.apply { rotation = 90f; drag { dx, _, end -> sizeFloat(stack, dx, end) } }, ui.lp(36, 30))
        }
        column.addView(grip, ui.lp(-1, 30))
    }

    private fun View.drag(f: (Float, Float, Boolean) -> Unit) {
        var x = 0f; var y = 0f
        setOnTouchListener { _, e ->
            when (e.actionMasked) { MotionEvent.ACTION_DOWN -> Unit; MotionEvent.ACTION_MOVE -> f(e.rawX - x, e.rawY - y, false); else -> f(0f, 0f, true) }
            x = e.rawX; y = e.rawY; true
        }
    }
    private fun moveFloat(r: View, s: View, dx: Float, dy: Float, end: Boolean) {
        val p = s.layoutParams as FrameLayout.LayoutParams
        p.leftMargin = (p.leftMargin + dx.toInt()).coerceIn(0, max(0, r.width - s.width)); p.topMargin = (p.topMargin + dy.toInt()).coerceIn(0, max(0, r.height - s.height))
        s.layoutParams = p; if (end) { prefs.floatX = p.leftMargin; prefs.floatY = p.topMargin }
    }
    private fun sizeFloat(s: View, dx: Float, end: Boolean) {
        val p = s.layoutParams as FrameLayout.LayoutParams
        floatSize(p.width + dx.toInt(), p.leftMargin, ui.px(240), win.widthPx).let { (w, x) -> p.width = w; p.leftMargin = x }; s.layoutParams = p
        if (end) { prefs.floatW = (p.width / ui.dp).toInt(); prefs.floatX = p.leftMargin }
    }

    override fun onComputeInsets(o: Insets) {
        super.onComputeInsets(o)
        val r = root ?: return; val w = window?.window ?: return
        if (prefs.floating && r.childCount > 0) {
            val s = r.getChildAt(0); val at = IntArray(2); s.getLocationInWindow(at)
            o.contentTopInsets = w.decorView.height; o.visibleTopInsets = o.contentTopInsets
            o.touchableInsets = Insets.TOUCHABLE_INSETS_REGION; o.touchableRegion.set(Rect(at[0], at[1], at[0] + s.width, at[1] + s.height))
        }
    }

    // ------------------------------------------------------------ Campo de texto
    override fun onStartInput(e: EditorInfo, restarting: Boolean) {
        super.onStartInput(e, restarting)
        resetWord(); undo = null; lastGlide = null; log.clear(); lastMark = 0; meta = 0; copiedHidden = false; autoSpace = false; selStart = e.initialSelStart; selEnd = e.initialSelEnd
        val cls = e.inputType and InputType.TYPE_MASK_CLASS; val v = e.inputType and InputType.TYPE_MASK_VARIATION
        val text = cls == InputType.TYPE_CLASS_TEXT
        val pass = text && v in setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) || cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        field = if (!text) 0 else when (v) { InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> 1; InputType.TYPE_TEXT_VARIATION_URI -> 2; else -> 0 }
        noSuggest = !text || pass || field != 0 || e.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        noLearn = pass || e.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        mode = when (cls) { InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> Mode.NUMPAD; InputType.TYPE_CLASS_PHONE -> Mode.PHONE; else -> Mode.LETTERS }
    }

    override fun onStartInputView(e: EditorInfo, restarting: Boolean) {
        super.onStartInputView(e, restarting)
        locked = keyguard; val words = if (locked) NoWords else store; engine.suggester.user = words; engine.glide.user = words
        // El permiso de contactos se puede retirar con el teclado en marcha.
        if (prefs.contacts && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) store.loadContacts(false)
        store.sweep()
        WindowState.of(this, fold).let { if (it != win) { win = it; rebuild = true } }
        if (rebuild) setInputView(build())
        if (!restarting) { closeInner(false); closePanel() }
        buildStrip(); if (panel == null) showKeys(); applyMode(); manualShift = false; kb.shift = 0; updateShift(); suggest(); chips()
    }

    override fun onFinishInputView(f: Boolean) {
        ic?.finishComposingText(); resetWord(); voice.stop(); closeInner(false); if (::kb.isInitialized) { kb.cancel(); strip.inline(emptyList()) }; store.sweep()
        super.onFinishInputView(f)
    }

    override fun onUpdateSelection(os: Int, oe: Int, ns: Int, ne: Int, cs: Int, ce: Int) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce)
        if (inner != null) return
        selStart = ns; selEnd = ne
        // El usuario ha llevado el cursor a otro sitio: se cierra la palabra en curso.
        if (composing.isNotEmpty() && cs >= 0 && (ns != ce || ne != ce) && swipeEnd < 0) { ic?.finishComposingText(); resetWord(); suggest() }
        if (composing.isEmpty()) updateShift()
    }

    private fun applyMode() {
        val a = currentInputEditorInfo; val act = (a?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noAct = (a?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        val icon = if (noAct || inner != null) R.drawable.ic_enter else when (act) {
            EditorInfo.IME_ACTION_SEARCH -> R.drawable.ic_search; EditorInfo.IME_ACTION_SEND -> R.drawable.ic_send; EditorInfo.IME_ACTION_DONE -> R.drawable.ic_check
            EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_GO -> R.drawable.ic_next; EditorInfo.IME_ACTION_PREVIOUS -> R.drawable.ic_prev; else -> R.drawable.ic_enter
        }
        val s = LayoutSpec(lang, prefs.numberRow, prefs.symbolHints, prefs.languages.size > 1, win.large && !prefs.floating && !oneHanded, icon, a?.actionLabel?.toString()?.takeIf { it.length < 9 && !noAct && inner == null }, if (inner != null) 0 else field, prefs.variant, prefs.programmerRow)
        kb.glide = prefs.glide && (inner != null || !noSuggest); kb.active = metaKeys()
        kb.spaceLabel = if (prefs.multilingual && prefs.languages.size > 1) (listOf(lang) + (prefs.languages - lang)).let { l -> l.take(3).joinToString(" · ") { it.uppercase() } + if (l.size > 3) " …" else "" } else Languages.of(lang).name.substringBefore(" / ")
        kb.setRows(when (mode) {
            Mode.LETTERS -> Layouts.letters(s); Mode.SYMBOLS -> Layouts.symbols(s, false); Mode.SYMBOLS2 -> Layouts.symbols(s, true)
            Mode.NUMPAD -> Layouts.numpad(s, false); Mode.PHONE -> Layouts.numpad(s, true); Mode.MORSE -> Layouts.morse(s)
        }, mode < Mode.NUMPAD, if (win.large && mode >= Mode.NUMPAD) 480 * ui.dp else 0f)
    }

    private fun updateShift() {
        if (!::kb.isInitialized || kb.shift == 2 || manualShift || kb.shiftHeld) return
        val caps = if (!prefs.autocaps || field != 0) 0 else if (inner != null) { if (inner!!.tag == "emoji") 0 else ic?.getCursorCapsMode(InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) ?: 0 }
        else currentInputEditorInfo?.let { e ->
            val cls = e.inputType and InputType.TYPE_MASK_CLASS
            if (cls == InputType.TYPE_CLASS_TEXT && !noSuggest) ic?.getCursorCapsMode(capsType(e.inputType)) else ic?.getCursorCapsMode(e.inputType)
        } ?: 0
        kb.shift = if (caps != 0) 1 else 0
    }

    // ------------------------------------------------------------ Teclas
    override fun onPress(code: Int) {
        if (prefs.haptic > 0) vibrate(code)
        if (prefs.sound > 0) getSystemService(AudioManager::class.java).playSoundEffect(when (code) {
            Code.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR; Code.DELETE -> AudioManager.FX_KEYPRESS_DELETE; Code.ENTER -> AudioManager.FX_KEYPRESS_RETURN; else -> AudioManager.FX_KEYPRESS_STANDARD
        }, prefs.sound / 100f)
    }

    override fun onText(text: String, x: Float, y: Float) {
        voiceOff(); val ic = ic ?: return; undo = null; lastGlide = null; copiedHidden = true
        val c = text.singleOrNull()
        if (meta != 0 && c != null && shortcutKey(c)) return
        if (composing.isEmpty()) mark(WORD)
        ic.beginBatchEdit()
        if (c != null && (c.isLetter() && c !in "ªº" || isJoiner(c) && composing.isNotEmpty())) {
            if (glided) { commitWord(composing, false); ic.commitText(" ", 1) }
            autoSpace = false
            if (predictive()) {
                if (composing.isEmpty()) adopt(ic)
                taps += Tap(c, x, y); composing += c; ic.setComposingText(composing, 1)
            } else ic.commitText(text, 1)
            if (kb.shift == 1 && !kb.shiftHeld) { kb.shift = 0; manualShift = false }
        } else {
            val punct = c != null && c in ".,;:!?)]}…"
            val spaced = autoSpace
            if (composing.isNotEmpty()) finishWord(punct)
            if (punct && spaced && ic.getTextBeforeCursor(1, 0) == " ") { ic.deleteSurroundingText(1, 0); ic.commitText("$text ", 1); autoSpace = true }
            else { ic.commitText(text, 1); autoSpace = false }
            manualShift = false
        }
        ic.endBatchEdit()
        if (mode == Mode.SYMBOLS && c == '\'') setMode(Mode.LETTERS)
        updateShift(); suggest()
    }

    private fun predictive() = prefs.suggestions && (inner?.tag == "translate" && !private || inner == null && !noSuggest)

    /** Si el cursor está al final de una palabra ya escrita, se retoma para poder corregirla. */
    private fun adopt(ic: InputConnection) {
        val w = trailingWord(ic)
        if (w.isEmpty() || w.length > 30 || inner != null || ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true || selStart != selEnd || selStart < w.length) return
        // En navegadores la selección que nos avisan puede ir con retraso: se pregunta al campo antes de tocar nada.
        val x = ic.getExtractedText(ExtractedTextRequest(), 0); val end = if (x != null && x.selectionEnd >= 0) { if (x.selectionStart != x.selectionEnd) return; x.startOffset + x.selectionEnd } else selStart
        if (end < w.length || ic.getTextBeforeCursor(w.length, 0)?.toString() != w || !ic.setComposingRegion(end - w.length, end)) return
        composing = w; taps.clear(); w.forEach { taps += Tap(it) }
    }
    private fun trailingWord(ic: InputConnection) = ic.getTextBeforeCursor(40, 0)?.takeLastWhile { it.isLetter() || isJoiner(it) }?.toString().orEmpty().trimStart('\'')

    override fun onCode(code: Int, repeat: Boolean) {
        val key = when (code) { Code.ESC -> KeyEvent.KEYCODE_ESCAPE; Code.TAB -> KeyEvent.KEYCODE_TAB; Code.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT; Code.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT; Code.HOME -> KeyEvent.KEYCODE_MOVE_HOME; Code.END -> KeyEvent.KEYCODE_MOVE_END
            Code.DELETE -> if (meta != 0) KeyEvent.KEYCODE_DEL else 0; Code.ENTER -> if (meta != 0) KeyEvent.KEYCODE_ENTER else 0; Code.SPACE -> if (meta != 0) KeyEvent.KEYCODE_SPACE else 0; else -> 0 }
        if (key != 0) { voiceOff(); ic?.finishComposingText(); resetWord(); sendKey(key, meta); setMeta(0); updateShift(); suggest(); return }
        when (code) {
            Code.CTRL -> setMeta(meta xor CTRL); Code.ALT -> setMeta(meta xor ALT)
            Code.SHIFT -> shift()
            Code.DELETE -> delete()
            Code.SPACE -> space()
            Code.ENTER -> enter()
            Code.SYMBOLS -> setMode(Mode.SYMBOLS); Code.SYMBOLS2 -> setMode(Mode.SYMBOLS2); Code.LETTERS -> setMode(Mode.LETTERS); Code.NUMPAD -> setMode(Mode.NUMPAD)
            Code.EMOJI -> tool(Tool.EMOJI); Code.LANG -> nextLang(); Code.SETTINGS -> tool(Tool.SETTINGS); Code.ONE_HAND -> tool(Tool.ONE_HAND); Code.FLOATING -> tool(Tool.FLOATING)
            Code.HIDE -> requestHideSelf(0)
            Code.DOT, Code.DASH -> { h.removeCallbacks(morseEnd); morse += if (code == Code.DOT) "." else "-"; strip.message(morse.replace('.', '•').replace('-', '—') + "   " + Layouts.MORSE[morse].orEmpty(), false) { morse = ""; strip.clearMessage() }; h.postDelayed(morseEnd, 850) }
        }
    }
    private val morseEnd = Runnable { val s = Layouts.MORSE[morse]; morse = ""; strip.clearMessage(); if (s != null) onText(if (kb.shift > 0) s.up() else s, -1f, -1f) }

    private fun setMode(m: Mode) { mode = m; applyMode() }

    private fun setMeta(m: Int) { meta = m; kb.active = metaKeys() }
    private fun metaKeys() = buildSet { if (meta and CTRL != 0) add(Code.CTRL); if (meta and ALT != 0) add(Code.ALT) }
    /** Ctrl o Alt con una letra o cifra: se envía como en un teclado físico. */
    private fun shortcutKey(c: Char): Boolean {
        val k = KeyEvent.keyCodeFromString("KEYCODE_${c.uppercaseChar()}"); if (k == KeyEvent.KEYCODE_UNKNOWN) return false
        ic?.finishComposingText(); resetWord(); sendKey(k, meta or if (kb.shift > 0) KeyEvent.META_SHIFT_ON else 0); setMeta(0); suggest(); return true
    }

    private fun nextLang(to: String? = null) {
        val l = prefs.languages; lang = to ?: l[(l.indexOf(lang) + 1) % l.size]; prefs.activeLang = lang
        ic?.finishComposingText(); resetWord(); engine.configure(prefs, lang) { h.post { suggest() } }; applyMode()
    }

    private fun shift() {
        val ic = ic ?: return
        val sel = ic.getSelectedText(0)?.toString()
        if (!sel.isNullOrEmpty() && sel.any { it.isLetter() }) {
            val low = sel.low(); val title = Regex("(^|[\\s¿¡\"(])(\\p{L})").replace(low) { it.groupValues[1] + it.groupValues[2].capFirst() }; val up = sel.up()
            val next = when (sel) { low -> title; up -> low; else -> up }
            val s = if (inner != null) inner!!.selectionStart else min(selStart, selEnd)
            ic.beginBatchEdit(); ic.commitText(next, 1); ic.setSelection(s, s + next.length); ic.endBatchEdit(); return
        }
        val now = SystemClock.uptimeMillis()
        kb.shift = if (kb.shift != 2 && now - lastShift < 320) 2 else if (kb.shift == 0) 1 else 0
        lastShift = now; manualShift = true
    }

    private fun delete() {
        voiceOff(); val ic = ic ?: return; autoSpace = false; copiedHidden = true; mark(DELETE)
        lastGlide?.let { g ->
            lastGlide = null
            if (ic.getTextBeforeCursor(g.length, 0)?.toString() == g) { ic.deleteSurroundingText(g.length, 0); updateShift(); suggest(); return }
        }
        undo?.let { (typed, done, sep) ->
            undo = null
            if (ic.getTextBeforeCursor(done.length + sep.length, 0)?.toString() == done + sep) {
                // Deshace la autocorrección y recuerda lo que el usuario quería escribir.
                ic.beginBatchEdit(); ic.deleteSurroundingText(done.length + sep.length, 0); ic.commitText(typed + sep, 1); ic.endBatchEdit()
                if (!private && field == 0 && prefs.learn) { store.unlearn(done); store.learn(null, typed); store.learn(null, typed) }
                updateShift(); suggest(); return
            }
        }
        if (!ic.getSelectedText(0).isNullOrEmpty()) { ic.commitText("", 1); resetWord() }
        else if (composing.isNotEmpty()) {
            if (glided) { composing = ""; taps.clear(); glided = false } else { composing = composing.dropLast(1); if (taps.isNotEmpty()) taps.removeAt(taps.size - 1) }
            ic.setComposingText(composing, 1); if (composing.isEmpty()) ic.finishComposingText()
        } else {
            val b = ic.getTextBeforeCursor(24, 0)
            if (b.isNullOrEmpty()) { if (inner == null) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
            else {
                // Un emoji compuesto se borra entero.
                val it = android.icu.text.BreakIterator.getCharacterInstance(); it.setText(b.toString()); val end = it.last(); ic.deleteSurroundingText(end - it.previous(), 0)
            }
        }
        if (kb.shift != 2) manualShift = false
        updateShift(); suggest()
    }

    private fun space() {
        voiceOff(); val ic = ic ?: return; val now = SystemClock.uptimeMillis(); copiedHidden = true; lastGlide = null
        mark(WORD)
        if (prefs.shortcutAutoExpand) shortcutAt()?.let { (n, v) -> ic.beginBatchEdit(); useShortcut(n, v); ic.commitText(" ", 1); ic.endBatchEdit(); undo = null; lastSpace = now; updateShift(); suggest(); return }
        ic.beginBatchEdit()
        if (composing.isNotEmpty()) { val g = if (glided) "$composing " else null; finishWord(true, " "); lastGlide = g }
        else {
            val b = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (prefs.doubleSpace && field == 0 && now - lastSpace < 900 && b.length == 2 && b[1] == ' ' && (b[0].isLetterOrDigit() || b[0] in ")\"'»")) { ic.deleteSurroundingText(1, 0); ic.commitText(". ", 1); undo = null; lastSpace = 0; ic.endBatchEdit(); updateShift(); suggest(); return }
            if (!(autoSpace && b.endsWith(" "))) ic.commitText(" ", 1)
            undo = null
        }
        ic.endBatchEdit(); autoSpace = false; lastSpace = now; manualShift = false
        if (mode == Mode.SYMBOLS || mode == Mode.SYMBOLS2) setMode(Mode.LETTERS)
        updateShift(); suggest()
    }

    private fun enter() {
        voiceOff(); val ic = ic ?: return; lastGlide = null
        if (inner?.tag == "emoji") { closeInner(true); return }
        if (inner?.tag == "translate") { currentInputConnection?.finishComposingText(); inner?.setText(""); resetWord(); return }
        mark(WORD); if (composing.isNotEmpty()) finishWord(false)
        val o = currentInputEditorInfo?.imeOptions ?: 0; val a = o and EditorInfo.IME_MASK_ACTION; val id = currentInputEditorInfo?.actionId ?: 0
        if (o and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 && currentInputEditorInfo?.actionLabel != null && id != 0) ic.performEditorAction(id)
        else if (o and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 && a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED) ic.performEditorAction(a)
        else if (currentInputEditorInfo?.inputType == InputType.TYPE_NULL) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        else ic.commitText("\n", 1)
        manualShift = false; updateShift(); suggest()
    }

    // ------------------------------------------------------------ Palabras
    private fun resetWord() { composing = ""; taps.clear(); glided = false; result = null; resultFor = ""; seq++ }

    private fun prevWord(): String? {
        val t = ic?.getTextBeforeCursor(60, 0)?.toString().orEmpty().let { if (composing.isNotEmpty() && it.endsWith(composing)) it.dropLast(composing.length) else it }
        val s = t.trimEnd(' '); if (s.isEmpty() || !s.last().isLetter()) return null
        return s.takeLastWhile { it.isLetter() || isJoiner(it) }
    }

    private fun shape(s: String, typed: String) = when {
        typed.length > 1 && typed.all { it.isUpperCase() || !it.isLetter() } || kb.shift == 2 && typed.isEmpty() -> s.up()
        typed.firstOrNull()?.isUpperCase() == true -> s.capFirst()
        else -> s
    }

    /** [short]: texto de un atajo que coincide con lo escrito. Devuelve tres huecos: lo escrito, la mejor propuesta y otra. */
    private fun compute(t: List<Tap>, prev: String?, short: String? = null): Result {
        val r = engine.suggester.suggest(t, prev, kb.geometry); val typed = String(CharArray(t.size) { t[it].c })
        var items = r.items.map { if (t.isEmpty() || it.exact) it else it.copy(text = shape(it.text, typed)) }; var auto = r.auto
        if (short != null) { items = (items.take(1) + Suggestion(short, 0f, lang = SHORTCUT) + items.drop(1)).take(3); auto = -1 }
        // El emoji ocupa el hueco derecho, sin desplazar la corrección del centro.
        else if (t.isNotEmpty() && prefs.emojiSuggestions && !engine.suggester.isVeryCommon(typed)) EmojiData.suggest(typed, prefs.languages)?.let { e -> items = (items + Suggestion("", 0f)).take(2) + Suggestion(e, 0f, lang = EMOJI) }
        return Result(items, auto)
    }

    private fun suggest() {
        if (!::strip.isInitialized || strip.status != null || panel?.tag == "ink") return
        if (inner?.tag == "emoji" || !predictive()) { strip.show(null, false); return }
        if (glided) return
        val t = taps.toList(); val prev = prevWord(); val short = shortcutAt()?.second; val id = ++seq; val key = composing
        val before = ic?.getTextBeforeCursor(1, 0); kb.likely = emptySet()
        if (t.isEmpty() && before.isNullOrEmpty()) { result = null; strip.show(null, false); return }
        engine.exec.execute {
            val r = compute(t, prev, short); val next = if (prefs.dynamicHitbox && t.isNotEmpty()) engine.suggester.nextChars(key) else emptySet()
            h.post { if (id == seq) { kb.likely = next; result = r; resultFor = key; strip.show(r, t.isNotEmpty()) } }
        }
    }

    /** Cierra la palabra en curso; con [correct] aplica la autocorrección si procede. */
    private fun finishWord(correct: Boolean, sep: String = "") {
        val typed = composing; val ic = ic ?: return
        if (typed.isEmpty()) return
        var out = typed
        if (correct && prefs.autocorrect && !glided && predictive()) {
            val r = result?.takeIf { resultFor == typed } ?: compute(taps.toList(), prevWord())
            if (r.auto >= 0) out = r.items[r.auto].text
        }
        commitWord(out, out != typed); if (sep.isNotEmpty()) ic.commitText(sep, 1)
        undo = if (out != typed) Triple(typed, out, sep) else null
    }

    private fun commitWord(w: String, corrected: Boolean) {
        val ic = ic ?: return; val prev = prevWord()
        if (corrected && inner == null) ic.commitCorrection(CorrectionInfo(max(0, selStart - composing.length), composing, w))
        ic.commitText(w, 1); learn(prev, w); resetWord()
    }

    private fun learn(prev: String?, w: String) {
        if (w.isEmpty() || !w.all { it.isLetter() || isJoiner(it) }) return
        engine.exec.execute { engine.suggester.observe(w) }
        if (!private && field == 0 && prefs.learn && inner == null) store.learn(prev, if (prev == null && w.drop(1).none { it.isUpperCase() }) w.low() else w)
    }

    override fun pick(index: Int) {
        val p = result?.items?.getOrNull(index)?.takeIf { it.text.isNotEmpty() } ?: return; val s = p.text; val ic = ic ?: return
        undo = null; lastGlide = null; mark(WORD)
        if (p.lang == SHORTCUT) { shortcutAt()?.let { (n, v) -> ic.beginBatchEdit(); useShortcut(n, v); ic.endBatchEdit() }; updateShift(); suggest(); return }
        if (p.lang == EMOJI) { ic.beginBatchEdit(); if (composing.isNotEmpty()) { finishWord(false); ic.commitText(" ", 1) }; ic.commitText(s, 1); ic.endBatchEdit(); recentEmoji(s); suggest(); return }
        val wasGlide = glided
        ic.beginBatchEdit()
        if (panel?.tag == "ink") { ic.setComposingText(s, 1); composing = s; ic.endBatchEdit(); commitInk(); return }
        val shifted = if (composing.isEmpty() && kb.shift > 0) (if (kb.shift == 2) s.up() else s.capFirst()) else s
        if (composing.isEmpty() && autoSpace.not() && ic.getTextBeforeCursor(1, 0)?.lastOrNull()?.isWhitespace() == false) ic.commitText(" ", 1)
        if (' ' in shifted || '@' in shifted) { ic.commitText(shifted, 1); resetWord() } else commitWord(shifted, false)
        ic.commitText(" ", 1); ic.endBatchEdit(); if (wasGlide) lastGlide = "$shifted "; autoSpace = true; manualShift = false; updateShift(); suggest()
    }

    override fun forget(index: Int) {
        val s = result?.items?.getOrNull(index)?.takeIf { it.text.isNotEmpty() && it.lang != SHORTCUT && it.lang != EMOJI }?.text ?: return
        if (locked) return
        store.block(s); toast(getString(R.string.word_blocked, s)); suggest()
    }

    // ------------------------------------------------------------ Gestos
    override fun onCursor(steps: Int) {
        voiceOff(); val ic = ic ?: return
        if (composing.isNotEmpty()) { ic.finishComposingText(); resetWord() }
        val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(kotlin.math.abs(steps)) {
            val near = if (steps < 0) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0)
            if (near.isNullOrEmpty()) return // sin texto al lado, la flecha sacaría el foco del campo
            sendKey(key, 0)
        }
    }
    override fun onCursorEnd() { updateShift(); suggest() }

    private fun sendKey(k: Int, meta: Int) {
        inner?.let { e -> val t = SystemClock.uptimeMillis(); e.onKeyDown(k, KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0, meta)); return }
        val t = SystemClock.uptimeMillis(); val fl = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        currentInputConnection?.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0, meta, -1, 0, fl)); currentInputConnection?.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, k, 0, meta, -1, 0, fl))
    }

    override fun onDeleteSwipe(words: Int, done: Boolean) {
        val ic = ic ?: return
        if (swipeEnd < 0) {
            ic.finishComposingText(); resetWord(); undo = null; lastGlide = null; mark(WORD)
            val known = inner?.selectionEnd ?: ic.getExtractedText(ExtractedTextRequest(), 0)?.let { it.startOffset + it.selectionEnd }
            swipeEnd = known ?: selEnd.coerceAtLeast(0); swipeBlind = known == null
            swipeText = (ic.getSelectedText(0)?.let { "" } ?: ic.getTextBeforeCursor(1000, 0)?.toString()).orEmpty()
        }
        var i = swipeText.length
        repeat(words) { while (i > 0 && !swipeText[i - 1].isLetterOrDigit()) i--; while (i > 0 && swipeText[i - 1].isLetterOrDigit()) i-- }
        val n = swipeText.length - i; val from = swipeEnd - n
        // Si el campo no dice dónde está el cursor no se marca nada: se borra contando hacia atrás al soltar.
        if (!swipeBlind && from in 0..swipeEnd) ic.setSelection(from, swipeEnd)
        if (done) { if (words > 0) { if (swipeBlind || from < 0) ic.deleteSurroundingText(n, 0) else ic.commitText("", 1) }; swipeEnd = -1; updateShift(); suggest() }
    }
    private var swipeText = ""
    private var swipeBlind = false

    private fun three(l: List<Suggestion>) = Result(listOf(l.getOrNull(1), l[0], l.getOrNull(2)).map { it ?: Suggestion("", 0f) }, 1)

    override fun onGlide(xs: FloatArray, ys: FloatArray, done: Boolean) {
        val sh = kb.shift; val geo = kb.geometry
        fun cased(r: List<Suggestion>) = r.take(3).map { s -> s.copy(text = if (sh == 2) s.text.up() else if (sh == 1) s.text.capFirst() else s.text) }
        val prev = composing.ifEmpty { prevWord() }
        if (!done) {
            // Mientras se desliza solo se enseña la candidata: el texto no cambia hasta levantar el dedo.
            if (previewing || !predictive()) return
            previewing = true; val id = ++seq
            engine.exec.execute { val r = engine.glide.decode(xs, ys, prev, geo); h.post { previewing = false; if (id == seq && r.isNotEmpty()) strip.show(three(cased(r)), true) } }
            return
        }
        voiceOff(); undo = null; lastGlide = null; copiedHidden = true; autoSpace = false; val id = ++seq
        engine.exec.execute {
            val r = engine.glide.decode(xs, ys, prev, geo)
            h.post {
                if (id != seq) return@post
                val ic = ic ?: return@post; if (r.isEmpty()) { suggest(); return@post }
                val items = cased(r); mark(WORD)
                ic.beginBatchEdit()
                if (composing.isNotEmpty()) { finishWord(true); ic.commitText(" ", 1); undo = null }
                else ic.getTextBeforeCursor(1, 0)?.lastOrNull()?.let { if (it.isLetterOrDigit() || it in ".,;:!?)") ic.commitText(" ", 1) }
                if (!predictive()) ic.commitText(items[0].text, 1)
                else {
                    composing = items[0].text; taps.clear(); composing.forEach { taps += Tap(it) }; glided = true
                    ic.setComposingText(composing, 1); result = three(items); resultFor = composing; strip.show(result, true)
                }
                ic.endBatchEdit()
                if (kb.shift == 1) { kb.shift = 0; manualShift = false }
            }
        }
    }

    override fun onSpaceLong() {
        if (prefs.languages.size > 1) {
            val m = android.widget.PopupWindow(this); val c = ui.col().apply { background = ui.shape(ui.t.popup, 14); setPadding(ui.px(8), ui.px(8), ui.px(8), ui.px(8)) }
            prefs.languages.forEach { l -> c.addView(ui.button(Languages.of(l).name, if (l == lang) ui.t.accent else 0, if (l == lang) ui.t.onAccent else ui.t.text) { nextLang(l); m.dismiss() }, ui.lp(200, 44)) }
            c.addView(ui.button(getString(R.string.other_keyboards), 0) { m.dismiss(); getSystemService(InputMethodManager::class.java).showInputMethodPicker() }, ui.lp(200, 44))
            m.contentView = c; m.setBackgroundDrawable(null); m.isOutsideTouchable = true; m.isTouchable = true; m.elevation = 8 * ui.dp; m.showAtLocation(kb, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, navPad + ui.px(64))
        } else getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    // ------------------------------------------------------------ Herramientas y paneles
    private fun openPanel(v: View, tag: String, hideStrip: Boolean) {
        ic?.finishComposingText(); resetWord(); closeInner(false); closePanel()
        val height = max(kb.wantedHeight, ui.px(216)); v.tag = tag; panel = v; body.visibility = View.VISIBLE
        body.addView(v, FrameLayout.LayoutParams(-1, height + if (hideStrip) ui.px(44) else 0)); kb.visibility = View.GONE; strip.visibility = if (hideStrip) View.GONE else View.VISIBLE
    }
    private fun closePanel() { extra.removeAllViews(); panel?.let { body.removeView(it) }; panel = null; if (::kb.isInitialized) showKeys() }
    /** Con un teclado físico conectado basta la barra de sugerencias. */
    private fun showKeys() { kb.visibility = View.VISIBLE; strip.visibility = View.VISIBLE; body.visibility = if (hardKb) View.GONE else View.VISIBLE }

    override fun keyboard() { if (panel?.tag == "ink") commitInk(false); closePanel(); closeInner(true); setMode(Mode.LETTERS); updateShift(); suggest(); chips() }
    override fun toolsMenu() = openPanel(Panels.tools(ui, this), "tools", true)

    override fun tool(t: Tool) {
        voiceOff()
        if (t in PERSONAL && keyguard) { toast(getString(R.string.unlock_first)); return }
        when (t) {
            Tool.CLIPBOARD -> openPanel(Panels.clipboard(ui, this), "clip", true)
            Tool.EDIT -> openPanel(Panels.edit(ui, this), "edit", true)
            Tool.EMOJI -> openPanel(Panels.emoji(ui, this), "emoji", true)
            Tool.HAND -> if (!Languages.of(lang).latin) toast(getString(R.string.hand_latin)) else { openPanel(Panels.hand(ui, this), "ink", false); strip.show(null, false); engine.heavy.execute { engine.hand } }
            Tool.TRANSLATE -> { closePanel(); openTranslate() }
            Tool.RESIZE -> { closePanel(); extra.addView(Panels.resize(ui, this, ::resizeRows), FrameLayout.LayoutParams(-1, ui.px(48))) }
            Tool.SETTINGS, Tool.THEME -> settings(if (t == Tool.THEME) "theme" else null)
            Tool.ONE_HAND -> { closePanel(); if (!win.oneHandAllowed) toast(getString(R.string.onehand_wide)) else { prefs.floating = false; prefs.oneHand = if (prefs.oneHand == 0) 2 else 0 } }
            Tool.FLOATING -> { closePanel(); prefs.oneHand = 0; prefs.floating = !prefs.floating }
            Tool.SPLIT -> { closePanel(); if (win.large) prefs.split = !prefs.split else toast(getString(R.string.split_narrow)) }
            Tool.INCOGNITO -> { closePanel(); prefs.incognito = !prefs.incognito; if (prefs.incognito) { copied = null; log.clear() }; toast(getString(if (prefs.incognito) R.string.incognito_on else R.string.incognito_off)) }
            Tool.MORSE -> { closePanel(); setMode(if (mode == Mode.MORSE) Mode.LETTERS else Mode.MORSE) }
            Tool.UNDO -> undo(false); Tool.REDO -> undo(true)
        }
    }

    private fun settings(page: String?) { if (keyguard) { toast(getString(R.string.unlock_first)); return }; requestHideSelf(0); startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("page", page)) }

    override fun type(text: String) { mark(WORD); ic?.let { it.finishComposingText(); resetWord(); if (panel?.tag == "ink") inkClear(); it.commitText(text, 1) }; autoSpace = false }
    override fun code(code: Int) { if (panel?.tag == "ink" && (code == Code.SPACE || code == Code.ENTER) && composing.isNotEmpty()) { commitInk(code == Code.SPACE); if (code == Code.SPACE) return }
        if (panel?.tag == "ink" && code == Code.DELETE && composing.isNotEmpty()) { ic?.setComposingText("", 1); resetWord(); inkClear(); strip.show(null, false); return }
        onCode(code, false) }
    override fun toast(s: String) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }
    override fun move(key: Int, select: Boolean) = sendKey(key, if (select) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0)
    override fun menu(id: Int) { ic?.performContextMenuAction(id) }

    // ------------------------------------------------------------ Deshacer y rehacer
    /** Anota cómo estaba el campo antes de un cambio. Nunca en contraseñas, incógnito ni con la pantalla bloqueada. */
    private fun mark(kind: Int) {
        if (inner != null || private || locked || kind == DELETE && lastMark == DELETE) return
        lastMark = kind; val (b, a) = around() ?: run { log.clear(); return }; log.push(b, a)
    }
    private fun around(): Pair<String, String>? {
        val c = currentInputConnection ?: return null; val b = c.getTextBeforeCursor(CONTEXT, 0) ?: return null
        return if (b.length >= CONTEXT) null else b.toString() + c.getSelectedText(0)?.toString().orEmpty() to c.getTextAfterCursor(200, 0)?.toString().orEmpty()
    }
    override fun undo(redo: Boolean) {
        ic?.finishComposingText(); resetWord(); undo = null; lastGlide = null; lastMark = 0
        val c = ic ?: return
        val s = if (inner == null && !private && !locked && c.getSelectedText(0).isNullOrEmpty()) around()?.let { (b, a) -> if (redo) log.redo(b, a) else log.undo(b, a) } else null
        // Sin historial propio, se pide a la aplicación que deshaga ella.
        if (s == null) c.performContextMenuAction(if (redo) android.R.id.redo else android.R.id.undo)
        else { c.beginBatchEdit(); if (s.delete > 0) c.deleteSurroundingText(s.delete, 0); if (s.insert.isNotEmpty()) c.commitText(s.insert, 1); c.endBatchEdit() }
        updateShift(); suggest()
    }

    // ------------------------------------------------------------ Atajos de texto
    /** Atajo justo antes del cursor: cuánto ocupa lo escrito y su texto. Vale con símbolos y cifras («;mail»). */
    private fun shortcutAt(): Pair<Int, String>? {
        if (locked || inner != null || noSuggest || store.shortcuts.isEmpty()) return null
        val t = Shortcuts.token(ic?.getTextBeforeCursor(50, 0))
        return store.shortcuts[t.low()]?.let { t.length to it } ?: store.shortcuts[composing.low()]?.let { composing.length to it }
    }
    private fun useShortcut(n: Int, v: String) { val c = ic ?: return; c.finishComposingText(); resetWord(); c.deleteSurroundingText(n, 0); c.commitText(Shortcuts.expand(v) { clipText() }, 1); autoSpace = false }
    private fun clipText(): String? = if (private || keyguard) null else getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { !sensitive(it.description) }?.getItemAt(0)?.text?.toString()

    // ------------------------------------------------------------ Fichas de un toque
    private fun chips() {
        if (!::strip.isInitialized) return
        h.removeCallbacks(chipsRun); val l = ArrayList<Chip>(); val now = SystemClock.elapsedRealtime()
        val c = copied?.takeIf { now - it.time < COPIED_MS }; if (c == null) copied = null
        val fresh = c != null && !copiedHidden && !private && !locked && inner == null
        if (fresh) { l += Chip(c!!.label, R.drawable.ic_clipboard) { copied = null; type(c.text); chips() }; h.postDelayed(chipsRun, c.time + COPIED_MS - now) }
        if (inner == null) (when (field) { 1 -> EMAIL; 2 -> URL; else -> emptyList() }).forEach { t -> l += Chip(t) { type(t) } }
        strip.chips(l, fresh)
    }
    private val chipsRun = Runnable { chips() }

    // ------------------------------------------------------------ Autocompletar del gestor de contraseñas
    // Es la API pública de estilos; lint la marca por la clase base interna de la biblioteca.
    @SuppressLint("RestrictedApi")
    @RequiresApi(30)
    override fun onCreateInlineSuggestionsRequest(x: Bundle): InlineSuggestionsRequest? {
        // Android lo pide antes de crear la vista.
        val ui = if (::ui.isInitialized) ui else Ui(this, KbTheme.load(this, prefs)); val t = ui.t; val text = { size: Float, color: Int -> TextViewStyle.Builder().setTextColor(color).setTextSize(size).build() }
        val style = InlineSuggestionUi.newStyleBuilder().setSingleIconChipStyle(ViewStyle.Builder().setBackground(Icon.createWithResource(this, R.drawable.inline_chip).setTint(t.popup)).build())
            .setChipStyle(ViewStyle.Builder().setBackground(Icon.createWithResource(this, R.drawable.inline_chip).setTint(t.popup)).setPadding(ui.px(10), 0, ui.px(10), 0).build())
            .setTitleStyle(text(14f, t.text)).setSubtitleStyle(text(12f, t.hint)).build()
        val spec = InlinePresentationSpec.Builder(Size(ui.px(60), ui.px(36)), Size(ui.px(260), ui.px(38))).setStyle(UiVersions.newStylesBuilder().addStyle(style).build()).build()
        return InlineSuggestionsRequest.Builder(listOf(spec)).setMaxSuggestionCount(6).build()
    }

    @RequiresApi(30)
    override fun onInlineSuggestionsResponse(r: InlineSuggestionsResponse): Boolean {
        val l = r.inlineSuggestions; val id = ++inlineSeq; if (!::strip.isInitialized) return false
        if (l.isEmpty()) { strip.inline(emptyList()); return false }
        val views = arrayOfNulls<View>(l.size); var left = l.size
        l.forEachIndexed { i, s -> s.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), mainExecutor) { v -> views[i] = v; if (--left == 0 && id == inlineSeq) strip.inline(views.filterNotNull()) } }
        return true
    }
    private var inlineSeq = 0

    // ------------------------------------------------------------ Teclado físico
    private val hardDown = HashSet<Int>()
    override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
        if (!hardKb || !isInputViewShown || inner != null || e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) return super.onKeyDown(k, e)
        val u = e.unicodeChar; val c = u.toChar()
        when {
            k == KeyEvent.KEYCODE_DEL && composing.isNotEmpty() -> delete()
            k == KeyEvent.KEYCODE_SPACE && predictive() -> space()
            // Letras y signos pasan por el motor; las teclas muertas y las demás siguen su curso normal.
            u != 0 && u and KeyCharacterMap.COMBINING_ACCENT == 0 && !c.isISOControl() && !c.isWhitespace() && predictive() -> onText(c.toString(), -1f, -1f)
            else -> { if (composing.isNotEmpty() && !KeyEvent.isModifierKey(k)) { ic?.finishComposingText(); resetWord(); suggest() }; return super.onKeyDown(k, e) }
        }
        hardDown += k; return true
    }
    override fun onKeyUp(k: Int, e: KeyEvent) = hardDown.remove(k) || super.onKeyUp(k, e)

    // ------------------------------------------------------------ Campo interno (buscador y traductor)
    private fun openInner(tag: String, hint: String, lead: View, change: (String) -> Unit) {
        ic?.finishComposingText(); resetWord(); closeInner(false); extra.removeAllViews()
        val e = EditText(this).apply {
            this.tag = tag; this.hint = hint; textSize = 16f; setTextColor(ui.t.text); setHintTextColor(ui.t.hint); background = ui.shape(ui.t.key, 18); setPadding(ui.px(14), 0, ui.px(14), 0); isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; showSoftInputOnFocus = false; isCursorVisible = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable) = change(s.toString())
            })
        }
        extra.addView(ui.col().apply { addView(lead, ui.lp(-1, 44)); addView(ui.row().apply { addView(e, ui.lp(0, 40, 1f, 3)); addView(ui.icon(R.drawable.ic_close, getString(R.string.close)) { closeInner(true) }, ui.lp(42, 42)) }, ui.lp(-1, 46)) })
        innerIc = e.onCreateInputConnection(EditorInfo()); inner = e; e.requestFocus(); setMode(Mode.LETTERS); manualShift = false; updateShift(); suggest()
    }

    private fun closeInner(refresh: Boolean) {
        if (inner == null) return
        if (inner?.tag == "translate") currentInputConnection?.finishComposingText()
        h.removeCallbacks(translateRun); inner = null; innerIc = null; extra.removeAllViews(); resetWord()
        if (refresh) { applyMode(); updateShift(); suggest(); chips() }
    }

    override fun searchEmoji() {
        closePanel(); val res = ui.row()
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(res) }
        val tones = prefs.tones
        openInner("emoji", getString(R.string.emoji_search), scroll) { q ->
            res.removeAllViews()
            EmojiData.search(this, q, prefs.languages).map { tones[it.s] ?: it.s }.forEach { e -> res.addView(ui.label(e, 26f).apply { background = ui.ripple(); setOnClickListener {
                currentInputConnection?.commitText(e, 1); recentEmoji(e)
            } }, ui.lp(46, 44)) }
        }
    }

    override fun emoji(s: String) { type(s); recentEmoji(s) }
    private fun recentEmoji(s: String) { if (!private) prefs.recentEmoji = (listOf(s) + prefs.recentEmoji.split(' ').filter { it != s && it.isNotEmpty() }).take(40).joinToString(" ") }
    override fun keepTone(base: String, chosen: String) { if (!private) prefs.tones = if (base == chosen) prefs.tones - base else prefs.tones + (base to chosen) }

    /** En incógnito, los idiomas elegidos solo duran lo que el panel. */
    private fun pair(from: String, to: String) { trFrom = from; trTo = to; if (!private) { prefs.translateFrom = from; prefs.translateTo = to } }

    private fun openTranslate() {
        trFrom = prefs.translateFrom; trTo = prefs.translateTo
        val from = ui.button("…") {}; val to = ui.button("…") {}
        fun names() { from.text = name(trFrom); to.text = name(trTo) }
        names()
        val lead = ui.row().apply {
            addView(from, ui.lp(0, 36, 1f, 3)); addView(ui.icon(R.drawable.ic_swap, getString(R.string.swap)) { pair(trTo, trFrom); names(); h.post(translateRun) }, ui.lp(42, 42)); addView(to, ui.lp(0, 36, 1f, 3))
        }
        openInner("translate", getString(R.string.translate_hint), lead) { h.removeCallbacks(translateRun); h.postDelayed(translateRun, 260) }
        engine.exec.execute {
            val p = translate.pairs()
            h.post {
                if (p.isEmpty()) { inner?.hint = getString(R.string.translate_none); return@post }
                from.setOnClickListener { v -> chooser(v, p.map { it.first }.distinct()) { pair(it, if (p.any { x -> x.first == it && x.second == trTo }) trTo else p.first { x -> x.first == it }.second); names(); h.post(translateRun) } }
                to.setOnClickListener { v -> chooser(v, p.filter { it.first == trFrom }.map { it.second }) { pair(trFrom, it); names(); h.post(translateRun) } }
            }
        }
    }
    private fun name(l: String) = java.util.Locale.forLanguageTag(l).getDisplayLanguage(java.util.Locale.forLanguageTag(getString(R.string.ui_lang))).replaceFirstChar { it.uppercase() }
    private fun chooser(at: View, items: List<String>, pick: (String) -> Unit) {
        val m = android.widget.PopupWindow(this); val c = ui.col()
        items.sortedBy(::name).forEach { l -> c.addView(ui.button(name(l), 0) { pick(l); m.dismiss() }, ui.lp(180, 42)) }
        m.contentView = android.widget.ScrollView(this).apply { background = ui.shape(ui.t.popup, 14); addView(c) }; m.height = min(ui.px(230), ui.px(42) * items.size); m.width = ui.px(180); m.setBackgroundDrawable(null); m.isOutsideTouchable = true; m.isTouchable = true; m.showAsDropDown(at)
    }
    private val translateRun = Runnable {
        val e = inner?.takeIf { it.tag == "translate" } ?: return@Runnable; val s = e.text.toString()
        if (s.isBlank()) { currentInputConnection?.setComposingText("", 1); return@Runnable }
        translate.run(s, trFrom, trTo) { r, err ->
            if (inner !== e || e.text.toString() != s) return@run
            if (r != null) currentInputConnection?.setComposingText(r, 1) else if (err == Translate.DOWNLOAD) {
                val go = translate.downloads()
                strip.message(getString(if (go != null) R.string.translate_get else R.string.translate_missing), false, go?.let { g -> { runCatching {
                    if (Build.VERSION.SDK_INT >= 34) g.send(android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()) else g.send()
                }.onFailure { toast(getString(R.string.android_failed)) }; Unit } }) { strip.clearMessage() }
            } else if (err != null) toast(err)
        }
    }

    // ------------------------------------------------------------ Escritura a mano
    override fun recognize(s: List<Stroke>) {
        val id = ++seq; val prev = prevWord()
        engine.exec.execute {
            val d = engine.suggester.dictionaries
            val sg = engine.suggester; val geo = Languages.of(lang).geometry
            val r = engine.hand.recognize(s, { w -> d.any { k -> k.prefix(w) > 0 } }) { w ->
                val core = w.trim { !it.isLetter() }; if (core.isEmpty()) -6f else d.maxOf { k -> k.find(core).let { n -> if (n > 0) k.logP(n) * .35f else -9f } } + (if (!locked && store.count(core) > 1) 2f else 0f)
            }
                // El reconocedor apenas distingue diacríticos: los repone el diccionario (pritel → přítel).
                .map { t -> if (t.isEmpty() || ' ' in t || sg.isKnown(t)) t else sg.suggest(t.map { Tap(it) }, prev, geo).items.firstOrNull { it.text != t && it.text.length == t.length && it.text.low().map(::fold) == t.low().map(::fold) }?.text?.let { if (t[0].isUpperCase()) it.capFirst() else it } ?: t }.distinct()
            h.post { if (id == seq && r.isNotEmpty() && panel?.tag == "ink") {
                val items = r.map { t -> Suggestion(if (prev == null && kb.shift > 0) t.capFirst() else t, 0f) }
                composing = items[0].text; ic?.setComposingText(composing, 1); result = three(items); strip.show(result, true)
            } }
        }
    }
    private fun inkClear() { fun f(v: View) { if (v is InkView) v.clear() else if (v is android.view.ViewGroup) for (i in 0 until v.childCount) f(v.getChildAt(i)) }; panel?.let(::f) }
    private fun commitInk(space: Boolean = true) {
        if (composing.isNotEmpty()) { ic?.finishComposingText(); if (space) ic?.commitText(" ", 1); val w = composing; resetWord(); if (' ' !in w) learn(null, w) }
        inkClear(); strip.show(null, false); updateShift()
    }

    // ------------------------------------------------------------ Voz
    override fun mic() {
        if (voice.active) { voiceOff(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { settings("mic"); return }
        closePanel(); ic?.finishComposingText(); resetWord(); voiceShown = ""; voice.start(lang)
    }
    private fun voiceOff() { if (voice.active || strip.status != null && morse.isEmpty()) { voice.stop(); voiceEnd() } }
    override fun voiceEnd() { ic?.finishComposingText(); voiceShown = ""; strip.clearMessage(); updateShift(); suggest() }
    override fun voiceDownload(go: () -> Unit) { voice.stop(); strip.message(getString(R.string.voice_get), false, { go(); strip.message(getString(R.string.voice_getting), false) { voiceOff() } }) { voiceOff() } }
    override fun voiceState(msg: String, listening: Boolean) = strip.message(msg, listening) { voiceOff() }
    override fun voiceText(text: String, final: Boolean) {
        val ic = ic ?: return; var t = if (prefs.spokenPunctuation) Voice.punctuate(text, lang) else text
        val b = (ic.getTextBeforeCursor(voiceShown.length + 2, 0)?.toString().orEmpty()).let { if (voiceShown.isNotEmpty() && it.endsWith(voiceShown)) it.dropLast(voiceShown.length) else it }
        if (b.isEmpty() || b.trimEnd().lastOrNull() in listOf('.', '?', '!', '\n', null)) t = t.capFirst()
        if (b.isNotEmpty() && !b.last().isWhitespace() && t.firstOrNull() !in listOf('.', ',', ';', ':', '?', '!', '\n')) t = " $t"
        voiceShown = if (final) "" else t
        if (final) ic.commitText(t, 1) else ic.setComposingText(t, 1)
    }

    // ------------------------------------------------------------ Portapapeles
    private fun sensitive(d: ClipDescription?) = d?.extras?.getBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE") == true

    /**
     * Algo se ha copiado. Lo confidencial se ignora; los códigos y lo que parece una contraseña solo se ofrecen un minuto,
     * sin pasar al historial. El resto del texto queda en memoria hasta que se fije (ver Store).
     */
    private fun saveClip() {
        if (!prefs.clipboard || prefs.incognito || keyguard || isInputViewShown && noLearn) return
        val d = getSystemService(ClipboardManager::class.java).primaryClip ?: return; if (sensitive(d.description) || d.itemCount == 0) return
        val i = d.getItemAt(0)
        i.uri?.let { if (d.description.hasMimeType("image/*")) store.addImage(it); return }
        val t = i.text?.toString()?.takeIf { it.isNotBlank() && it.length < 50_000 } ?: return
        val otp = ClipRules.otp(t); val secret = ClipRules.secret(t)
        if (otp == null && !secret) store.addText(t)
        copied = Copied(otp ?: t, otp ?: if (secret) "••••••" else t.trim().replace(Regex("\\s+"), " ").take(60), SystemClock.elapsedRealtime()); copiedHidden = false
        if (isInputViewShown) chips()
    }

    override fun paste(clip: Clip) {
        if (keyguard) { toast(getString(R.string.unlock_first)); return }
        if (clip.text != null) { type(clip.text); return }
        val name = clip.image ?: return; val mime = ClipRules.mime(name.substringAfterLast('.')) ?: return
        val ok = currentInputEditorInfo?.contentMimeTypes?.any { ClipDescription.compareMimeTypes(mime, it) } == true
        if (!ok) { toast(getString(R.string.no_images)); return }
        val c = currentInputConnection
        store.share(name) { f ->
            if (f == null || c !== currentInputConnection) return@share
            val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
            c?.commitContent(InputContentInfo(uri, ClipDescription("image", arrayOf(mime)), null), InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
        }
    }

    companion object {
        private const val CAPS = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        private const val CTRL = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON; private const val ALT = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        private const val WORD = 1; private const val DELETE = 2; private const val CONTEXT = 4_000; private const val COPIED_MS = 60_000L
        private const val SHORTCUT = "#atajo"; private const val EMOJI = "#emoji"
        /** Muestran datos personales o abren la app: no con la pantalla bloqueada. */
        private val PERSONAL = setOf(Tool.CLIPBOARD, Tool.SETTINGS, Tool.THEME, Tool.TRANSLATE)
        private val EMAIL = listOf("@gmail.com", "@hotmail.com", "@outlook.com", ".es", ".com", ".org", "_", "-")
        private val URL = listOf("https://", "www.", ".com", ".es", ".org", "/", "-", "?")

        /** Mayúsculas que pide el campo. Solo se añaden por nuestra cuenta en textos largos y mensajes que no dicen nada. */
        fun capsType(t: Int): Int {
            val v = t and InputType.TYPE_MASK_VARIATION
            val prose = t and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0 && v == InputType.TYPE_TEXT_VARIATION_NORMAL || v in setOf(InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE, InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT)
            return if (t and CAPS == 0 && prose) t or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else t
        }

        /** Ancho y margen del teclado flotante sin salirse de la ventana, por estrecha que sea. */
        fun floatSize(width: Int, left: Int, minimum: Int, window: Int): Pair<Int, Int> {
            val low = min(minimum, window); val x = left.coerceIn(0, window - low); return width.coerceIn(low, window - x) to x
        }
    }

    /** Las teclas especiales se notan distintas de las letras, si el motor del móvil lo permite. */
    private fun vibrate(code: Int) {
        val v = (if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)) ?: return
        if (!v.hasVibrator()) return
        val k = prefs.haptic / 100f; val style = prefs.hapticStyle
        if (Build.VERSION.SDK_INT >= 30) {
            val p = when (style) {
                1 -> if (Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else VibrationEffect.Composition.PRIMITIVE_TICK
                2 -> if (code != 0 && Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_THUD else VibrationEffect.Composition.PRIMITIVE_CLICK
                else -> if (code != 0) VibrationEffect.Composition.PRIMITIVE_CLICK else VibrationEffect.Composition.PRIMITIVE_TICK
            }
            if (v.areAllPrimitivesSupported(p)) { v.vibrate(VibrationEffect.startComposition().addPrimitive(p, k * if (style == 0 && code != 0) .7f else 1f).compose()); return }
        }
        val ms = (8 + prefs.haptic / 8L) * (if (style == 1) 1 else if (style == 2) 2 else if (code != 0) 2 else 1)
        v.vibrate(VibrationEffect.createOneShot(ms, max(1, prefs.haptic * 255 / 100)))
    }
}
