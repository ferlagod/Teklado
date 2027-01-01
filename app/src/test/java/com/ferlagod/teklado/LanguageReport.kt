// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import com.ferlagod.teklado.engine.*
import com.ferlagod.teklado.ime.Voice
import com.ferlagod.teklado.keyboard.Code
import com.ferlagod.teklado.keyboard.LayoutSpec
import com.ferlagod.teklado.keyboard.Layouts
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Mide cada idioma con frases que no se usaron para construir su diccionario y escribe
 * build/reports/languages.json, de donde tools/language_table.py saca los porcentajes del README.
 */
class LanguageReport {
    private object NoUser : UserWords {
        override fun count(word: String) = 0
        override fun withPrefix(prefix: String) = emptyList<Pair<String, Int>>()
        override fun followers(prev: String) = emptyMap<String, Int>()
        override fun isBlocked(word: String) = false
    }

    @Test fun todosLosIdiomas() {
        val out = ArrayList<String>(); val bad = ArrayList<String>()
        for (l in Languages.ALL) {
            Typing.locale = l.locale
            val d = Dictionary(l.code, File("src/main/assets/dict/${l.code}.bin").inputStream()); val s = Suggester(NoUser).apply { dictionaries = listOf(d) }
            val held = javaClass.getResource("/heldout/${l.code}.txt")!!.readText().lines().filter { it.isNotBlank() }
            val sents = held.map { Regex("\\p{L}+(?:['’·]\\p{L}+)*").findAll(it).map { m -> m.value }.toList() }
            val toks = sents.flatten(); val rnd = Random(5)

            val keys = Layouts.letters(LayoutSpec(l.code, false, false, false, false, 0, null, 0)).flatten()
            val reach = keys.filter { it.code == 0 }.flatMap { k -> listOf(k.label) + k.pops.map { it.text } }.toSet()
            val letters = toks.joinToString("").low().filter { it.isLetter() }; val keyed = letters.count { it.toString() in reach } / letters.length.toDouble()
            val known = toks.count { s.isKnown(it) } / toks.size.toDouble()

            var hit = 0; var n = 0
            for (w in sents) for (i in 1 until w.size) { n++; if (s.predict(w[i - 1], 3).any { it.text.low() == w[i].low() }) hit++ }
            val next = hit / n.toDouble()

            // Una errata por palabra: tecla vecina, trasposición u omisión.
            val g = l.geometry; var fixed = 0; var top = 0; var m = 0
            for (w in sents) for (i in w.indices) {
                val t = w[i].low(); if (t.length !in 4..10 || d.find(t) < 0 || !t.all { it.isLetter() } || m >= 400) continue
                val p = rnd.nextInt(1, t.length - 1); m++
                val typo = when (m % 3) {
                    0 -> { val c = g.pos(t[p]) ?: continue; val near = g.centers.entries.filter { it.key.isLetter() && it.key != g.base(t[p]) }.minBy { (_, q) -> Math.hypot((q[0] - c[0]).toDouble(), (q[1] - c[1]).toDouble()) + rnd.nextDouble() * .3 }.key; t.replaceRange(p, p + 1, near.toString()) }
                    1 -> t.substring(0, p) + t[p + 1] + t[p] + t.substring(p + 2)
                    else -> t.removeRange(p, p + 1)
                }
                val r = s.suggest(typo.map { Tap(it) }, w.getOrNull(i - 1), g)
                if (r.auto >= 0 && r.items[r.auto].text.low() == t || typo == t) fixed++
                if (r.items.any { it.text.low() == t }) top++
            }
            var wrong = 0; var ok = 0
            for (w in sents) for (i in w.indices) { val t = w[i]; if (t.length < 2 || ok >= 1500) continue; ok++; val r = s.suggest(t.map { Tap(it) }, w.getOrNull(i - 1), g); if (r.auto >= 0 && r.items[r.auto].text.low() != t.low()) wrong++ }

            val gl = GlideDecoder(NoUser).apply { build(listOf(d), l.letters) }; var g1 = 0; var gn = 0
            for (w in toks) {
                val t = w.low(); if (t.length !in 3..11 || d.find(t) < 0 || gn >= 200) continue
                val k = t.filter { it.isLetter() }.mapNotNull { g.pos(it) }.map { floatArrayOf(it[0] + rnd.nextFloat() * .5f - .25f, it[1] + rnd.nextFloat() * .5f - .25f) }; if (k.size < 2) continue
                val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
                for (i in 0 until k.size - 1) for (q in 0 until 8) { xs += k[i][0] + (k[i + 1][0] - k[i][0]) * q / 8; ys += k[i][1] + (k[i + 1][1] - k[i][1]) * q / 8 }
                xs += k.last()[0]; ys += k.last()[1]; gn++
                if (gl.decode(xs.toFloatArray(), ys.toFloatArray(), null, g).take(3).any { it.text.low() == t }) g1++
            }
            val words = (1 until d.chars.size).count { d.isWord(it) }
            out += """"${l.code}":{"name":"${l.name}","status":"${l.status.name}","words":$words,"keys":$keyed,"known":$known,"next":$next,"fix":${fixed / m.toDouble()},"top3":${top / m.toDouble()},"wrong":${wrong / ok.toDouble()},"glide":${g1 / gn.toDouble()},"hand":${if (l.latin) 1 else 0},"signs":${l.code in Voice.SIGNS},"grammar":${l.code in setOf("es", "en")},"tokens":${toks.size}}"""
            println("%s teclas %.3f vocab %.3f siguiente %.3f corrige %.3f top3 %.3f estropea %.3f desliza %.3f (%d)".format(l.code, keyed, known, next, fixed / m.toDouble(), top / m.toDouble(), wrong / ok.toDouble(), g1 / gn.toDouble(), toks.size))
            if (keyed < .99) bad += "${l.code}: letras sin tecla ${letters.filter { it.toString() !in reach }.toSet()}"
        }
        Typing.locale = java.util.Locale.ROOT
        File("build/reports").mkdirs(); File("build/reports/languages.json").writeText(out.joinToString(",\n", "{", "}"))
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
