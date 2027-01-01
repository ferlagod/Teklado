// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.os.Build
import android.service.textservice.SpellCheckerService
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import com.ferlagod.teklado.data.Prefs
import com.ferlagod.teklado.engine.Grammar
import com.ferlagod.teklado.engine.Languages
import com.ferlagod.teklado.engine.capFirst
import com.ferlagod.teklado.engine.NoWords
import com.ferlagod.teklado.engine.Suggester
import com.ferlagod.teklado.engine.Tap
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Corrector del sistema: subraya faltas en cualquier aplicación que lo pida. */
class SpellService : SpellCheckerService() {
    override fun createSession(): Session = S()

    private inner class S : Session() {
        private val engine = Engine.get(this@SpellService)
        private val prefs = Prefs(this@SpellService)
        private var lang = "es"
        private lateinit var words: Suggester

        override fun onCreate() {
            // Android indica el idioma de la sesión; si no es uno de los nuestros, vale el del teclado.
            lang = locale?.let { Locale.forLanguageTag(it.replace('_', '-')).language }?.takeIf { it in Languages } ?: prefs.activeLang.takeIf { it in prefs.languages } ?: prefs.languages.first()
            words = Suggester(NoWords, Languages.of(lang).locale)
            engine.spell.execute { words.dictionaries = Engine.langs(prefs, lang).map(engine::dict) }
        }

        /** Espera un momento a que carguen los diccionarios. Sin ellos no se marca nada. */
        private fun ready(): Boolean {
            words.user = if (prefs.incognito) NoWords else engine.store
            if (words.dictionaries.isEmpty()) run(2_000) { }
            return words.dictionaries.isNotEmpty()
        }
        private fun <T> run(ms: Long, f: () -> T): T? = engine.spell.submit(Callable(f)).let { j -> try { j.get(ms, TimeUnit.MILLISECONDS) } catch (_: TimeoutException) { j.cancel(false); null } catch (_: ExecutionException) { null } }

        override fun onGetSuggestions(t: TextInfo, limit: Int): SuggestionsInfo = if (ready()) word(t.text.orEmpty(), null, limit) else SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, null)

        override fun onGetSentenceSuggestionsMultiple(ts: Array<TextInfo>, limit: Int): Array<SentenceSuggestionsInfo> { val ok = ready(); return Array(ts.size) { i ->
            val text = if (ok) ts[i].text.orEmpty() else ""; val info = ArrayList<SuggestionsInfo>(); val off = ArrayList<Int>(); val len = ArrayList<Int>()
            fun add(s: SuggestionsInfo, o: Int, l: Int) { s.setCookieAndSequence(ts[i].cookie, ts[i].sequence); info += s; off += o; len += l }
            val dicts = words.dictionaries; val found = WORD.findAll(text).map { it.value }.toList()
            val lang = if (dicts.size > 1) dicts.maxByOrNull { d -> found.count { d.find(it) > 0 } }!!.lang else this.lang
            val g = Grammar.check(text, lang)
            for (x in g) add(SuggestionsInfo((if (Build.VERSION.SDK_INT >= 31) SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_GRAMMAR_ERROR else SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO) or SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS, x.fixes.toTypedArray()), x.start, x.length)
            var prev: String? = null
            for (m in WORD.findAll(text)) {
                if (g.none { m.range.first in it.start until it.start + it.length }) {
                    val s = word(m.value, prev, limit); if (s.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY == 0) add(s, m.range.first, m.value.length)
                }
                prev = m.value
            }
            SentenceSuggestionsInfo(info.toTypedArray(), off.toIntArray(), len.toIntArray())
        } }

        private fun word(w: String, prev: String?, limit: Int): SuggestionsInfo {
            val s = words
            // Siglas, nombres propios y texto con números no se marcan.
            if (s.dictionaries.isEmpty() || w.length < 2 || s.isKnown(w) || w.drop(1).any { it.isUpperCase() || it.isDigit() } || w[0].isUpperCase() && prev != null) return SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, null)
            val geo = Languages.of(lang).geometry; val l = Languages.of(lang).locale
            val r = run(150) { s.suggest(w.map { Tap(it) }, prev, geo, 6).items.drop(1).map { if (w[0].isUpperCase()) it.text.capFirst(l) else it.text } }.orEmpty()
                .filter { kotlin.math.abs(it.length - w.length) <= 2 }.take(if (limit > 0) limit else 5)
            return SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or if (r.isNotEmpty()) SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS else 0, r.toTypedArray())
        }
    }

    companion object {
        private val WORD = Regex("\\p{L}+(?:['’·]\\p{L}+)*")
    }
}
