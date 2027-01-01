// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.data

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Atajos de texto con símbolos, cifras y variables. */
object Shortcuts {
    /** Lo escrito justo antes del cursor, sin espacios: «;mail», «tel1». */
    fun token(before: CharSequence?): String = before?.takeLastWhile { !it.isWhitespace() }?.toString().orEmpty()

    /** Sustituye {fecha}, {hora} y {portapapeles} (también en inglés). [clip] solo se consulta si hace falta. */
    fun expand(value: String, now: Date = Date(), locale: Locale = Locale.getDefault(), clip: () -> String? = { null }): String =
        Regex("\\{(\\p{L}+)\\}").replace(value) { m ->
            when (m.groupValues[1].lowercase()) {
                "fecha", "date" -> DateFormat.getDateInstance(DateFormat.SHORT, locale).format(now)
                "hora", "time" -> DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(now)
                "portapapeles", "clipboard" -> clip().orEmpty()
                else -> m.value
            }
        }
}
