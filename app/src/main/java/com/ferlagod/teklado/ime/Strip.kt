// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.ferlagod.teklado.R
import com.ferlagod.teklado.engine.Result
import com.ferlagod.teklado.keyboard.KbTheme

/** Acceso rápido de un toque: pegar lo recién copiado, «.com»… */
class Chip(val label: String, val icon: Int = 0, val click: () -> Unit)

/** Barra superior: accesos directos cuando no se escribe, tres sugerencias cuando sí, y fichas de un toque. */
@SuppressLint("ViewConstructor")
class Strip(c: Context, private val act: Actions) : FrameLayout(c) {
    interface Actions {
        fun tool(t: Tool); fun toolsMenu(); fun mic(); fun pick(index: Int); fun forget(index: Int)
    }
    private lateinit var ui: Ui
    private var tools: LinearLayout? = null
    private var sugg: LinearLayout? = null
    private var chipBar: LinearLayout? = null
    private var inlineBar: LinearLayout? = null
    private val chipRow get() = chipBar?.findViewWithTag<LinearLayout>("row")
    private val inlineRow get() = inlineBar?.findViewWithTag<LinearLayout>("row")
    private var msg: View? = null
    private val slots = ArrayList<TextView>()
    private var expanded = false
    private var hasWords = false
    private var chipsFirst = false
    private var order = intArrayOf(1, 0, 2)
    var status: String? = null; private set

    /** [maxDp]: ancho máximo de las sugerencias, para que en una tableta no queden en los extremos. 0 = todo. */
    fun build(theme: KbTheme, toolbar: List<String>, incognito: Boolean, active: Set<Tool>, maxDp: Int) {
        ui = Ui(context, theme); removeAllViews(); slots.clear(); expanded = false; status = null; msg = null; chipsFirst = false
        val t = ui.row(); tools = t
        t.addView(ui.icon(R.drawable.ic_tools, ui.s(R.string.tools_menu)) { act.toolsMenu() }, ui.lp(0, 40, 1f))
        toolbar.mapNotNull(Tool::of).take(if (maxDp > 0) 10 else 6).forEach { k ->
            t.addView(ui.icon(k.icon, ui.s(k.title), if (k in active) theme.accent else theme.text) { act.tool(k) }, ui.lp(0, 40, 1f))
        }
        t.addView(mic(), ui.lp(0, 40, 1f))
        val more = if (incognito) R.drawable.ic_incognito else R.drawable.ic_chevron_right
        fun open() = ui.icon(more, ui.s(R.string.show_tools)) { expanded = true; sync() }
        val s = ui.row(); sugg = s
        s.addView(open(), ui.lp(40, 40))
        for (i in 0..2) {
            if (i > 0) s.addView(View(context).apply { setBackgroundColor(KbTheme.mix(0, theme.text, .2f)) }, ui.lp(1, 20))
            val v = ui.label("", 16f).apply {
                background = ui.ripple(0, 8); setPadding(ui.px(4), 0, ui.px(4), 0)
                setOnClickListener { if (text.isNotEmpty()) act.pick(order[i]) }
                setOnLongClickListener { if (text.isNotEmpty()) act.forget(order[i]); true }
            }
            slots += v; s.addView(v, ui.lp(0, 42, 1f))
        }
        s.addView(mic(), ui.lp(40, 40))
        fun bar() = ui.row().apply {
            addView(open(), ui.lp(40, 40))
            val row = ui.row().apply { tag = "row" }
            addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false; addView(row)
                // Las fichas de autocompletar son superficies propias de Android: hay que recortarlas a mano.
                setOnScrollChangeListener { _, _, _, _, _ -> clipInline() }
            }, ui.lp(0, 44, 1f))
            addView(mic(), ui.lp(40, 40))
        }
        chipBar = bar(); inlineBar = bar()
        addView(t, LayoutParams(-1, -1, Gravity.CENTER)); addView(s, LayoutParams(if (maxDp > 0) ui.px(maxDp) else -1, -1, Gravity.CENTER))
        addView(chipBar, LayoutParams(-1, -1)); addView(inlineBar, LayoutParams(-1, -1)); hasWords = false; sync()
    }
    private fun mic() = ui.icon(R.drawable.ic_mic, ui.s(R.string.voice_typing)) { act.mic() }

    private fun sync() {
        val on = when {
            status != null -> msg
            expanded -> tools
            inlineRow?.childCount ?: 0 > 0 -> inlineBar
            chipsFirst && chipRow?.childCount ?: 0 > 0 -> chipBar
            hasWords -> sugg
            chipRow?.childCount ?: 0 > 0 -> chipBar
            else -> tools
        }
        listOf(tools, sugg, chipBar, inlineBar, msg).forEach { it?.visibility = if (it === on) VISIBLE else GONE }
    }

    fun show(r: Result?, typing: Boolean) {
        if (slots.isEmpty()) return
        val items = r?.items.orEmpty()
        hasWords = items.isNotEmpty(); if (typing) { expanded = false; chipsFirst = false }
        // Lo que aplicará la barra espaciadora ocupa el centro.
        order = if (r != null && r.auto == 1) intArrayOf(0, 1, 2) else intArrayOf(1, 0, 2)
        slots.forEachIndexed { i, v ->
            val s = items.getOrNull(order[i]); v.text = s?.text.orEmpty(); v.isClickable = !s?.text.isNullOrEmpty()
            v.importantForAccessibility = if (v.isClickable) View.IMPORTANT_FOR_ACCESSIBILITY_YES else View.IMPORTANT_FOR_ACCESSIBILITY_NO
            v.contentDescription = if (v.isClickable) ui.s(R.string.suggestion, v.text) else null
            v.typeface = android.graphics.Typeface.create(if (i == 1) "sans-serif-medium" else "sans-serif", android.graphics.Typeface.NORMAL)
        }
        sync()
    }

    /** [first]: se ven antes que las predicciones, hasta que se empiece a escribir. */
    fun chips(l: List<Chip>, first: Boolean) {
        val r = chipRow ?: return; r.removeAllViews(); chipsFirst = first
        l.forEach { k ->
            r.addView(ui.button(k.label, ui.t.func) { k.click() }.apply {
                maxWidth = ui.px(260)
                if (k.icon != 0) { setCompoundDrawablesRelative(context.getDrawable(k.icon)!!.mutate().apply { setTint(ui.t.accent); setBounds(0, 0, ui.px(18), ui.px(18)) }, null, null, null); compoundDrawablePadding = ui.px(8); contentDescription = ui.s(R.string.paste_it, k.label) }
            }, ui.lp(-2, 36, 0f, 3))
        }
        sync()
    }

    /** Sugerencias de autocompletar del gestor de contraseñas. */
    fun inline(l: List<View>) { val r = inlineRow ?: return; r.removeAllViews(); l.forEach { v -> v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> clipInline() }; 
        // Android entrega cada ficha con su tamaño ya medido; hay que respetarlo.
        val p = v.layoutParams; r.addView(v, ui.lp(-2, -2, 0f, 3).apply { if (p != null) { width = p.width; height = p.height } })
    }; if (l.isNotEmpty()) expanded = false; sync() }
    private fun clipInline() {
        val r = inlineRow ?: return; val s = r.parent as View
        // Sin tamaño todavía, un recorte de 0×0 las dejaría invisibles.
        if (s.width > 0) for (i in 0 until r.childCount) r.getChildAt(i).let { v -> v.clipBounds = Rect((s.scrollX - v.left).coerceIn(0, v.width), 0, (s.scrollX + s.width - v.left).coerceIn(0, v.width), v.height) }
    }

    /** Sustituye la barra por un mensaje (dictado, avisos). */
    fun message(text: String, listening: Boolean, tap: (() -> Unit)? = null, close: () -> Unit) {
        msg?.let(::removeView); status = text
        msg = ui.row().apply {
            addView(ui.label(text, 15f, if (listening || tap != null) ui.t.accent else ui.t.text, true).apply { maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; tap?.let { f -> setOnClickListener { f() } } }, ui.lp(0, -1, 1f))
            addView(ui.icon(if (listening) R.drawable.ic_mic else R.drawable.ic_close, ui.s(R.string.close), if (listening) ui.t.onAccent else ui.t.text, if (listening) ui.t.accent else 0) { close() }, ui.lp(40, 40, 0f, 2))
        }
        addView(msg, LayoutParams(-1, -1)); sync()
    }

    fun clearMessage() { status = null; msg?.let(::removeView); msg = null; sync() }
}
