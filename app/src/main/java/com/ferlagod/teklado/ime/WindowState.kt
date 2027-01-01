// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.content.Context
import android.graphics.Rect
import androidx.window.layout.WindowMetricsCalculator
import kotlin.math.max
import kotlin.math.min

/** Bisagra de un plegable, en píxeles de la ventana. */
data class Fold(val vertical: Boolean, val halfOpen: Boolean, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Tamaño real de la ventana y lo que se deduce de él. Sin dependencias de Android salvo [of]. */
data class WindowState(val widthPx: Int, val heightPx: Int, val density: Float, val smallestDp: Int, val fold: Fold? = null) {
    val widthDp get() = widthPx / density
    val heightDp get() = heightPx / density
    private val landscape get() = widthPx > heightPx
    /** Tableta o plegable abierto. Un móvil girado es ancho, pero no es esto. */
    val large get() = smallestDp >= 600 || fold?.vertical == true && widthDp >= 600 && heightDp >= 480
    val landscapePhone get() = !large && landscape
    /** Medio plegado sobre la mesa, con la bisagra en horizontal. */
    val tabletop get() = fold != null && fold.halfOpen && !fold.vertical
    val oneHandAllowed get() = !large || widthDp <= 900
    val hinge get() = fold?.takeIf { it.vertical }

    /**
     * Alto de cada fila en dp. El teclado (barra incluida, sin la zona de navegación) no pasa de una parte de la ventana:
     * 48 % en un móvil girado, 42 % en tabletas horizontales y 45 % en verticales.
     */
    fun rowDp(rows: Int, pct: Int, floating: Boolean = false): Float {
        val base = if (landscapePhone) 40f else if (large) 58f else 54f
        val part = if (landscapePhone) .48f else if (large) (if (landscape) .42f else .45f) else .55f
        fun fit(limit: Float) = (limit - STRIP_DP - 6) / rows
        var h = min(base, fit(heightDp * part)) * pct / 100f
        h = min(h, fit(heightDp * .6f))
        if (tabletop) h = min(h, fit((heightPx - fold!!.bottom) / density - 24))
        return max(h, MIN_ROW) * if (floating) .85f else 1f
    }

    companion object {
        const val STRIP_DP = 44
        private const val MIN_ROW = 28f
        fun of(c: Context, fold: Fold?): WindowState {
            val m = c.resources.displayMetrics
            val b = runCatching { WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(c).bounds }.getOrNull()?.takeIf { !it.isEmpty } ?: Rect(0, 0, m.widthPixels, m.heightPixels)
            return WindowState(b.width(), b.height(), m.density, c.resources.configuration.smallestScreenWidthDp, fold)
        }
    }
}
