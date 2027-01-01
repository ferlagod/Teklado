// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.engine

/**
 * Deshacer y rehacer lo escrito en un campo. Guarda el texto que rodeaba al cursor; solo en memoria.
 * Si el cursor se ha movido o la app ha cambiado el texto de detrás, el historial deja de valer y se descarta.
 */
class UndoLog(private val max: Int = 20) {
    private class Snap(val before: String, val after: String)
    /** Cuántos caracteres borrar antes del cursor y qué escribir en su lugar. */
    data class Step(val delete: Int, val insert: String)
    private val past = ArrayDeque<Snap>(); private val future = ArrayDeque<Snap>()

    fun push(before: String, after: String) {
        future.clear()
        if (past.lastOrNull()?.let { it.before == before && it.after == after } == true) return
        past.addLast(Snap(before, after)); while (past.size > max) past.removeFirst()
    }
    fun undo(before: String, after: String) = step(past, future, before, after)
    fun redo(before: String, after: String) = step(future, past, before, after)
    fun clear() { past.clear(); future.clear() }

    private fun step(from: ArrayDeque<Snap>, to: ArrayDeque<Snap>, before: String, after: String): Step? {
        while (from.lastOrNull()?.let { it.before == before && it.after == after } == true) from.removeLast()
        val s = from.removeLastOrNull() ?: return null
        if (s.after != after) { clear(); return null }
        to.addLast(Snap(before, after))
        val same = before.commonPrefixWith(s.before).length
        return Step(before.length - same, s.before.substring(same))
    }
}
