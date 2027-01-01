// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.engine

import java.text.Normalizer
import java.util.Locale

enum class Status(val title: String) {
    EU("Oficiales de la Unión Europea"),
    STATE("Oficiales en un Estado miembro"),
    REGION("Cooficiales en una región"),
}

/**
 * Un idioma: su distribución y los acentos que se ofrecen al mantener pulsado.
 * [accents] son grupos «letra + variantes», p. ej. "aáà eé". [dictation] es la etiqueta regional para el dictado.
 */
class Language(
    val code: String, val name: String, val status: Status, val dictation: String, rows: String, accents: String = "",
    /** Idiomas que unen palabras: lo desconocido y largo suele ser un compuesto correcto. */
    val compounds: Boolean = false,
    /** Idiomas que pegan artículos o pronombres con apóstrofo (l'acqua, d'aigua, j'ai). */
    val elides: Boolean = false,
) {
    val rows = rows.split(' ')
    val accents = accents.split(' ').filter { it.isNotEmpty() }.associate { it[0] to it.drop(1) }
    val locale: Locale = Locale.forLanguageTag(code)
    val letters: Set<Char> = this.rows.flatMap { it.toList() }.filter { it.isLetter() }.toSet()
    val latin get() = code != "el" && code != "bg"
    /** Geometría de referencia, en anchos de tecla. */
    val geometry by lazy {
        val w = this.rows.maxOf { it.length }
        KeyGeometry(buildMap { this@Language.rows.forEachIndexed { r, s -> s.forEachIndexed { i, c -> put(c, floatArrayOf(i + .5f + (w - s.length) / 2f, r * 1.3f + .65f)) } } })
    }
}

object Languages {
    private const val QWERTY = "qwertyuiop asdfghjkl zxcvbnm"
    private const val N_TILDE = "qwertyuiop asdfghjklñ zxcvbnm"

    val ALL = listOf(
        Language("de", "Deutsch", Status.EU, "de-DE", "qwertzuiopü asdfghjklöä yxcvbnm", "sß", compounds = true),
        Language("bg", "Български", Status.EU, "bg-BG", "явертъуиопч асдфгхйклшщ зьцжбнмю", "иѝ"),
        Language("cs", "Čeština", Status.EU, "cs-CZ", "qwertzuiop asdfghjkl yxcvbnm", "aá cč dď eěé ií nň oó rř sš tť uůú yý zž"),
        Language("hr", "Hrvatski", Status.EU, "hr-HR", "qwertzuiopš asdfghjklčć yxcvbnmđž", "dđ cčć"),
        Language("da", "Dansk", Status.EU, "da-DK", "qwertyuiopå asdfghjklæø zxcvbnm", "eé", compounds = true),
        Language("sk", "Slovenčina", Status.EU, "sk-SK", "qwertzuiop asdfghjkl yxcvbnm", "aáä cč dď eé ií lľĺ nň oóô rŕ sš tť uú yý zž"),
        Language("sl", "Slovenščina", Status.EU, "sl-SI", "qwertzuiopš asdfghjklč yxcvbnmž"),
        Language("es", "Español", Status.EU, "es-ES", N_TILDE, "aá eé ií oó uúü"),
        Language("et", "Eesti", Status.EU, "et-EE", "qwertyuiopü asdfghjklöä zxcvbnmõ", "oõ sš zž", compounds = true),
        Language("fi", "Suomi", Status.EU, "fi-FI", "qwertyuiopå asdfghjklöä zxcvbnm", "sš zž", compounds = true),
        Language("fr", "Français", Status.EU, "fr-FR", "azertyuiop qsdfghjklm wxcvbn", "eéèêë aàâæ uùûü iîï oôœ cç yÿ", elides = true),
        Language("el", "Ελληνικά", Status.EU, "el-GR", ";ςερτυθιοπ ασδφγηξκλ ζχψωβνμ", "αά εέ ηή ιίϊΐ οό υύϋΰ ωώ ;:"),
        Language("hu", "Magyar", Status.EU, "hu-HU", "qwertzuiopö asdfghjkléá yxcvbnmü", "ií oóöő uúüű öő üű eé aá", compounds = true),
        Language("en", "English", Status.EU, "en-US", QWERTY),
        Language("ga", "Gaeilge", Status.EU, "ga-IE", QWERTY, "aá eé ií oó uú"),
        Language("it", "Italiano", Status.EU, "it-IT", QWERTY, "aà eèé iì oò uù", elides = true),
        Language("lv", "Latviešu", Status.EU, "lv-LV", QWERTY, "aā cč eē gģ iī kķ lļ nņ sš uū zž"),
        Language("lt", "Lietuvių", Status.EU, "lt-LT", QWERTY, "aą cč eėę iį sš uųū zž"),
        Language("mt", "Malti", Status.EU, "mt-MT", "qwertyuiopż asdfghjklġħ zxcvbnmċ", "aà eè iì oò uù"),
        Language("nl", "Nederlands", Status.EU, "nl-NL", QWERTY, "eëé iï oöó aä uü", compounds = true),
        Language("pl", "Polski", Status.EU, "pl-PL", QWERTY, "aą cć eę lł nń oó sś zżź"),
        Language("pt", "Português", Status.EU, "pt-PT", "qwertyuiop asdfghjklç zxcvbnm", "aãáâà eéê ií oõóô uú"),
        Language("ro", "Română", Status.EU, "ro-RO", QWERTY, "aăâ iî sș tț"),
        Language("sv", "Svenska", Status.EU, "sv-SE", "qwertyuiopå asdfghjklöä zxcvbnm", "eé", compounds = true),
        Language("lb", "Lëtzebuergesch", Status.STATE, "lb-LU", "qwertzuiop asdfghjkl yxcvbnm", "eéëè aä oö uü", compounds = true, elides = true),
        Language("tr", "Türkçe", Status.STATE, "tr-TR", "qwertyuıopğü asdfghjklşi zxcvbnmöç", "aâ iî uû"),
        Language("ca", "Català / Valencià", Status.REGION, "ca-ES", "qwertyuiop asdfghjklç zxcvbnm", "aà eèé iíï oòó uúü", elides = true),
        Language("gl", "Galego", Status.REGION, "gl-ES", N_TILDE, "aá eé iíï oó uúü"),
        Language("eu", "Euskara", Status.REGION, "eu-ES", N_TILDE),
        Language("oc", "Occitan / Aranés", Status.REGION, "oc-FR", "qwertyuiop asdfghjklç zxcvbnm", "aàá eèé iíï oòó uúü", elides = true),
        Language("fy", "Frysk", Status.REGION, "fy-NL", QWERTY, "aâ eêëé iï oôö uûúü yý", compounds = true),
        Language("se", "Davvisámegiella", Status.REGION, "se-NO", "qwertyuiopá asdfghjklšč zxcvbnmđž", "aá nŋ tŧ cč dđ sš zž"),
    )
    private val byCode = ALL.associateBy { it.code }
    fun of(code: String) = byCode[code] ?: byCode.getValue("es")
    operator fun contains(code: String) = code in byCode
}

/** Idioma cuyas reglas de mayúsculas se aplican al escribir (turco i/İ, griego sin acentos en mayúsculas). */
object Typing { @Volatile var locale: Locale = Locale.ROOT }

fun String.low(): String = lowercase(Typing.locale)
fun String.up(): String = uppercase(Typing.locale).let { u ->
    // En griego las mayúsculas pierden la tilde, pero no la diéresis.
    if (Typing.locale.language != "el") u else String(CharArray(u.length) { n -> "ΆΈΉΊΌΎΏ".indexOf(u[n]).let { i -> if (i < 0) u[n] else "ΑΕΗΙΟΥΩ"[i] } })
}
/** Solo la inicial, conservando su acento. */
fun String.capFirst(l: Locale = Typing.locale): String =
    if (isEmpty()) this else (if (l.language == "tr" && this[0] == 'i') "İ" else this[0].uppercaseChar().toString()) + substring(1)
fun Char.low(l: Locale = Typing.locale): Char = if (l.language == "tr") (if (this == 'I') 'ı' else if (this == 'İ') 'i' else lowercaseChar()) else if (this == 'İ') 'i' else lowercaseChar()

/** Signos que pueden ir dentro de una palabra: d'aigua, col·legi. */
fun isJoiner(c: Char) = c == '\'' || c == '·' || c == '’'

private val SPECIAL = mapOf('ł' to 'l', 'đ' to 'd', 'ø' to 'o', 'œ' to 'o', 'æ' to 'a', 'ß' to 's', 'ħ' to 'h', 'ŧ' to 't', 'ŋ' to 'n', 'ı' to 'i', 'ς' to 'σ')
private val FOLDS = CharArray(0x530) { i ->
    val c = i.toChar(); SPECIAL[c] ?: if (!c.isLetter()) c else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]
}
/** Letra base, sin signos diacríticos. */
fun fold(c: Char): Char = if (c.code < FOLDS.size) FOLDS[c.code] else if (c in '\u1e00'..'\u1eff') Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0] else c
