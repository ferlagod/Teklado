// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.ferlagod.teklado.R
import com.ferlagod.teklado.data.Clip
import com.ferlagod.teklado.data.Prefs
import com.ferlagod.teklado.data.Store
import com.ferlagod.teklado.engine.Stroke
import com.ferlagod.teklado.keyboard.Code
import com.ferlagod.teklado.keyboard.KbTheme
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

val KAOMOJI = listOf(
    "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "┬─┬ノ( º _ ºノ)", "( ͡° ͜ʖ ͡°)", "(•_•)", "(⌐■_■)", "ʕ•ᴥ•ʔ", "(づ｡◕‿‿◕｡)づ", "(｡♥‿♥｡)", "(ᵔᴥᵔ)", "(◕‿◕)", "(^_^)", "(＾▽＾)", "ヽ(•‿•)ノ", "\\(^o^)/", "(ง'̀-'́)ง",
    "ಠ_ಠ", "(ಥ﹏ಥ)", "(T_T)", "(；＿；)", "(>_<)", "(－‸ლ)", "(¬_¬)", "(눈_눈)", "(o_O)", "(⊙_⊙)", "(・_・;)", "(._.)", "(￣ー￣)", "(¬‿¬)", "(≧◡≦)", "(*^▽^*)", "(´・ω・`)", "(=^･ω･^=)", "ฅ^•ﻌ•^ฅ", "(っ˘ڡ˘ς)",
    "(-_-) zzz", "(x_x)", "♪~ ᕕ(ᐛ)ᕗ", "ᕙ(⇀‸↼‶)ᕗ", "(☞ﾟヮﾟ)☞", "(╥﹏╥)", "(⁄ ⁄•⁄ω⁄•⁄ ⁄)", "(✿◠‿◠)", "(ノ◕ヮ◕)ノ*:･ﾟ✧", "٩(◕‿◕)۶", "(╬ಠ益ಠ)", "＼(￣▽￣)／",
)

interface PanelHost {
    val prefs: Prefs; val store: Store; val win: WindowState
    fun type(text: String); fun code(code: Int); fun paste(clip: Clip); fun keyboard(); fun tool(t: Tool)
    fun searchEmoji(); fun toast(s: String); fun move(key: Int, select: Boolean); fun menu(id: Int); fun undo(redo: Boolean)
    fun recognize(s: List<Stroke>)
    /** Escribe un emoji y lo recuerda como reciente, salvo en incógnito. */
    fun emoji(s: String)
    fun keepTone(base: String, chosen: String)
}

/** Barra inferior común a los paneles: volver a las letras, espacio, borrar e intro. */
private fun Ui.footer(h: PanelHost, vararg mid: View) = row().apply {
    addView(button("ABC") { h.keyboard() }, lp(64, 40, 0f, 3))
    if (mid.isEmpty()) addView(View(c), lp(0, 1, 1f)) else mid.forEach { addView(it) }
    addView(repeatable(icon(R.drawable.ic_backspace, s(R.string.key_delete), bg = t.func) {}, h), lp(56, 40, 0f, 3))
}

@SuppressLint("ClickableViewAccessibility")
private fun Ui.repeatable(v: View, h: PanelHost, action: () -> Unit = { h.code(Code.DELETE) }): View = v.apply {
    val r = object : Runnable { override fun run() { action(); postDelayed(this, 55) } }
    setOnClickListener { action() }
    setOnLongClickListener { post(r); true }
    setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) removeCallbacks(r); false }
}

object Panels {
    // ---------------------------------------------------------------- Emojis
    fun emoji(ui: Ui, h: PanelHost): View {
        val c = ui.c; var all = emptyList<Emoji>(); val body = FrameLayout(c); val tabs = ui.row()
        val recents = { h.prefs.recentEmoji.split(' ').filter(String::isNotEmpty) }
        fun open(i: Int) {
            body.removeAllViews()
            for (k in 0 until tabs.childCount) tabs.getChildAt(k).let { v -> val col = if (v.tag == i) ui.t.accent else ui.t.hint; v.isSelected = v.tag == i; if (v is ImageView) v.drawable?.setTint(col) else (v as? TextView)?.setTextColor(col) }
            body.addView(when (i) { KAO -> kaomoji(ui, h); DRAW -> draw(ui, all, h::emoji)
                0 -> grid(ui, h, recents().map { Emoji(it, emptyList(), 0, -1) }, ui.s(R.string.emoji_empty))
                else -> grid(ui, h, all.filter { it.group == i - 1 }, "") })
        }
        fun tab(id: Int, desc: Int, i: Int) = tabs.addView(ui.icon(id, ui.s(desc), ui.t.hint, pad = 8) { open(i) }.apply { tag = i }, ui.lp(38, 38))
        tabs.addView(ui.icon(R.drawable.ic_search, ui.s(R.string.emoji_search), pad = 8) { h.searchEmoji() }, ui.lp(38, 38))
        tab(R.drawable.ic_draw, R.string.emoji_draw, DRAW); tab(R.drawable.ic_recent, R.string.emoji_recent, 0)
        listOf(R.drawable.ic_emoji to R.string.emoji_faces, R.drawable.ic_people to R.string.emoji_people, R.drawable.ic_animals to R.string.emoji_animals, R.drawable.ic_food to R.string.emoji_food, R.drawable.ic_travel to R.string.emoji_travel,
            R.drawable.ic_activity to R.string.emoji_activity, R.drawable.ic_objects to R.string.emoji_objects, R.drawable.ic_symbols to R.string.emoji_symbols, R.drawable.ic_flags to R.string.emoji_flags).forEachIndexed { i, (id, d) -> tab(id, d, i + 1) }
        tabs.addView(ui.label(";-)", 15f, ui.t.hint, true).apply { tag = KAO; background = ui.ripple(); setOnClickListener { open(KAO) }; contentDescription = ui.s(R.string.emoji_kaomoji) }, ui.lp(44, 38))
        val first = { open(if (recents().isEmpty()) 1 else 0) }
        if (EmojiData.ready) { all = EmojiData.load(c); first() } else {
            body.addView(ui.label(ui.s(R.string.loading), 14f, ui.t.hint), FrameLayout.LayoutParams(-1, -1))
            io.execute { val l = EmojiData.load(c); body.post { all = l; first() } }
        }
        return ui.col().apply {
            addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(tabs) }, ui.lp(-1, 40))
            addView(body, ui.lp(-1, 0, 1f)); addView(ui.footer(h), ui.lp(-1, 46))
        }
    }
    private const val KAO = 100; private const val DRAW = 101
    private val io = Executors.newSingleThreadExecutor()

    private fun grid(ui: Ui, h: PanelHost, items: List<Emoji>, empty: String): View {
        if (items.isEmpty()) return ui.label(empty, 14f, ui.t.hint)
        var tone = h.prefs.tones
        return GridView(ui.c).apply {
            numColumns = GridView.AUTO_FIT; columnWidth = ui.px(42); stretchMode = GridView.STRETCH_COLUMN_WIDTH; selector = ui.ripple(0, 8)
            val a = object : BaseAdapter() {
                override fun getCount() = items.size
                override fun getItem(i: Int) = items[i]
                override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, v: View?, p: ViewGroup) = (v as? TextView ?: TextView(ui.c).apply {
                    textSize = 26f; gravity = Gravity.CENTER; setTextColor(ui.t.text); layoutParams = android.widget.AbsListView.LayoutParams(-1, ui.px(44))
                }).apply { text = tone[items[i].s] ?: items[i].s }
            }
            adapter = a
            setOnItemClickListener { _, _, i, _ -> h.emoji(tone[items[i].s] ?: items[i].s) }
            setOnItemLongClickListener { _, v, i, _ -> if (items[i].tones.isEmpty()) false else { tones(ui, v, items[i]) { s -> h.keepTone(items[i].s, s); tone = h.prefs.tones; a.notifyDataSetChanged(); h.emoji(s) }; true } }
        }
    }

    private fun tones(ui: Ui, at: View, e: Emoji, pick: (String) -> Unit) {
        val r = ui.row(); val w = PopupWindow(r, -2, -2, false).apply { isOutsideTouchable = true }; r.background = ui.shape(ui.t.popup, 14); w.elevation = ui.dp * 6
        // Solo los tonos uniformes: mezclar dos personas daría decenas de opciones.
        (listOf(e.s) + e.tones.take(5)).forEach { s -> r.addView(ui.label(s, 26f).apply { setOnClickListener { pick(s); w.dismiss() } }, ui.lp(44, 48)) }
        w.isClippingEnabled = true; w.showAsDropDown(at, 0, -at.height * 2)
    }

    private fun kaomoji(ui: Ui, h: PanelHost) = GridView(ui.c).apply {
        numColumns = GridView.AUTO_FIT; columnWidth = ui.px(120); stretchMode = GridView.STRETCH_COLUMN_WIDTH; selector = ui.ripple(0, 8)
        adapter = object : BaseAdapter() {
            override fun getCount() = KAOMOJI.size
            override fun getItem(i: Int) = KAOMOJI[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, v: View?, p: ViewGroup) = (v as? TextView ?: ui.label("", 15f).apply { layoutParams = android.widget.AbsListView.LayoutParams(-1, ui.px(46)) }).apply { text = KAOMOJI[i] }
        }
        setOnItemClickListener { _, _, i, _ -> h.type(KAOMOJI[i]) }
    }

    private fun draw(ui: Ui, all: List<Emoji>, pick: (String) -> Unit): View {
        val res = ui.row(); val root = ui.col(); val match = EmojiMatcher(all)
        val hint = ui.label(ui.s(R.string.draw_emoji), 14f, ui.t.hint); res.addView(hint, ui.lp(-2, 44, 0f, 2))
        val pad = InkView(ui) { s ->
            match.find(s) { r -> res.removeAllViews(); r.forEach { e -> res.addView(ui.label(e.s, 27f).apply { background = ui.ripple(); setOnClickListener { pick(e.s) } }, ui.lp(46, 44)) } }
        }
        val clear = ui.icon(R.drawable.ic_close, ui.s(R.string.clear_drawing)) { pad.clear(); res.removeAllViews(); res.addView(hint, ui.lp(-2, 44, 0f, 2)) }
        root.addView(ui.row().apply { addView(HorizontalScrollView(ui.c).apply { isHorizontalScrollBarEnabled = false; addView(res) }, ui.lp(0, 46, 1f)); addView(clear, ui.lp(42, 42)) }, ui.lp(-1, 46))
        root.addView(pad.apply { background = ui.shape(ui.t.key, 12) }, ui.lp(-1, 0, 1f, 4))
        return root
    }

    // ---------------------------------------------------------------- Portapapeles
    fun clipboard(ui: Ui, h: PanelHost): View {
        val p = h.prefs; val head = ui.row(); val body = FrameLayout(ui.c)
        fun render(clips: List<Clip>, refresh: () -> Unit) {
            head.removeAllViews(); body.removeAllViews()
            head.addView(ui.icon(R.drawable.ic_prev, ui.s(R.string.back)) { h.keyboard() }, ui.lp(42, 42)); head.addView(ui.label(ui.s(R.string.tool_clipboard), 16f, bold = true).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }, ui.lp(0, 42, 1f))
            if (clips.any { !it.pinned }) head.addView(ui.button(ui.s(R.string.clear_unpinned)) { h.store.clearClips(); refresh() }, ui.lp(-2, 36, 0f, 3))
            head.addView(ui.button(ui.s(if (p.clipboard) R.string.on else R.string.off), if (p.clipboard) ui.t.accent else ui.t.func, if (p.clipboard) ui.t.onAccent else ui.t.text) {
                p.clipboard = !p.clipboard
                // Apagarlo no deja nada atrás, salvo lo que se fijó a propósito.
                if (!p.clipboard) { h.store.clearClips(); if (clips.any { it.pinned }) h.toast(ui.s(R.string.clip_off_pinned)) }
                refresh()
            }, ui.lp(-2, 36, 0f, 3))
            if (clips.isEmpty()) { body.addView(ui.label(ui.s(if (p.clipboard) R.string.clip_empty else R.string.clip_off), 14f, ui.t.hint).apply { maxLines = 3 }, FrameLayout.LayoutParams(-1, -1)); return }
            val cols = List(if (h.win.large) 3 else 2) { ui.col() }
            clips.forEachIndexed { i, k ->
                val card = ui.col().apply { background = ui.ripple(ui.t.key, 12); setOnClickListener { h.paste(k) } }
                if (k.image != null) card.addView(ImageView(ui.c).apply { contentDescription = ui.s(R.string.clip_image); scaleType = ImageView.ScaleType.CENTER_CROP; thumb(this, k.image, h.store) }, ui.lp(-1, 90, 0f, 6))
                else card.addView(ui.label(k.text.orEmpty().take(300), 14f).apply { maxLines = 4; gravity = Gravity.START; setPadding(ui.px(10), ui.px(8), ui.px(10), 0) }, ui.lp(-1, -2))
                card.addView(ui.row().apply {
                    gravity = Gravity.END
                    addView(ui.icon(R.drawable.ic_pin, ui.s(if (k.pinned) R.string.unpin else R.string.pin), if (k.pinned) ui.t.accent else ui.t.hint, pad = 7) { h.store.pinClip(k, !k.pinned); refresh() }, ui.lp(34, 34))
                    addView(ui.icon(R.drawable.ic_delete, ui.s(R.string.remove), ui.t.hint, pad = 7) { h.store.deleteClip(k); refresh() }, ui.lp(34, 34))
                }, ui.lp(-1, 34))
                cols[i % cols.size].addView(card, ui.lp(-1, -2, 0f, 4))
            }
            body.addView(ScrollView(ui.c).apply { addView(ui.row().apply { gravity = Gravity.TOP; cols.forEach { addView(it, ui.lp(0, -2, 1f)) } }) })
        }
        fun load() { h.store.clips { render(it, ::load) } }
        render(emptyList(), ::load); load()
        return ui.col().apply { addView(head, ui.lp(-1, 44)); addView(body, ui.lp(-1, 0, 1f)) }
    }
    private val thumbs = object : LruCache<String, Bitmap>(8 * 1024 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }
    private fun thumb(v: ImageView, name: String, store: Store) {
        thumbs[name]?.let { v.setImageBitmap(it); return }
        io.execute { val b = store.clipFile(name)?.let { f -> runCatching { thumb(f) }.getOrNull() } ?: return@execute; thumbs.put(name, b); v.post { v.setImageBitmap(b) } }
    }
    private fun thumb(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        o.inSampleSize = max(1, max(o.outWidth, o.outHeight) / 500); o.inJustDecodeBounds = false; return BitmapFactory.decodeFile(f.path, o)
    }

    // ---------------------------------------------------------------- Edición
    fun edit(ui: Ui, h: PanelHost): View {
        var select = false; lateinit var sel: TextView
        fun arrow(id: Int, d: Int, key: Int) = ui.repeatable(ui.icon(id, ui.s(d), bg = ui.t.key, pad = 12) {}, h) { h.move(key, select) }
        fun act(s: Int, id: Int) = ui.button(ui.s(s), ui.t.func) { h.menu(id) }
        sel = ui.button(ui.s(R.string.mark), ui.t.key) { select = !select; sel.background = ui.ripple(if (select) ui.t.accent else ui.t.key, 18); sel.setTextColor(if (select) ui.t.onAccent else ui.t.text) }
        fun line(vararg v: View) = ui.row().apply { v.forEach { addView(it, ui.lp(0, -1, 1f, 3)) } }
        val left = ui.col().apply {
            addView(line(View(ui.c), arrow(R.drawable.ic_up, R.string.up, android.view.KeyEvent.KEYCODE_DPAD_UP), View(ui.c)), ui.lp(-1, 0, 1f))
            addView(line(arrow(R.drawable.ic_chevron_left, R.string.left, android.view.KeyEvent.KEYCODE_DPAD_LEFT), sel, arrow(R.drawable.ic_chevron_right, R.string.right, android.view.KeyEvent.KEYCODE_DPAD_RIGHT)), ui.lp(-1, 0, 1f))
            addView(line(View(ui.c), arrow(R.drawable.ic_down, R.string.down, android.view.KeyEvent.KEYCODE_DPAD_DOWN), View(ui.c)), ui.lp(-1, 0, 1f))
            addView(line(arrow(R.drawable.ic_first, R.string.line_start, android.view.KeyEvent.KEYCODE_MOVE_HOME), arrow(R.drawable.ic_last, R.string.line_end, android.view.KeyEvent.KEYCODE_MOVE_END)), ui.lp(-1, 0, 1f))
        }
        val right = ui.col().apply {
            listOf(act(R.string.select_all, android.R.id.selectAll), act(R.string.cut, android.R.id.cut), act(R.string.copy, android.R.id.copy), act(R.string.paste, android.R.id.paste),
                ui.repeatable(ui.icon(R.drawable.ic_backspace, ui.s(R.string.key_delete), bg = ui.t.func) {}, h)).forEach { addView(it, ui.lp(-1, 0, 1f, 3)) }
        }
        return ui.col().apply {
            addView(ui.row().apply { addView(ui.icon(R.drawable.ic_prev, ui.s(R.string.back)) { h.keyboard() }, ui.lp(42, 42)); addView(ui.label(ui.s(R.string.tool_edit), 16f, bold = true), ui.lp(0, 42, 1f)); addView(ui.icon(R.drawable.ic_undo, ui.s(R.string.tool_undo)) { h.undo(false) }, ui.lp(42, 42)); addView(ui.icon(R.drawable.ic_redo, ui.s(R.string.tool_redo)) { h.undo(true) }, ui.lp(42, 42)) }, ui.lp(-1, 44))
            gravity = Gravity.CENTER_HORIZONTAL; addView(ui.row().apply { addView(left, ui.lp(0, -1, 2f)); addView(right, ui.lp(0, -1, 1f)) }, ui.lp(if (h.win.large && !h.prefs.floating) 560 else -1, 0, 1f))
        }
    }

    // ---------------------------------------------------------------- Menú de herramientas
    fun tools(ui: Ui, h: PanelHost): View {
        val p = h.prefs; val grid = ui.col(); val n = if (h.win.large && !h.prefs.floating) 6 else 4
        Tool.entries.chunked(n).forEach { part ->
            grid.addView(ui.row().apply {
                part.forEach { k ->
                    val on = k.id in p.toolbar
                    addView(ui.col().apply {
                        gravity = Gravity.CENTER; background = ui.ripple(ui.t.key, 14); contentDescription = ui.s(k.title) + if (on) ", " + ui.s(R.string.in_bar) else ""
                        addView(ImageView(ui.c).apply { setImageResource(k.icon); drawable.mutate().setTint(if (on) ui.t.accent else ui.t.text) }, ui.lp(24, 24)); addView(ui.label(ui.s(k.title), 11.5f), ui.lp(-1, -2, 0f, 3))
                        setOnClickListener { h.tool(k) }
                        setOnLongClickListener {
                            p.toolbar = if (on) p.toolbar - k.id else p.toolbar + k.id
                            h.toast(ui.s(if (on) R.string.bar_removed else R.string.bar_added, ui.s(k.title))); true
                        }
                    }, ui.lp(0, 64, 1f, 4))
                }
                repeat(n - part.size) { addView(View(ui.c), ui.lp(0, 64, 1f, 4)) }
            }, ui.lp(-1, -2))
        }
        return ui.col().apply {
            addView(ui.row().apply { addView(ui.icon(R.drawable.ic_prev, ui.s(R.string.back)) { h.keyboard() }, ui.lp(42, 42)); addView(ui.label(ui.s(R.string.bar_hint), 13f, ui.t.hint)) }, ui.lp(-1, 44))
            addView(ScrollView(ui.c).apply { addView(grid) }, ui.lp(-1, 0, 1f))
        }
    }

    // ---------------------------------------------------------------- Tamaño
    fun resize(ui: Ui, h: PanelHost, apply: () -> Unit): View {
        val p = h.prefs; val land = h.win.landscapePhone; val now = if (land) p.heightPctLand else p.heightPct
        val info = ui.label("$now %", 15f, bold = true)
        val bar = SeekBar(ui.c).apply {
            max = 70; progress = now - 70; contentDescription = ui.s(R.string.height)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) { info.text = "${v + 70} %" }
                override fun onStartTrackingTouch(s: SeekBar) = Unit
                override fun onStopTrackingTouch(s: SeekBar) { if (land) p.heightPctLand = s.progress + 70 else p.heightPct = s.progress + 70; apply() }
            })
        }
        return ui.row().apply {
            addView(ui.label(ui.s(R.string.height), 14f), ui.lp(-2, -1, 0f, 6)); addView(bar, ui.lp(0, -1, 1f)); addView(info, ui.lp(56, -1))
            addView(ui.button(ui.s(R.string.done), ui.t.accent, ui.t.onAccent) { h.keyboard() }, ui.lp(-2, 36, 0f, 4))
        }
    }

    // ---------------------------------------------------------------- Escritura a mano
    fun hand(ui: Ui, h: PanelHost): View {
        val pad = InkView(ui) { h.recognize(it) }; pad.tag = "ink"
        pad.background = ui.shape(ui.t.key, 12); pad.hint = ui.s(R.string.ink_hint)
        return ui.col().apply {
            addView(pad, ui.lp(-1, 0, 1f, 4))
            addView(ui.footer(h, ui.button(",") { h.type(",") }.also { it.layoutParams = ui.lp(44, 40, 0f, 3) },
                ui.button(ui.s(R.string.space)) { h.code(Code.SPACE) }.also { it.layoutParams = ui.lp(0, 40, 1f, 3) },
                ui.button(".") { h.type(".") }.also { it.layoutParams = ui.lp(44, 40, 0f, 3) },
                ui.icon(R.drawable.ic_enter, ui.s(R.string.key_enter), ui.t.onAccent, ui.t.accent) { h.code(Code.ENTER) }.also { it.layoutParams = ui.lp(56, 40, 0f, 3) }), ui.lp(-1, 48))
        }
    }
}

/** Lienzo de trazos. Avisa con todos los trazos cada vez que se levanta el dedo. */
@SuppressLint("ViewConstructor")
class InkView(private val ui: Ui, private val onInk: (List<Stroke>) -> Unit) : View(ui.c) {
    private val done = ArrayList<Stroke>(); private val cur = ArrayList<Float>(); private val path = Path()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4 * ui.dp; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = ui.t.text }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 15 * ui.dp; color = ui.t.hint }
    var hint = ""

    override fun onDraw(c: Canvas) {
        if (path.isEmpty && hint.isNotEmpty()) c.drawText(hint, width / 2f, height / 2f, tp)
        c.drawPath(path, p)
    }
    private var pointer = -1
    private var stylus = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex; val pen = e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Un solo trazo a la vez. Si llega el lápiz mientras apoya la mano, manda el lápiz.
                if (pointer >= 0 && (stylus || !pen)) return true
                if (pointer >= 0) abort()
                pointer = e.getPointerId(i); stylus = pen; start(e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> e.findPointerIndex(pointer).let { j -> if (j >= 0) { for (k in 0 until e.historySize) add(e.getHistoricalX(j, k), e.getHistoricalY(j, k)); add(e.getX(j), e.getY(j)) } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(i) == pointer) {
                pointer = -1; if (cur.size >= 2) { done += Stroke(cur.toFloatArray()); cur.clear(); onInk(done.toList()) }
            }
            MotionEvent.ACTION_CANCEL -> { pointer = -1; abort() }
        }
        invalidate(); return true
    }
    private fun start(x: Float, y: Float) { cur.clear(); cur += x; cur += y; path.moveTo(x, y); path.lineTo(x + .1f, y) }
    private fun add(x: Float, y: Float) {
        if (cur.size < 2) return
        val px = cur[cur.size - 2]; val py = cur[cur.size - 1]
        if (hypot(x - px, y - py) > 1.5f) { cur += x; cur += y; path.quadTo(px, py, (px + x) / 2, (py + y) / 2) }
    }
    /** Descarta el trazo en curso y redibuja los terminados. */
    private fun abort() {
        cur.clear(); path.reset()
        for (t in done) { path.moveTo(t.p[0], t.p[1]); path.lineTo(t.p[0] + .1f, t.p[1]); for (n in 1 until t.size) path.lineTo(t.p[n * 2], t.p[n * 2 + 1]) }
    }
    fun clear() { done.clear(); cur.clear(); pointer = -1; path.reset(); invalidate() }
    val isEmpty get() = done.isEmpty()
}

/** Busca emojis parecidos a un dibujo comparando sus bordes (distancia de chaflán en una rejilla). */
class EmojiMatcher(all: List<Emoji>) {
    // Las personas y banderas son casi idénticas entre sí: solo estorban.
    private val set = all.filter { it.group != 1 || it.tones.isEmpty() || it.s.codePointCount(0, it.s.length) == 1 }.filter { it.group != 8 }
    private var gen = 0

    fun find(s: List<Stroke>, done: (List<Emoji>) -> Unit) {
        val id = ++gen; val ui = android.os.Handler(android.os.Looper.getMainLooper())
        ex.execute {
            if (shapes.isEmpty()) set.forEach { e -> edges(e.s)?.let { shapes += e to it } }
            val a = ink(s); val da = dist(a)
            val r = shapes.map { (e, b) -> e to avg(a, b.second) + .8f * avg(b.first, da) }.sortedBy { it.second }.take(12).map { it.first }
            ui.post { if (id == gen) done(r) }
        }
    }

    private fun ink(s: List<Stroke>): BooleanArray {
        val x0 = s.minOf { it.minX }; val x1 = s.maxOf { it.maxX }; val ys = s.flatMap { t -> (0 until t.size).map { t.p[it * 2 + 1] } }; val y0 = ys.min(); val y1 = ys.max()
        val sc = (N - 1) / max(max(x1 - x0, y1 - y0), 1f); val ox = (N - 1 - (x1 - x0) * sc) / 2; val oy = (N - 1 - (y1 - y0) * sc) / 2
        val g = BooleanArray(N * N)
        for (t in s) for (i in 0 until max(1, t.size - 1)) {
            val j = min(i + 1, t.size - 1); val n = max(1, (hypot(t.p[j * 2] - t.p[i * 2], t.p[j * 2 + 1] - t.p[i * 2 + 1]) * sc * 2).toInt())
            for (k in 0..n) {
                val x = t.p[i * 2] + (t.p[j * 2] - t.p[i * 2]) * k / n; val y = t.p[i * 2 + 1] + (t.p[j * 2 + 1] - t.p[i * 2 + 1]) * k / n
                g[((y - y0) * sc + oy).toInt().coerceIn(0, N - 1) * N + ((x - x0) * sc + ox).toInt().coerceIn(0, N - 1)] = true
            }
        }
        return g
    }

    private fun edges(e: String): Pair<BooleanArray, FloatArray>? {
        val z = 72; val b = Bitmap.createBitmap(z, z, Bitmap.Config.ARGB_8888); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 54f; textAlign = Paint.Align.CENTER }
        Canvas(b).drawText(e, z / 2f, z / 2f - (p.ascent() + p.descent()) / 2, p)
        val px = IntArray(z * z); b.getPixels(px, 0, z, 0, 0, z, z); b.recycle()
        var x0 = z; var x1 = -1; var y0 = z; var y1 = -1
        for (i in px.indices) if (Color.alpha(px[i]) > 100) { x0 = min(x0, i % z); x1 = max(x1, i % z); y0 = min(y0, i / z); y1 = max(y1, i / z) }
        if (x1 <= x0 || y1 <= y0) return null
        val sc = (N - 1f) / max(x1 - x0, y1 - y0); val ox = (N - 1 - (x1 - x0) * sc) / 2; val oy = (N - 1 - (y1 - y0) * sc) / 2
        fun v(x: Int, y: Int): Int = if (x < 0 || y < 0 || x >= z || y >= z || Color.alpha(px[y * z + x]) < 100) -400 else px[y * z + x].let { (Color.red(it) * 3 + Color.green(it) * 6 + Color.blue(it)) / 10 }
        val g = BooleanArray(N * N)
        for (y in y0..y1) for (x in x0..x1) if (kotlin.math.abs(v(x, y) - v(x - 1, y)) + kotlin.math.abs(v(x, y) - v(x, y - 1)) > 75 || v(x + 1, y) < 0 || v(x, y + 1) < 0)
            g[((y - y0) * sc + oy).toInt().coerceIn(0, N - 1) * N + ((x - x0) * sc + ox).toInt().coerceIn(0, N - 1)] = true
        return g to dist(g)
    }

    private fun dist(g: BooleanArray): FloatArray {
        val d = FloatArray(N * N) { if (g[it]) 0f else 99f }
        fun r(i: Int, x: Int, y: Int, w: Float) { if (x in 0 until N && y in 0 until N) d[i] = min(d[i], d[y * N + x] + w) }
        for (y in 0 until N) for (x in 0 until N) { val i = y * N + x; r(i, x - 1, y, 1f); r(i, x, y - 1, 1f); r(i, x - 1, y - 1, 1.4f); r(i, x + 1, y - 1, 1.4f) }
        for (y in N - 1 downTo 0) for (x in N - 1 downTo 0) { val i = y * N + x; r(i, x + 1, y, 1f); r(i, x, y + 1, 1f); r(i, x + 1, y + 1, 1.4f); r(i, x - 1, y + 1, 1.4f) }
        return d
    }
    private fun avg(a: BooleanArray, d: FloatArray): Float { var s = 0f; var n = 0; for (i in a.indices) if (a[i]) { s += min(d[i], 6f); n++ }; return if (n == 0) 9f else s / n }

    companion object {
        private const val N = 28
        private val ex = Executors.newSingleThreadExecutor()
        private val shapes = ArrayList<Pair<Emoji, Pair<BooleanArray, FloatArray>>>()
    }
}
