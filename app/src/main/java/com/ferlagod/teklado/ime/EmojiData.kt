// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.content.Context
import android.graphics.Paint

class Emoji(val s: String, val tones: List<String>, val group: Int, val line: Int)

/** Emoji más propio de cada palabra. Sin dependencias de Android. */
object EmojiIndex {
    /** Los más reconocibles, de más a menos. Unicode no dice cuál representa mejor a «perro»: 🐶, 🐩 o 🌭. */
    private val ICONIC = "😀 🔥 ☕ ❤️ 😂 🐶 🐱 🍕 ☀️ 🎂 🏖️ 🏠 🙏 👍 👎 ⚽ 🏀 🚗 ✈️ 😘 😢 😡 😴 😍 😎 🤔 📚 💰 🎵 🍺 🍷 🎉 👋 🌙 ⭐ 🌧️ ❄️ 🌈 🌹 🌸 🌳 🍎 🍌 🍓 🍞 🧀 🥚 🍔 🍟 🍝 🍣 🍫 🍦 🥗 🎁 📱 💻 📷 🚲 🚌 🚆 🚕 ⛵ 🎄 🎃 👀 💪 🧠 👶 👑 💍 💎 🔑 🔒 ⏰ 📅 ✉️ 📞 💡 🎬 🎮 🎸 🎨 🏆 🏥 🏫 ⛪ 🏔️ 🌊 🐟 🐴 🐮 🐷 🐔 🐭 🐰 🦁 🐻 🐘 🐒 🐍 🦋 🐝 🌍 🚀 💣 🔫 🗑️ ✅ ❌ ❓ 💤 💩 👻 🤖 👽 🤮 🤒 💊 💉 👗 👟 👓 🎓 ✂️ 🔨 🚿 🛏️ 🥶 🥳 🤗 💃 ⚡ 🌻 🍅 🥔 🥕 🍋 🍊 🍇 🍉 🐢 🦈 🐙 🐧".split(' ').withIndex().associate { it.value to it.index }

    /** [emojis] y [lines] (palabras clave ya normalizadas) van en paralelo. El resultado apunta a la línea. */
    fun build(emojis: List<String>, lines: List<List<String>>): Map<String, Int> {
        val best = HashMap<String, Pair<Int, Float>>(); val uses = HashMap<String, Int>()
        lines.take(emojis.size).forEachIndexed { n, w ->
            val cost = w.size * .5f + (ICONIC[emojis[n]]?.let { it * .12f } ?: PLAIN)
            w.toSet().forEach { k -> uses.merge(k, 1, Int::plus); val o = best[k]; if (o == null || cost < o.second) best[k] = n to cost }
        }
        // Fuera de los reconocibles, solo si la palabra es casi exclusiva de ese emoji.
        return best.filter { (k, v) -> k.length > 2 && if (v.second < PLAIN) uses.getValue(k) <= 60 else uses.getValue(k) <= 3 && v.second <= PLAIN + 3.5f }.mapValues { it.value.first }
    }
    private const val PLAIN = 100f
}

object EmojiData {
    @Volatile private var list: List<Emoji>? = null
    val ready get() = list != null
    /** Comprueba qué emojis sabe dibujar el dispositivo. Tarda: llamar fuera del hilo principal. */
    fun load(c: Context): List<Emoji> = list ?: synchronized(this) {
        list ?: run {
            val paint = Paint(); var g = -1; var n = -1
            c.assets.open("emoji/emoji.tsv").bufferedReader().useLines { ls ->
                ls.mapNotNull { l ->
                    if (l.startsWith("#") && '\t' !in l) { g++; null } else l.split('\t').let { f ->
                        n++; if (!paint.hasGlyph(f[0])) null else Emoji(f[0], f[1].split(' ').filter(String::isNotEmpty), g, n)
                    }
                }.toList()
            }.also { list = it }
        }
    }
    private fun names(c: Context) = c.assets.open("emoji/emoji.tsv").bufferedReader().useLines { l -> l.filter { '\t' in it }.map { it.substringBefore('\t') }.toList() }
    private val words = HashMap<String, List<List<String>>>()
    private val index = HashMap<String, Map<String, Int>>()
    /** Palabras clave por emoji en un idioma, normalizadas una sola vez; vacío si Unicode no las tiene. */
    private fun keywords(c: Context, l: String) = synchronized(words) { words.getOrPut(l) { runCatching { c.assets.open("emoji/$l.txt").bufferedReader().readLines().map { plain(it).split(' ').filter(String::isNotEmpty) } }.getOrDefault(emptyList()) } }
    private val MARKS = Regex("\\p{Mn}")
    fun plain(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(MARKS, "")
    fun search(c: Context, q: String, langs: List<String>): List<Emoji> {
        val t = plain(q).split(' ').filter(String::isNotEmpty); if (t.isEmpty()) return emptyList()
        val kw = (langs + "en").distinct().map { keywords(c, it) }
        return load(c).mapNotNull { e ->
            val w = kw.flatMap { it.getOrNull(e.line).orEmpty() }
            val score = t.sumOf { x -> if (x in w) 3 else if (w.any { it.startsWith(x) }) 1 else return@mapNotNull null as Pair<Emoji, Int>? }
            e to score
        }.sortedByDescending { it.second }.map { it.first }.take(60)
    }

    /** Emoji para una palabra exacta, o null. Solo consulta lo ya cargado por [prepare]. */
    fun suggest(word: String, langs: List<String>): String? {
        if (word.length < 3) return null; val k = plain(word); val all = list ?: return null
        return langs.firstNotNullOfOrNull { l -> synchronized(index) { index[l] }?.get(k) }?.let { n -> all.firstOrNull { it.line == n }?.s }
    }
    fun prepare(c: Context, langs: List<String>) { load(c); langs.forEach { l -> if (synchronized(index) { l !in index }) { val m = EmojiIndex.build(names(c), keywords(c, l)); synchronized(index) { index[l] = m } } } }
}
