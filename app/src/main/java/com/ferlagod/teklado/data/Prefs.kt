// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.data

import android.content.Context
import android.content.SharedPreferences
import com.ferlagod.teklado.engine.Languages
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Ajustes del teclado. Todo es local; nada se sincroniza ni se copia a la nube. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("teklado", Context.MODE_PRIVATE)

    private class P<T>(val get: SharedPreferences.(String) -> T, val set: SharedPreferences.Editor.(String, T) -> Unit) : ReadWriteProperty<Prefs, T> {
        override fun getValue(thisRef: Prefs, property: KProperty<*>) = thisRef.sp.get(property.name)
        override fun setValue(thisRef: Prefs, property: KProperty<*>, value: T) {
            thisRef.sp.edit().also { it.set(property.name, value) }.apply()
        }
    }
    private fun bool(d: Boolean) = P({ getBoolean(it, d) }, { k, v -> putBoolean(k, v) })
    private fun int(d: Int) = P({ getInt(it, d) }, { k, v -> putInt(k, v) })
    private fun str(d: String) = P({ getString(it, d)!! }, { k, v: String -> putString(k, v) })

    private var langs by str(defaultLangs(context))
    var languages: List<String>
        get() = langs.split(',').filter { it in Languages }.ifEmpty { listOf("es") }
        set(v) { langs = v.joinToString(",") }
    var activeLang by str("")
    var multilingual by bool(true)

    var glide by bool(true)
    var autocorrect by bool(true)
    var suggestions by bool(true)
    var autocaps by bool(true)
    var doubleSpace by bool(true)
    var learn by bool(true)
    var contacts by bool(false)
    var incognito by bool(false)
    var clipboard by bool(true)
    var spokenPunctuation by bool(true)
    var emojiSuggestions by bool(true)
    var shortcutAutoExpand by bool(false)

    var numberRow by bool(false)
    var symbolHints by bool(false)
    var heightPct by int(100)
    /** Altura con el móvil girado. */
    var heightPctLand by int(100)
    var bottomPadDp by int(0)
    /** std, colemak o dvorak; solo en idiomas con QWERTY. */
    var variant by str("std")
    var programmerRow by bool(false)
    var compactHardKb by bool(true)
    /** 0 normal, 1 izquierda, 2 derecha. */
    var oneHand by int(0)
    var floating by bool(false)
    var floatX by int(-1)
    var floatY by int(-1)
    var floatW by int(300)
    /** Teclado partido en pantallas anchas (plegables y tabletas). */
    var split by bool(true)

    var haptic by int(40)
    var sound by int(0)
    var preview by bool(true)
    /** 0 normal, 1 suave, 2 firme. */
    var hapticStyle by int(0)
    var longPressMs by int(320)
    /** En tanto por ciento: 100 es lo de serie, más es más rápido. */
    var cursorSensitivity by int(100)
    var deleteSwipeSensitivity by int(100)
    var dynamicHitbox by bool(true)

    var theme by str("auto")
    var keyBorders by bool(true)
    var photoDim by int(35)
    /** Cambia con cada foto para que el teclado la vuelva a cargar. */
    var photoVersion by int(0)

    private var tools by str("clipboard,translate,edit,theme,settings")
    var toolbar: List<String>
        get() = tools.split(',').filter { it.isNotEmpty() }
        set(v) { tools = v.joinToString(",") }

    var translateFrom by str("es")
    var translateTo by str("en")
    var recentEmoji by str("")
    private var emojiTones by str("")
    /** Último tono elegido para cada emoji. */
    var tones: Map<String, String>
        get() = emojiTones.split(' ').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        set(v) { emojiTones = v.entries.joinToString(" ") { "${it.key}=${it.value}" } }

    fun export(): Map<String, Any> = sp.all.filterKeys { it in Backup.PREFS }.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
    fun import(m: Map<String, Any>) = sp.edit().apply { m.forEach { (k, v) -> when (v) { is Boolean -> putBoolean(k, v); is Int -> putInt(k, v); is String -> putString(k, v) } } }.apply()

    companion object {
        private fun defaultLangs(c: Context): String {
            val l = c.resources.configuration.locales
            return (0 until l.size()).map { l[it].language }.filter { it in Languages }.distinct().joinToString(",").ifEmpty { "es" }
        }
    }
}
