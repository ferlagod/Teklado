// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.ferlagod.teklado.keyboard.KbTheme

/** Pequeños constructores de vistas para los paneles del teclado. */
class Ui(val c: Context, val t: KbTheme) {
    val dp = c.resources.displayMetrics.density
    fun s(id: Int, vararg a: Any): String = c.getString(id, *a)
    fun px(v: Number) = (v.toFloat() * dp).toInt()

    fun shape(color: Int, radius: Number = 8) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() * dp }
    fun ripple(base: Int = 0, radius: Number = 20) =
        RippleDrawable(ColorStateList.valueOf(KbTheme.mix(0, t.text, .25f)), shape(base, radius), shape(-1, radius))

    fun row(vararg v: View) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; v.forEach(::addView) }
    fun col(vararg v: View) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; v.forEach(::addView) }

    fun icon(id: Int, desc: String, tint: Int = t.text, bg: Int = 0, pad: Int = 10, click: () -> Unit) = ImageView(c).apply {
        setImageResource(id); drawable.mutate().setTint(tint); contentDescription = desc; background = ripple(bg); setPadding(px(pad), px(pad), px(pad), px(pad))
        scaleType = ImageView.ScaleType.FIT_CENTER; setOnClickListener { click() }
    }

    fun label(s: CharSequence, size: Float = 15f, color: Int = t.text, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }

    fun button(s: String, bg: Int = t.func, fg: Int = t.text, click: () -> Unit) = label(s, 14f, fg, true).apply {
        background = ripple(bg, 18); setPadding(px(14), px(8), px(14), px(8)); setOnClickListener { click() }
    }

    fun lp(w: Number, h: Number, weight: Float = 0f, m: Number = 0) =
        LinearLayout.LayoutParams(size(w), size(h), weight).apply { val k = px(m); setMargins(k, k, k, k) }
    private fun size(v: Number) = if (v.toInt() < 0) v.toInt() else px(v)
}
