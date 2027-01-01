// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.keyboard

import com.ferlagod.teklado.R
import com.ferlagod.teklado.engine.Language
import com.ferlagod.teklado.engine.Languages
import kotlin.math.abs
import kotlin.math.max

object Code {
    const val SHIFT = -1; const val DELETE = -2; const val SYMBOLS = -3; const val SYMBOLS2 = -4; const val LETTERS = -5
    const val ENTER = -6; const val EMOJI = -7; const val LANG = -8; const val SPACE = 32
    const val SETTINGS = -10; const val ONE_HAND = -11; const val HIDE = -12; const val DOT = -13; const val DASH = -14
    const val NUMPAD = -15; const val FLOATING = -16
    const val ESC = -20; const val TAB = -21; const val CTRL = -22; const val ALT = -23
    const val LEFT = -24; const val RIGHT = -25; const val HOME = -26; const val END = -27
}

/** Opción de una ventana emergente: texto, o una acción con icono. */
class Pop(val text: String, val code: Int = 0, val icon: Int = 0)

class Key(
    val label: String, val code: Int = 0, val w: Float = 1f, val hint: String? = null,
    val pops: List<Pop> = emptyList(), val icon: Int = 0, val func: Boolean = false, val accent: Boolean = false,
    /** Opción que queda marcada al abrir la ventana emergente. */ val pick: Int = 0,
) {
    val isLetter get() = code == 0 && label.length == 1 && label[0].isLetter()
}

class LayoutSpec(
    val lang: String, val numberRow: Boolean, val symbolHints: Boolean, val globe: Boolean, val tablet: Boolean,
    val enterIcon: Int, val enterLabel: String?, /** 0 texto, 1 correo, 2 URL. */ val field: Int,
    /** std, colemak o dvorak. */ val variant: String = "std", /** Fila con Esc, Tab, Ctrl, Alt y flechas. */ val programmer: Boolean = false,
)

object Layouts {
    private const val DIGITS = "1234567890"
    private val ACCENTS = mapOf(
        'a' to "áàäâãåæāąăª", 'e' to "éèëêēėęě€", 'i' to "íìïîīįı", 'o' to "óòöôõøœőº", 'u' to "úüùûūůűų", 'n' to "ñńňņŋ", 'c' to "çčćċ", 's' to "ßšśșş$", 'y' to "ýÿ", 'l' to "łľĺļ·",
        'z' to "žźż", 'd' to "ďđ", 't' to "ťțŧ", 'r' to "řŕ", 'g' to "ğģġ", 'k' to "ķ", 'h' to "ħ",
    )
    private val HINT2 = "@#€_&-+()/".map { it.toString() }
    private val HINT3 = listOf("*", "\"", "'", ":", ";", "!", "?")

    private fun letter(l: Language, c: Char, hint: String?): Key {
        val p = ArrayList<Pop>()
        val own = l.accents[c].orEmpty()
        // Primero las variantes del idioma; después, las del resto de lenguas de la UE.
        val acc = (own + if (own.isNotEmpty() || c in "aeiouncs") ACCENTS[c].orEmpty() else "").toList().distinct().take(11).map { Pop(it.toString()) }
        if (own.isNotEmpty() || c in "aeiou") { p += acc; hint?.let { p += Pop(it) } } else { hint?.let { p += Pop(it) }; p += acc }
        return Key(c.toString(), hint = hint, pops = p)
    }

    private fun numbers() = DIGITS.mapIndexed { i, c ->
        Key(c.toString(), pops = listOf("¹½⅓¼", "²⅔", "³¾", "⁴", "⁵", "⁶", "⁷", "⁸", "⁹", "∅ⁿ")[i].map { Pop(it.toString()) })
    }

    private fun enter(s: LayoutSpec, w: Float) = Key(s.enterLabel ?: "", Code.ENTER, w, icon = if (s.enterLabel == null) s.enterIcon else 0, accent = true)
    private fun del(w: Float) = Key("", Code.DELETE, w, icon = R.drawable.ic_backspace, func = true)

    /** Filas de letras. Colemak y Dvorak solo cambian los idiomas con QWERTY; sus letras propias van al final de cada fila. */
    fun rows(l: Language, variant: String): List<String> {
        val base = when (variant) { "colemak" -> listOf("qwfpgjluy", "arstdhneio", "zxcvbkm"); "dvorak" -> listOf("',.pyfgcrl", "aoeuidhtns", "qjkxbmwvz"); else -> return l.rows }
        if (!hasVariants(l)) return l.rows
        val own = l.rows.joinToString("").filter { it !in 'a'..'z' }.toList(); val r = base.toMutableList()
        own.forEachIndexed { i, c -> r[i % 3] += c }
        return r
    }
    fun hasVariants(l: Language) = l.rows[0].startsWith("qwertyuiop") && l.rows.joinToString("").toSet().containsAll(('a'..'z').toList())

    private fun width(s: LayoutSpec, r: List<String>) = if (s.tablet) max(max(r[0].length + 1f, r[1].length + 1f), r[2].length + 4f) else max(max(r[0].length, r[1].length).toFloat(), r[2].length + 2f)

    private fun programmer(w: Float) = listOf("Esc" to Code.ESC, "Tab" to Code.TAB, "Ctrl" to Code.CTRL, "Alt" to Code.ALT, "←" to Code.LEFT, "→" to Code.RIGHT, "Home" to Code.HOME, "End" to Code.END)
        .map { (t, c) -> Key(t, c, w / 8, func = true) }

    /** Dónde se parte una fila, en anchos de tecla desde su inicio: cerca del centro y, en caso de empate, con cinco teclas a la izquierda. */
    fun cut(row: List<Key>): Float {
        val mid = row.sumOf { it.w.toDouble() }.toFloat() / 2; var x = 0f; var best = 0f; var n = 0; var bestN = 0
        for (k in row) {
            if (k.code == Code.SPACE && x < mid - .5f && x + k.w > mid + .5f) return mid
            x += k.w; n++
            val d = abs(x - mid) - abs(best - mid)
            if (d < -.01f || d < .01f && abs(n - 5) < abs(bestN - 5)) { best = x; bestN = n }
        }
        return best
    }

    fun letters(s: LayoutSpec): List<List<Key>> {
        val l = Languages.of(s.lang); val t = rows(l, s.variant); val (t1, t2, t3) = t
        val r1 = t1.mapIndexed { i, c -> letter(l, c, if (s.numberRow) null else DIGITS.getOrNull(i)?.toString()) }
        val r2 = t2.mapIndexed { i, c -> letter(l, c, if (s.symbolHints) HINT2.getOrNull(i) else null) }
        val r3 = t3.mapIndexed { i, c -> letter(l, c, if (s.symbolHints) HINT3.getOrNull(i) else null) }
        fun shift(w: Float) = Key("", Code.SHIFT, w, icon = R.drawable.ic_shift, func = true)
        val rows = ArrayList<List<Key>>(); val w = width(s, t)
        if (s.programmer) rows += programmer(w)
        if (s.tablet) {
            if (s.numberRow) rows += numbers() + Key("-", w = w - 10f, pops = listOf(Pop("_"), Pop("—")))
            rows += r1 + del(w - r1.size); rows += r2 + enter(s, w - r2.size); val side = (w - r3.size - 2) / 2
            rows += listOf(shift(side)) + r3 + listOf(Key(",", pops = listOf(Pop("!"), Pop(";"))), Key(".", pops = listOf(Pop("?"), Pop(":"))), shift(side))
        } else {
            if (s.numberRow) rows += numbers().map { Key(it.label, w = w / 10, pops = it.pops) }
            rows += r1; rows += r2; val side = (w - r3.size) / 2; rows += listOf(shift(side)) + r3 + del(side)
        }
        rows += bottom(s, Key("?123", Code.SYMBOLS, 1.5f, func = true), w)
        return rows
    }

    private fun bottom(s: LayoutSpec, mode: Key, w: Float = if (s.tablet) 11f else 10f): List<Key> {
        val emoji = Key("", Code.EMOJI, icon = R.drawable.ic_emoji)
        val globe = Key("", Code.LANG, icon = R.drawable.ic_globe)
        val menu = buildList {
            if (s.globe) add(Pop("", Code.EMOJI, R.drawable.ic_emoji))
            add(Pop("", Code.SETTINGS, R.drawable.ic_settings)); add(Pop("", Code.ONE_HAND, R.drawable.ic_one_hand)); add(Pop("", Code.FLOATING, R.drawable.ic_floating))
        }
        val comma = Key(when (s.field) { 1 -> "@"; 2 -> "/"; else -> "," }, pops = menu + if (s.field > 0) listOf(Pop(",")) else emptyList(), func = true)
        // La última fila queda junto al dedo, con «?» justo encima: es lo que sale al soltar sin moverse.
        val dots = (if (s.lang == "es") "'\"()@/#&%-:;¿¡,!?+" else "'\"@/#&%+-:;(),?!").map { Pop(it.toString()) } +
            if (s.field > 0) listOf(Pop(".com"), Pop(".es")) else emptyList()
        val dot = Key(".", pops = dots, func = true, pick = dots.indexOfFirst { it.text == "?" })
        val space = Key("", Code.SPACE, w - 6f)
        return if (s.tablet) listOf(mode, comma, if (s.globe) globe else emoji, space, dot, Key("", Code.HIDE, 1.5f, icon = R.drawable.ic_hide, func = true))
        else listOf(mode, comma, if (s.globe) globe else emoji, space, dot, enter(s, 1.5f))
    }

    private val SYM_POPS = mapOf(
        "$" to "¢£€¥", "€" to "¢£$¥", "-" to "_–—·", "+" to "±", "(" to "<{[", ")" to ">}]", "*" to "†‡★", "\"" to "“”«»", "'" to "‘’‹›", "!" to "¡", "?" to "¿", "%" to "‰", "." to "…", "#" to "№", "/" to "\\",
    )
    private fun sym(x: String) = x.split(' ').map { k -> Key(k, pops = SYM_POPS[k].orEmpty().map { Pop(it.toString()) }) }

    fun symbols(s: LayoutSpec, second: Boolean): List<List<Key>> {
        val w = width(s, rows(Languages.of(s.lang), s.variant)); val body = if (s.tablet) wideSymbols(s, second, w) else phoneSymbols(s, second)
        return if (s.programmer) listOf(programmer(if (s.tablet) w else 10f)) + body else body
    }

    /** En pantallas anchas ocupan lo mismo que las letras: borrar, intro y la última fila no cambian de sitio. */
    private fun wideSymbols(s: LayoutSpec, second: Boolean, w: Float): List<List<Key>> {
        val side = (w - 9) / 2; val abc = Key("ABC", Code.LETTERS, 1.5f, func = true)
        val last = bottom(s, abc, w).flatMap { if (it.code == Code.SPACE) listOf(Key("12\n34", Code.NUMPAD, func = true), Key("", Code.SPACE, it.w - 1f)) else listOf(it) }
        fun third(mode: Key, x: String) = listOf(mode) + sym(x) + mode
        return if (!second) listOf(numbers() + del(w - 10), sym("@ # € _ & - + ( ) /") + enter(s, w - 10), third(Key("=\\<", Code.SYMBOLS2, side, func = true), "* \" ' : ; ! ? < >"), last)
        else listOf(sym("~ ` | • √ π ÷ × § ∆") + del(w - 10), sym("£ ¢ $ ¥ ^ ° = { } \\") + enter(s, w - 10), third(Key("?123", Code.SYMBOLS, side, func = true), "% © ® ™ ✓ [ ] < >"), last)
    }

    private fun phoneSymbols(s: LayoutSpec, second: Boolean): List<List<Key>> = if (!second) listOf(
        numbers(), sym("@ # € _ & - + ( ) /"),
        listOf(Key("=\\<", Code.SYMBOLS2, 1.5f, func = true)) + sym("* \" ' : ; ! ?") + del(1.5f),
        bottom(s, Key("ABC", Code.LETTERS, 1.5f, func = true)).map { if (it.code == Code.EMOJI || it.code == Code.LANG) Key("12\n34", Code.NUMPAD, func = true) else it },
    ) else listOf(
        sym("~ ` | • √ π ÷ × § ∆"), sym("£ ¢ $ ¥ ^ ° = { } \\"),
        listOf(Key("?123", Code.SYMBOLS, 1.5f, func = true)) + sym("% © ® ™ ✓ [ ]") + del(1.5f),
        listOf(Key("ABC", Code.LETTERS, 1.5f, func = true), Key("<"), Key("", Code.EMOJI, icon = R.drawable.ic_emoji), Key("", Code.SPACE, 4f), Key(">"), enter(s, 1.5f)),
    )

    fun numpad(s: LayoutSpec, phone: Boolean): List<List<Key>> {
        fun f(l: String) = Key(l, func = true)
        return if (phone) listOf(
            listOf(Key("1"), Key("2", hint = "ABC"), Key("3", hint = "DEF"), f("-")), listOf(Key("4", hint = "GHI"), Key("5", hint = "JKL"), Key("6", hint = "MNO"), f("+")),
            listOf(Key("7", hint = "PQRS"), Key("8", hint = "TUV"), Key("9", hint = "WXYZ"), del(1f)), listOf(f("*"), Key("0", pops = listOf(Pop("+"))), f("#"), enter(s, 1f)),
        ) else listOf(
            listOf(f("+"), Key("1"), Key("2"), Key("3"), f("%")), listOf(f("-"), Key("4"), Key("5"), Key("6"), Key("", Code.SPACE, 1f, icon = R.drawable.ic_space, func = true)),
            listOf(f("*"), Key("7"), Key("8"), Key("9"), del(1f)), listOf(Key("ABC", Code.LETTERS, func = true), f(","), Key("0"), f("."), enter(s, 1f)),
        )
    }

    fun morse(s: LayoutSpec): List<List<Key>> = listOf(
        listOf(Key("•", Code.DOT, 5f), Key("—", Code.DASH, 5f)),
        listOf(Key("ABC", Code.LETTERS, 1.5f, func = true), Key("", Code.SHIFT, 1.5f, icon = R.drawable.ic_shift, func = true), Key("", Code.SPACE, 4f), del(1.5f), enter(s, 1.5f)),
    )

    val MORSE = mapOf(
        ".-" to "a", "-..." to "b", "-.-." to "c", "-.." to "d", "." to "e", "..-." to "f", "--." to "g", "...." to "h", ".." to "i", ".---" to "j", "-.-" to "k", ".-.." to "l",
        "--" to "m", "-." to "n", "--.--" to "ñ", "---" to "o", ".--." to "p", "--.-" to "q", ".-." to "r", "..." to "s", "-" to "t", "..-" to "u", "...-" to "v", ".--" to "w", "-..-" to "x",
        "-.--" to "y", "--.." to "z", ".--.-" to "á", "..-.." to "é", "-----" to "0", ".----" to "1", "..---" to "2", "...--" to "3", "....-" to "4", "....." to "5", "-...." to "6", "--..." to "7",
        "---.." to "8", "----." to "9", ".-.-.-" to ".", "--..--" to ",", "..--.." to "?", "-.-.--" to "!", "-....-" to "-", "-..-." to "/", ".--.-." to "@", "---..." to ":", ".----." to "'",
    )
}
