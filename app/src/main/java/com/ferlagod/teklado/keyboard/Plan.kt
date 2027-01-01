// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.keyboard

import kotlin.math.max
import kotlin.math.min

/**
 * Reparto horizontal de las teclas en la vista, con o sin hueco central. Medidas en píxeles; las posiciones de las filas, en anchos de tecla.
 * Con [maxWidth] > 0 el teclado se centra y no pasa de ese ancho.
 */
class Plan(rows: List<List<Key>>, private val width: Int, dp: Float, halves: Boolean, hinge: IntRange? = null, maxWidth: Float = 0f) {
    val maxW = rows.maxOf { total(it) }
    /** Dónde se corta cada fila, desde el borde del teclado. */
    val cuts = rows.map { (maxW - total(it)) / 2 + Layouts.cut(it) }
    private val inner = if (maxWidth > 0f) min(width.toFloat(), maxWidth) else width.toFloat()
    private val side = (width - inner) / 2 + 3 * dp
    val unit: Float
    /** Cuánto se desplaza la mitad derecha; 0 si el teclado está entero. */
    val shift: Float
    /** Bordes del hueco central. */
    val holeA: Float; val holeB: Float

    init {
        if (halves) {
            val mid = hinge?.let { (it.first + it.last) / 2f }?.takeIf { it > width * .35f && it < width * .65f } ?: (width / 2f)
            val gap = max((hinge?.let { it.last - it.first } ?: 0) + 32 * dp, min(width * .22f, 300 * dp))
            unit = min(min((mid - gap / 2 - side) / cuts.max(), (width - side - mid - gap / 2) / (maxW - cuts.min())), 72 * dp)
            shift = width - side * 2 - maxW * unit
        } else { unit = (inner - 6 * dp) / maxW; shift = 0f }
        holeA = x(cuts.max(), false); holeB = x(cuts.min(), true)
    }

    fun x(u: Float, right: Boolean) = side + u * unit + if (right) shift else 0f

    /** Quita el hueco central: para el motor, «t» e «y» siguen siendo vecinas. */
    fun flat(x: Float) = if (shift == 0f || x <= holeA) x else if (x >= holeB) x - shift else holeA + (x - holeA) / (holeB - holeA) * (holeB - shift - holeA)

    companion object { fun total(r: List<Key>) = r.sumOf { it.w.toDouble() }.toFloat() }
}
