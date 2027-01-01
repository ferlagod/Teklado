// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.ferlagod.teklado.R
import com.ferlagod.teklado.engine.KeyGeometry
import com.ferlagod.teklado.engine.Typing
import com.ferlagod.teklado.engine.capFirst
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

interface KeyboardListener {
    fun onPress(code: Int)
    fun onText(text: String, x: Float, y: Float)
    fun onCode(code: Int, repeat: Boolean)
    fun onCursor(steps: Int)
    fun onCursorEnd()
    /** Palabras seleccionadas al deslizar desde borrar; [done] confirma el borrado. */
    fun onDeleteSwipe(words: Int, done: Boolean)
    fun onGlide(xs: FloatArray, ys: FloatArray, done: Boolean)
    fun onSpaceLong()
}

/** Capa por encima de la barra y las teclas donde se dibujan las ventanas emergentes. */
class OverlayView(c: Context) : View(c) {
    var painter: ((Canvas) -> Unit)? = null
    // Ocupa lo que midan sus hermanos, nunca más: si no, estiraría el teclado a toda la pantalla.
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(
        if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) MeasureSpec.getSize(w) else 0, if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else 0)
    override fun onDraw(canvas: Canvas) { painter?.invoke(canvas) }
}

@SuppressLint("ViewConstructor")
class KeyboardView(c: Context, private val overlay: OverlayView, private val out: KeyboardListener) : View(c) {
    /** [right]: está en la mitad derecha del teclado partido. */
    private class Box(val key: Key, val r: RectF, val hit: RectF, val right: Boolean)
    private class Touch(val id: Int, var box: Box, val x0: Float, val y0: Float) {
        var x = x0; var y = y0; var mode = TAP; var steps = 0; var sel = 0; var committed = false
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>(); var popAt: RectF? = null; var cols = 1; var cell = 0f; var lastDecode = 0L
        /** Dónde estaba el dedo al abrirse la ventana emergente: hasta que se mueva de ahí, vale la primera opción. */
        var px = 0f; var py = 0f; var moved = false
        /** Tecla de mayúsculas o símbolos sostenida: a dónde se ha deslizado y si ha servido para escribir. */
        var target: Box? = null; var used = false
    }

    private val dp = resources.displayMetrics.density
    private val h = Handler(Looper.getMainLooper())
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val curve = Path()
    private val icons = HashMap<Int, Drawable>()
    private var rows: List<List<Key>> = emptyList()
    private var boxes: List<Box> = emptyList()
    private val touches = SparseArray<Touch>()
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    lateinit var theme: KbTheme
    var shift = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    var spaceLabel = ""
    var glide = true
    var preview = true
    /** Partir el teclado en dos. Solo se aplica a las distribuciones que lo admiten (ver [setRows]). */
    var split = false
    /** Bisagra vertical en píxeles, para que ninguna tecla caiga sobre ella. */
    var hinge: IntRange? = null
    var longMs = 320L
    var cursorStep = 9 * dp
    var deleteStep = 24 * dp
    /** Letras probables a continuación: su zona táctil crece un poco. */
    var likely: Set<Char> = emptySet()
    /** Teclas que se dibujan activadas (Ctrl, Alt). */
    var active: Set<Int> = emptySet()
        set(v) { field = v; invalidate() }
    val shiftHeld get() = (0 until touches.size()).any { touches.valueAt(it).let { t -> t.mode == CHORD && t.box.key.code == Code.SHIFT } }
    private var canSplit = true
    private var maxWidth = 0f
    private var plan: Plan? = null
    private val shiftPx get() = plan?.shift ?: 0f
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private val access = Access()
    var rowHeight = 54 * dp
    var unit = 1f; private set
    var geometry = KeyGeometry(emptyMap()); private set

    /** [canSplit]: falso para teclados numéricos y Morse, que se centran con [maxWidth] en vez de partirse. */
    fun setRows(r: List<List<Key>>, canSplit: Boolean = true, maxWidth: Float = 0f) {
        // Una tecla de mayúsculas o símbolos sostenida sobrevive al cambio de distribución.
        drop { it.mode != CHORD }; rows = r; this.canSplit = canSplit; this.maxWidth = maxWidth; requestLayout(); place(width); invalidate(); access.invalidateRoot()
    }

    override fun onMeasure(ws: Int, hs: Int) =
        setMeasuredDimension(MeasureSpec.getSize(ws), wantedHeight)
    val wantedHeight get() = (rowHeight * (if (rows.size < 4) 4 else rows.size) + 6 * dp).toInt()

    override fun onSizeChanged(w: Int, hh: Int, ow: Int, oh: Int) = place(w)

    private fun place(w: Int) {
        if (w == 0 || rows.isEmpty()) return
        val gapX = 2.6f * dp; val gapY = (rowHeight * .1f).coerceIn(2 * dp, 6 * dp)
        val rh = if (rows.size < 4) rowHeight * 4 / rows.size else rowHeight
        val halves = split && canSplit
        val g = Plan(rows, w, dp, halves, hinge, maxWidth); plan = g; unit = g.unit
        val list = ArrayList<Box>()
        rows.forEachIndexed { ri, row ->
            val y = 2 * dp + ri * rh; var u = (g.maxW - Plan.total(row)) / 2
            row.forEachIndexed { i, k ->
                fun add(from: Float, to: Float, right: Boolean) {
                    val x0 = g.x(from, right); val x1 = g.x(to, right)
                    val wide = maxWidth == 0f
                    list += Box(k, RectF(x0 + gapX, y + gapY, x1 - gapX, y + rh - gapY), RectF(if (wide && i == 0 && !right) 0f else x0, y, if (wide && i == row.size - 1) w.toFloat() else x1, y + rh), right)
                }
                val end = u + k.w; val cut = g.cuts[ri]
                if (!halves) add(u, end, false) else if (k.code == Code.SPACE && u < cut - .01f && end > cut + .01f) { add(u, cut, false); add(cut, end, true) } else add(u, end, u > cut - .01f)
                u = end
            }
        }
        boxes = list
        geometry = KeyGeometry(list.filter { it.key.code == 0 && it.key.label.length == 1 }.associate { it.key.label[0] to floatArrayOf((it.r.centerX() - if (it.right) shiftPx else 0f) / unit, it.r.centerY() / unit) })
        invalidate()
    }

    private fun icon(id: Int) = icons.getOrPut(id) { context.getDrawable(id)!!.mutate() }
    private fun drawIcon(c: Canvas, id: Int, x: Float, y: Float, size: Float, color: Int) {
        val d = icon(id); val s = (size / 2).toInt(); d.setTint(color); d.setBounds((x - s).toInt(), (y - s).toInt(), (x + s).toInt(), (y + s).toInt()); d.draw(c)
    }

    override fun onDraw(c: Canvas) {
        val small = min(rowHeight * .42f, 23 * dp)
        for (b in boxes) {
            val k = b.key; val r = b.r
            val down = k.code in active || (0 until touches.size()).any { touches.valueAt(it).let { t -> t.box === b && t.mode != GLIDE || t.target === b } }
            val rad = if (k.accent || k.func && k.code in Code.LETTERS..Code.SYMBOLS && k.w > 1.2f) min(r.height() / 2, 24 * dp) else 7 * dp
            val color = when { k.accent -> if (down) KbTheme.mix(theme.accent, theme.onAccent, .2f) else theme.accent; down -> theme.pressed; k.func -> theme.func; else -> theme.key }
            if (theme.borders || k.accent || down || k.code == Code.SPACE) {
                if (theme.borders && theme.photo == null && theme.gradient == null) { p.color = 0x30000000; c.drawRoundRect(r.left, r.top + dp, r.right, r.bottom + dp, rad, rad, p) }
                p.color = color; c.drawRoundRect(r, rad, rad, p)
            }
            val fg = if (k.accent) theme.onAccent else theme.text
            val cx = r.centerX(); val cy = r.centerY()
            if (k.icon != 0) {
                val id = if (k.code == Code.SHIFT && shift == 2) com.ferlagod.teklado.R.drawable.ic_shift_lock else k.icon
                drawIcon(c, id, cx, cy, small * 1.05f, if (k.code == Code.SHIFT && shift > 0) theme.accent else fg)
            } else if (k.code == Code.SPACE) text(c, spaceLabel, cx, cy, small * .62f, theme.hint, Typeface.DEFAULT, r.width())
            else if ('\n' in k.label) k.label.split('\n').forEachIndexed { i, s -> text(c, s, cx, cy + (i - .5f) * small * .62f, small * .58f, fg, medium, r.width()) }
            else if (k.label.isNotEmpty()) text(c, cased(k.label), cx, cy, if (k.label.length > 1) small * .7f else small, fg, if (k.label.length > 1) medium else Typeface.DEFAULT, r.width() - 4 * dp)
            k.hint?.let { tp.textSize = small * .46f; text(c, it, r.right - tp.measureText(it) / 2 - 3.5f * dp, r.top + small * .42f, small * .46f, theme.hint, Typeface.DEFAULT, r.width()) }
        }
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface, maxW: Float) {
        tp.textSize = size; tp.color = color; tp.typeface = face
        val w = tp.measureText(s); if (w > maxW && w > 0) tp.textSize = size * maxW / w
        c.drawText(s, x, y - (tp.ascent() + tp.descent()) / 2, tp)
    }
    private fun cased(s: String) = if (shift > 0 && s.length == 1 && s[0].isLetter() && s !in "ªºß" && (s != "π" || Typing.locale.language == "el")) s.capFirst() else s

    private fun paintOverlay(c: Canvas) {
        c.save(); c.translate(0f, (top + (parent as View).top).toFloat())
        for (i in 0 until touches.size()) {
            val t = touches.valueAt(i); val r = t.box.r
            when (t.mode) {
                TAP -> if (preview && t.box.key.code == 0 && !t.committed) {
                    val w = max(r.width() * 1.25f, 40 * dp); val hh = rowHeight * .95f
                    val x = (r.centerX() - w / 2).coerceIn(2 * dp, width - w - 2 * dp); val y = r.top - hh - 3 * dp
                    bubble(c, RectF(x, y, x + w, y + hh)); text(c, cased(t.box.key.label), x + w / 2, y + hh / 2, 28 * dp, theme.text, Typeface.DEFAULT, w)
                }
                POPUP -> t.popAt?.let { f ->
                    bubble(c, f)
                    t.box.key.pops.forEachIndexed { j, o ->
                        val x = f.left + 4 * dp + (j % t.cols + .5f) * t.cell; val y = f.top + 4 * dp + (j / t.cols + .5f) * POP_H * dp
                        if (j == t.sel) { p.color = theme.accent; c.drawRoundRect(x - t.cell / 2 + dp, y - POP_H * dp / 2 + dp, x + t.cell / 2 - dp, y + POP_H * dp / 2 - dp, 10 * dp, 10 * dp, p) }
                        val col = if (j == t.sel) theme.onAccent else theme.text
                        if (o.icon != 0) drawIcon(c, o.icon, x, y, 24 * dp, col) else text(c, cased(o.text), x, y, 22 * dp, col, Typeface.DEFAULT, t.cell - 4 * dp)
                    }
                }
                GLIDE -> {
                    trail.color = theme.accent; val n = t.xs.size; val from = max(1, n - 45)
                    // Curvas entre puntos medios: la estela no hace esquinas.
                    for (j in from until n) {
                        val a = (j - from + 1f) / (n - from); trail.alpha = (a * 190).toInt(); trail.strokeWidth = (2 + 7 * a) * dp
                        val p0 = max(0, j - 2); val x1 = t.xs[j - 1]; val y1 = t.ys[j - 1]; curve.rewind()
                        curve.moveTo((t.xs[p0] + x1) / 2, (t.ys[p0] + y1) / 2); curve.quadTo(x1, y1, (x1 + t.xs[j]) / 2, (y1 + t.ys[j]) / 2); c.drawPath(curve, trail)
                    }
                }
            }
        }
        c.restore()
    }

    private fun bubble(c: Canvas, r: RectF) {
        p.color = theme.popup; p.setShadowLayer(6 * dp, 0f, 2 * dp, 0x55000000); c.drawRoundRect(r, 12 * dp, 12 * dp, p); p.clearShadowLayer()
    }

    private fun refresh() { overlay.painter = ::paintOverlay; overlay.invalidate(); invalidate() }

    private fun boxAt(x: Float, y: Float): Box? {
        val b = boxes.firstOrNull { it.hit.contains(x, y) }
        if (b == null) {
            fun far(b: Box) = hypot(max(0f, max(b.r.left - x, x - b.r.right)), max(0f, max(b.r.top - y, y - b.r.bottom)))
            // En el hueco central, o a los lados de un teclado centrado, tocar lejos de una tecla no escribe nada.
            return boxes.minByOrNull(::far)?.takeIf { shiftPx == 0f && maxWidth == 0f || far(it) < 12 * dp }
        }
        if (likely.isEmpty() || !b.key.isLetter || b.key.label[0] in likely) return b
        // Cerca del borde, gana la vecina si es una continuación posible de la palabra.
        val m = unit * .18f
        return boxes.filter { it.key.isLetter && it.key.label[0] in likely && x > it.hit.left - m && x < it.hit.right + m && y > it.hit.top - m && y < it.hit.bottom + m }
            .minByOrNull { hypot(it.r.centerX() - x, it.r.centerY() - y) } ?: b
    }

    private fun flat(x: Float) = plan?.flat(x) ?: x

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Otro dedo: lo que estuviera pulsado se escribe ya, para no perder letras al teclear rápido.
                for (j in 0 until touches.size()) touches.valueAt(j).let { if (it.mode == TAP && !it.committed) commit(it) }
                val b = boxAt(e.getX(i), e.getY(i)) ?: return true
                held()?.let { if (b.key.code == 0) { it.used = true; if (it.box.key.code == Code.SHIFT && shift == 0) shift = 1 } }
                val t = Touch(e.getPointerId(i), b, e.getX(i), e.getY(i)); t.xs += t.x; t.ys += t.y
                touches.put(t.id, t); out.onPress(b.key.code)
                // Mayúsculas y símbolos actúan al bajar el dedo, para poder sostenerlas o deslizar hasta otra tecla.
                if (b.key.code == Code.SHIFT || b.key.code == Code.SYMBOLS) { t.mode = CHORD; t.committed = true; out.onCode(b.key.code, false) }
                else h.postDelayed({ long(t) }, if (b.key.code == Code.DELETE) longMs + 60 else longMs)
            }
            MotionEvent.ACTION_MOVE -> for (j in 0 until e.pointerCount) {
                val t = touches[e.getPointerId(j)] ?: continue
                if (t.mode == GLIDE) for (q in 0 until e.historySize) { t.xs += e.getHistoricalX(j, q); t.ys += e.getHistoricalY(j, q) }
                move(t, e.getX(j), e.getY(j))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> touches[e.getPointerId(i)]?.let { t ->
                touches.remove(t.id); up(t)
            }
            MotionEvent.ACTION_CANCEL -> cancel()
        }
        refresh(); return true
    }

    private fun move(t: Touch, x: Float, y: Float) {
        t.x = x; t.y = y; val k = t.box.key; val dx = x - t.x0
        when (t.mode) {
            TAP -> when {
                k.code == Code.SPACE -> if (abs(dx) > 14 * dp) { t.mode = CURSOR; t.committed = true }
                k.code == Code.DELETE -> if (dx < -18 * dp) { t.mode = DELSWIPE }
                t.committed -> Unit
                glide && k.isLetter && touches.size() == 1 && hypot(dx, y - t.y0) > unit * .75f -> { t.mode = GLIDE; t.xs += x; t.ys += y }
                !glide || !k.isLetter -> if (k.code == 0) boxAt(x, y)?.let { if (it !== t.box && it.key.code == 0) t.box = it }
            }
            CHORD -> t.target = if (hypot(dx, y - t.y0) < unit * .6f) null else boxAt(x, y)?.takeIf { it.key.code == 0 }
            REPEAT -> if (dx < -24 * dp) t.mode = DELSWIPE
            POPUP -> t.popAt?.let { f ->
                if (!t.moved && hypot(x - t.px, y - t.py) < slop) return
                t.moved = true
                val col = ((x - f.left - 4 * dp) / t.cell).toInt().coerceIn(0, t.cols - 1)
                val nRows = (k.pops.size + t.cols - 1) / t.cols
                // El dedo está por debajo de la ventana: se sube una fila al desplazarlo hacia arriba.
                val row = (nRows - 1 - ((t.y0 - y) / (POP_H * dp * .8f)).toInt()).coerceIn(0, nRows - 1)
                t.sel = min(row * t.cols + col, k.pops.size - 1)
            }
            GLIDE -> {
                if (hypot(x - t.xs.last(), y - t.ys.last()) > 2 * dp) { t.xs += x; t.ys += y }
                val now = SystemClock.uptimeMillis(); if (now - t.lastDecode > 90) { t.lastDecode = now; sendGlide(t, false) }
            }
        }
        if (t.mode == CURSOR) { val s = (dx / cursorStep).toInt(); if (s != t.steps) { out.onCursor(s - t.steps); t.steps = s } }
        if (t.mode == DELSWIPE) { val s = max(0, (-dx / deleteStep).toInt()); if (s != t.steps) { out.onDeleteSwipe(s, false); t.steps = s } }
    }

    private fun sendGlide(t: Touch, done: Boolean) =
        out.onGlide(FloatArray(t.xs.size) { flat(t.xs[it]) / unit }, FloatArray(t.ys.size) { t.ys[it] / unit }, done)

    private fun up(t: Touch) {
        when (t.mode) {
            TAP -> if (!t.committed) commit(t)
            CHORD -> {
                val k = t.box.key.code
                t.target?.let { b -> t.used = true; if (k == Code.SHIFT && shift == 0) shift = 1; out.onText(cased(b.key.label), flat(t.x) / unit, t.y / unit) }
                if (t.used) { if (k == Code.SHIFT) { if (shift == 1) shift = 0 } else out.onCode(Code.LETTERS, false) }
            }
            POPUP -> t.box.key.pops.getOrNull(t.sel)?.let { o -> if (o.code != 0) out.onCode(o.code, false) else out.onText(cased(o.text), -1f, -1f) }
            GLIDE -> sendGlide(t, true)
            CURSOR -> out.onCursorEnd()
            DELSWIPE -> out.onDeleteSwipe(t.steps, true)
        }
    }

    private fun held() = (0 until touches.size()).map { touches.valueAt(it) }.firstOrNull { it.mode == CHORD }

    private fun commit(t: Touch) {
        t.committed = true; val k = t.box.key
        if (k.code == 0) out.onText(cased(k.label), flat(t.x) / unit, t.y / unit) else out.onCode(k.code, false)
    }

    private fun long(t: Touch) {
        if (touches[t.id] !== t || t.mode != TAP) return
        val k = t.box.key
        when {
            k.code == Code.DELETE -> { t.mode = REPEAT; repeat(t, 0) }
            k.code == Code.SPACE -> { t.committed = true; t.mode = DEAD; out.onSpaceLong() }
            !t.committed && k.pops.isNotEmpty() -> {
                val n = k.pops.size; t.cols = if (n > 6) (n + 1) / 2 else n
                t.cell = min(44 * dp, (width - 12 * dp) / t.cols)
                val rowsN = (n + t.cols - 1) / t.cols; val w = t.cell * t.cols + 8 * dp; val hh = rowsN * POP_H * dp + 8 * dp
                val x = (t.box.r.centerX() - t.cell / 2 - 4 * dp).coerceIn(2 * dp, max(2 * dp, width - w - 2 * dp))
                val y = max(t.box.r.top - hh - 4 * dp, -(top + (parent as View).top).toFloat())
                t.popAt = RectF(x, y, x + w, y + hh); t.mode = POPUP; t.px = t.x; t.py = t.y; t.sel = k.pick.coerceIn(0, n - 1); out.onPress(0)
            }
        }
        refresh()
    }

    private fun repeat(t: Touch, n: Int) {
        if (touches[t.id] !== t || t.mode != REPEAT) return
        out.onCode(Code.DELETE, true); h.postDelayed({ repeat(t, n + 1) }, if (n < 12) 70 else 40)
    }

    fun cancel() = drop { true }
    private fun drop(which: (Touch) -> Boolean) {
        for (i in touches.size() - 1 downTo 0) if (which(touches.valueAt(i))) touches.removeAt(i)
        h.removeCallbacksAndMessages(null); overlay.invalidate(); invalidate()
    }
    override fun onDetachedFromWindow() { cancel(); super.onDetachedFromWindow() }

    // ------------------------------------------------------------ Accesibilidad
    init { ViewCompat.setAccessibilityDelegate(this, access); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }
    override fun dispatchHoverEvent(e: MotionEvent) = access.dispatchHoverEvent(e) || super.dispatchHoverEvent(e)

    private fun describe(k: Key): String {
        val r = when (k.code) {
            0 -> return cased(k.label)
            Code.SPACE -> return "${context.getString(R.string.key_space)}, $spaceLabel"
            Code.SHIFT -> if (shift == 2) R.string.key_caps_lock else if (shift == 1) R.string.key_shift_on else R.string.key_shift
            Code.DELETE -> R.string.key_delete; Code.ENTER -> if (k.label.isNotEmpty()) return k.label else R.string.key_enter
            Code.SYMBOLS -> R.string.key_symbols; Code.SYMBOLS2 -> R.string.key_more_symbols; Code.LETTERS -> R.string.key_letters; Code.NUMPAD -> R.string.key_numpad
            Code.EMOJI -> R.string.key_emoji; Code.LANG -> R.string.key_lang; Code.HIDE -> R.string.key_hide; Code.DOT -> R.string.key_dot; Code.DASH -> R.string.key_dash
            Code.SETTINGS -> R.string.tool_settings; Code.ONE_HAND -> R.string.tool_onehand; Code.FLOATING -> R.string.tool_floating
            Code.LEFT -> R.string.left; Code.RIGHT -> R.string.right; Code.HOME -> R.string.line_start; Code.END -> R.string.line_end
            else -> return k.label
        }
        return context.getString(r)
    }

    /** Cada tecla es un nodo para TalkBack: se explora con el dedo y se escribe con doble toque. Las variantes son acciones. */
    private inner class Access : ExploreByTouchHelper(this@KeyboardView) {
        override fun getVirtualViewAt(x: Float, y: Float) = boxAt(x, y)?.let(boxes::indexOf) ?: HOST_ID
        override fun getVisibleVirtualViews(l: MutableList<Int>) { l.addAll(boxes.indices) }
        override fun onPopulateNodeForVirtualView(id: Int, n: AccessibilityNodeInfoCompat) {
            val b = boxes.getOrNull(id)
            // La vista puede haber cambiado de distribución entre la consulta y la respuesta.
            if (b == null) { n.contentDescription = ""; @Suppress("DEPRECATION") n.setBoundsInParent(Rect(0, 0, 1, 1)); return }
            val k = b.key; n.contentDescription = describe(k); n.className = "android.widget.Button"
            @Suppress("DEPRECATION") n.setBoundsInParent(Rect().also { b.hit.round(it) })
            n.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            if (k.code == Code.SPACE) n.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, context.getString(R.string.key_lang)))
            k.pops.take(20).forEachIndexed { i, o -> n.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(POP_ACTION + i, if (o.code != 0) describe(Key("", o.code)) else cased(o.text))) }
        }
        override fun onPerformActionForVirtualView(id: Int, action: Int, args: Bundle?): Boolean {
            val k = boxes.getOrNull(id)?.key ?: return false
            when {
                action == AccessibilityNodeInfoCompat.ACTION_CLICK -> { out.onPress(k.code); if (k.code == 0) out.onText(cased(k.label), -1f, -1f) else out.onCode(k.code, false) }
                action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && k.code == Code.SPACE -> out.onSpaceLong()
                action >= POP_ACTION -> k.pops.getOrNull(action - POP_ACTION)?.let { o -> if (o.code != 0) out.onCode(o.code, false) else out.onText(cased(o.text), -1f, -1f) } ?: return false
                else -> return false
            }
            if (boxes.getOrNull(id)?.key === k) sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED)
            return true
        }
    }

    companion object {
        private const val POP_ACTION = 0x01000000
        private const val TAP = 0; private const val POPUP = 1; private const val GLIDE = 2; private const val CURSOR = 3
        private const val DELSWIPE = 4; private const val REPEAT = 5; private const val DEAD = 6; private const val CHORD = 7; private const val POP_H = 46
    }
}
