// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.data

import org.json.JSONArray
import org.json.JSONObject

/** Copia local del diccionario personal y los ajustes. Nunca incluye el portapapeles. */
object Backup {
    const val VERSION = 1
    const val MAX_BYTES = 5 * 1024 * 1024
    private const val MAX_WORDS = 50_000
    private const val MAX_SHORTCUTS = 2_000

    data class Word(val form: String, val count: Int)
    class Data(val prefs: Map<String, Any>, val shortcuts: Map<String, String>, val words: List<Word>, val blocked: List<String>)
    class Invalid(m: String) : Exception(m)

    private fun bools(vararg k: String) = k.associateWith { { v: Any -> v is Boolean } }
    private fun ints(vararg k: Pair<String, IntRange>) = k.associate { (n, r) -> n to { v: Any -> v is Int && v in r } }
    private fun texts(vararg k: Pair<String, Regex>) = k.associate { (n, r) -> n to { v: Any -> v is String && r.matches(v) } }
    /** Ajustes que se copian y qué valores admite cada uno. Lo que no está aquí se ignora al importar. */
    val PREFS: Map<String, (Any) -> Boolean> =
        bools("multilingual", "glide", "autocorrect", "suggestions", "autocaps", "doubleSpace", "learn", "incognito", "clipboard", "spokenPunctuation", "numberRow", "symbolHints",
            "floating", "split", "preview", "keyBorders", "emojiSuggestions", "shortcutAutoExpand", "dynamicHitbox", "programmerRow", "compactHardKb") +
        ints("heightPct" to 70..140, "heightPctLand" to 70..140, "oneHand" to 0..2, "haptic" to 0..100, "sound" to 0..100, "photoDim" to 0..80, "hapticStyle" to 0..2,
            "longPressMs" to 150..500, "cursorSensitivity" to 50..200, "deleteSwipeSensitivity" to 50..200, "bottomPadDp" to 0..32) +
        texts("langs" to Regex("[a-z]{2}(,[a-z]{2}){0,40}"), "theme" to Regex("[a-z]{2,20}"), "tools" to Regex("[a-z,]{0,200}"), "variant" to Regex("std|colemak|dvorak"),
            "translateFrom" to Regex("[a-z]{2,3}"), "translateTo" to Regex("[a-z]{2,3}"))

    fun encode(d: Data): String = JSONObject().put("app", "teklado").put("version", VERSION)
        .put("prefs", JSONObject().apply { d.prefs.forEach { (k, v) -> if (PREFS[k]?.invoke(v) == true) put(k, v) } })
        .put("shortcuts", JSONObject().apply { d.shortcuts.forEach { (k, v) -> put(k, v) } })
        .put("words", JSONArray().apply { d.words.forEach { put(JSONObject().put("w", it.form).put("n", it.count)) } })
        .put("blocked", JSONArray().apply { d.blocked.forEach { put(it) } }).toString(1)

    /** Lee una copia. Cualquier tipo inesperado la invalida entera: no se importa nada a medias. */
    fun decode(s: String): Data {
        if (s.length > MAX_BYTES) throw Invalid("size")
        try {
            val o = JSONObject(s)
            if (o.get("app") != "teklado" || o.get("version") != VERSION) throw Invalid("version")
            val p = HashMap<String, Any>(); val po = o.getJSONObject("prefs")
            for (k in po.keys()) { val ok = PREFS[k] ?: continue; val v = po.get(k); if (!ok(v)) throw Invalid("prefs.$k"); p[k] = v }
            val sc = LinkedHashMap<String, String>(); val so = o.getJSONObject("shortcuts"); if (so.length() > MAX_SHORTCUTS) throw Invalid("shortcuts")
            for (k in so.keys()) { val v = so.get(k); if (v !is String || v.isBlank() || v.length > 5_000 || k.isBlank() || k.length > 50 || k.any(Char::isWhitespace)) throw Invalid("shortcuts"); sc[k] = v }
            fun word(v: Any?): String = (v as? String)?.takeIf { it.length in 1..30 && it.all { c -> c.isLetter() || c in "'’·" } } ?: throw Invalid("words")
            val wa = o.getJSONArray("words"); val ba = o.getJSONArray("blocked"); if (wa.length() > MAX_WORDS || ba.length() > MAX_WORDS) throw Invalid("words")
            val words = List(wa.length()) { i -> wa.getJSONObject(i).let { w -> Word(word(w.get("w")), (w.get("n") as? Int)?.takeIf { it in 1..1_000_000 } ?: throw Invalid("words")) } }
            return Data(p, sc, words, List(ba.length()) { word(ba.get(it)) })
        } catch (e: Invalid) { throw e } catch (e: Exception) { throw Invalid("json") } catch (e: StackOverflowError) { throw Invalid("json") }
    }
}
