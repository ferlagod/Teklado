// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import com.ferlagod.teklado.data.Shortcuts
import com.ferlagod.teklado.engine.*
import com.ferlagod.teklado.ime.EmojiIndex
import com.ferlagod.teklado.ime.Voice
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Date
import java.util.Locale

class EngineRegressionTest {
    private fun f(s: String, l: String) = Grammar.check(s, l).map { it.fixes[0] }

    @Test fun gramaticaSinFalsosPositivos() {
        for (s in listOf("a European country", "on your right", "check your going rate", "a one-way street", "a university", "your wrong answer", "a once famous man", "an apple")) assertEquals(s, emptyList<String>(), f(s, "en"))
        assertEquals(listOf("an"), f("a apple", "en")); assertEquals(listOf("you're"), f("your welcome", "en")); assertEquals(listOf("An"), f("A elephant", "en"))
        assertEquals(listOf("había muchos"), f("habían muchos", "es")); assertEquals(listOf("habrá problemas"), f("habrán problemas", "es"))
    }

    @Test fun puntuacionTrasSalto() {
        assertEquals("Hola.\n Adiós", Voice.punctuate("Hola punto y aparte adiós", "es")); assertEquals("Uno\n Dos", Voice.punctuate("Uno nueva línea dos", "es"))
    }

    @Test fun atajos() {
        assertEquals(";mail", Shortcuts.token("hola ;mail")); assertEquals("tel1", Shortcuts.token("tel1")); assertEquals("", Shortcuts.token("hola ")); assertEquals("", Shortcuts.token(null)); assertEquals("@dir", Shortcuts.token("a\n@dir"))
        val d = Date(1_800_000_000_000L); val es = Locale.forLanguageTag("es-ES")
        assertTrue(Regex("Hoy \\d{1,2}/\\d{1,2}/\\d{2,4}, \\d{1,2}:\\d{2}").matches(Shortcuts.expand("Hoy {fecha}, {hora}", d, es)))
        assertEquals("[a\$1\\] {otra}", Shortcuts.expand("[{portapapeles}] {otra}", d, es) { "a\$1\\" }); assertEquals("[]", Shortcuts.expand("[{clipboard}]", d, es))
        var asked = false; Shortcuts.expand("sin variables", d, es) { asked = true; "x" }; assertFalse(asked)
    }

    @Test fun deshacerYRehacer() {
        val u = UndoLog(3); var t = ""; fun type(s: String) { u.push(t, "|fin"); t = s }
        fun go(s: UndoLog.Step?) { s!!; t = t.dropLast(s.delete) + s.insert }
        type("hola"); type("hola que"); type("adiós")
        go(u.undo(t, "|fin")); assertEquals("hola que", t); go(u.undo(t, "|fin")); assertEquals("hola", t); go(u.redo(t, "|fin")); assertEquals("hola que", t); go(u.redo(t, "|fin")); assertEquals("adiós", t); assertNull(u.redo(t, "|fin"))
        go(u.undo(t, "|fin")); type("otra"); assertNull("escribir borra lo rehecho", u.redo(t, "|fin"))
        assertNull("el cursor se movió", u.undo("ot", "ra|fin")); assertNull("y el historial se descarta", u.undo(t, "|fin"))
        repeat(10) { type("x$it") }; var n = 0; while (true) { go(u.undo(t, "|fin") ?: break); n++ }; assertEquals(3, n)
    }

    @Test fun letrasSiguientes() {
        val s = Suggester(NoWords).apply { dictionaries = listOf(EngineTest.es) }
        val n = s.nextChars("grac"); assertTrue("$n", 'i' in n); assertFalse("$n", 'x' in n); assertEquals(emptySet<Char>(), s.nextChars("xqz")); assertTrue('o' in s.nextChars("canci"))
    }

    @Test fun emojiDeUnaPalabra() {
        fun plain(x: String) = java.text.Normalizer.normalize(x.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "")
        val e = File("src/main/assets/emoji/emoji.tsv").readLines().filter { '\t' in it }.map { it.substringBefore('\t') }
        fun index(l: String, d: Dictionary): (String) -> String? {
            val i = EmojiIndex.build(e, File("src/main/assets/emoji/$l.txt").readLines().map { plain(it).split(' ').filter(String::isNotEmpty) }); val s = Suggester(NoWords).apply { dictionaries = listOf(d) }
            return { w -> if (s.isVeryCommon(w)) null else i[plain(w)]?.let(e::get) }
        }
        val es = index("es", EngineTest.es); val en = index("en", EngineTest.en)
        for ((w, x) in mapOf("fuego" to "🔥", "corazón" to "❤️", "perro" to "🐶", "café" to "☕", "sol" to "☀️", "risa" to "😂", "casa" to "🏠", "música" to "🎵")) assertEquals(w, x, es(w))
        for ((w, x) in mapOf("fire" to "🔥", "love" to "❤️", "dog" to "🐶", "coffee" to "☕", "money" to "💰")) assertEquals(w, x, en(w))
        for (w in "con los las para este más por que como una".split(' ')) assertNull(w, es(w)); for (w in "the you this can and with".split(' ')) assertNull(w, en(w))
    }

    @Test fun sinPalabrasPersonalesSiSePide() {
        val mine = object : UserWords { override fun count(word: String) = if (word == "xurri") 9 else 0; override fun withPrefix(prefix: String) = if ("xurri".startsWith(prefix)) listOf("Xurri" to 9) else emptyList(); override fun followers(prev: String) = emptyMap<String, Int>(); override fun isBlocked(word: String) = false }
        val s = Suggester(mine).apply { dictionaries = listOf(EngineTest.es) }; val g = EngineTest.geo
        assertTrue(s.isKnown("xurri")); s.user = NoWords; assertFalse(s.isKnown("xurri")); assertFalse(s.suggest("xurr".map { Tap(it) }, null, g).items.any { it.text == "Xurri" })
    }

    @Test fun indicesDeDeslizarSeReutilizan() {
        val g = GlideDecoder(NoWords); val a = Languages.of("es").letters; val b = Languages.of("en").letters
        fun ms(f: () -> Unit): Long { val t = System.nanoTime(); f(); return (System.nanoTime() - t) / 1_000_000 }
        g.build(listOf(EngineTest.es), a); g.build(listOf(EngineTest.es), b); assertTrue(ms { repeat(20) { g.build(listOf(EngineTest.es), a); g.build(listOf(EngineTest.es), b) } } < 50)
    }
}
