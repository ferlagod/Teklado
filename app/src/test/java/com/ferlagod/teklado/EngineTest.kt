// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import com.ferlagod.teklado.engine.*
import com.ferlagod.teklado.ime.Voice
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.random.Random

class EngineTest {
    private object NoUser : UserWords {
        override fun count(word: String) = 0
        override fun withPrefix(prefix: String) = emptyList<Pair<String, Int>>()
        override fun followers(prev: String) = emptyMap<String, Int>()
        override fun isBlocked(word: String) = false
    }
    companion object {
        private fun asset(p: String) = File("src/main/assets/$p").inputStream()
        val es by lazy { Dictionary("es", asset("dict/es.bin")) }
        val en by lazy { Dictionary("en", asset("dict/en.bin")) }
        val geo = Languages.of("es").geometry
    }
    private fun sug(vararg d: Dictionary) = Suggester(NoUser).apply { dictionaries = d.toList() }
    private fun fix(s: Suggester, w: String, prev: String? = null): String {
        val r = s.suggest(w.map { Tap(it) }, prev, geo); return if (r.auto >= 0) r.items[r.auto].text else w
    }

    @Test fun diccionario() {
        for (w in listOf("casa", "mañana", "también", "Madrid", "año")) assertEquals(w, es.word(es.find(w)))
        assertEquals(-1, es.find("xqzt")); assertEquals("I", en.word(en.find("i")))
    }

    @Test fun corrigeErroresFrecuentes() {
        val s = sug(es)
        val casos = mapOf("tambien" to "también", "qeu" to "que", "hpla" to "hola", "graciad" to "gracias", "mañama" to "mañana", "ahroa" to "ahora", "problma" to "problema", "trabjo" to "trabajo", "despues" to "después")
        val mal = casos.filter { fix(s, it.key) != it.value }.map { "${it.key} -> ${fix(s, it.key)}" }
        assertTrue("$mal", mal.isEmpty())
    }

    @Test fun noTocaPalabrasCorrectas() {
        val s = sug(es); val t = "hola que tal estas hoy vamos a comer en casa de mi madre el perro come mucho pero no importa si te parece bien nos vemos luego"
        var prev: String? = null; val mal = ArrayList<String>()
        for (w in t.split(' ')) { val f = fix(s, w, prev); if (f.map(::fold) != w.toList()) mal += "$w -> $f"; prev = w }
        assertTrue("$mal", mal.isEmpty())
    }

    @Test fun multilingue() {
        val s = sug(es, en)
        assertEquals("the", fix(s, "teh")); assertEquals("también", fix(s, "tambien"))
        for (w in "the weather is nice".split(' ')) assertEquals(w, fix(s, w))
    }

    @Test fun predice() {
        val p = sug(es).predict("buenos", 3).map { it.text }; assertTrue("$p", "días" in p)
        assertEquals(3, sug(es).predict(null, 3).size)
    }

    @Test fun rapidez() {
        val s = sug(es, en); repeat(30) { fix(s, "trabajando") }
        val t = System.nanoTime(); repeat(50) { fix(s, "trabakando", "estoy") }; val ms = (System.nanoTime() - t) / 50e6
        println("sugerencia: %.2f ms".format(ms)); assertTrue("$ms", ms < 40)
    }

    @Test fun deslizar() {
        val g = GlideDecoder(NoUser).apply { build(listOf(es), Languages.of("es").letters) }; val rnd = Random(7)
        val words = "hola casa gracias mañana trabajo cuando porque siempre teléfono amigo noche ciudad escuela tiempo mejor verdad comida playa dinero pregunta semana familia nosotros importante música".split(' ')
        var top1 = 0; var top3 = 0; val mal = ArrayList<String>()
        for (w in words) repeat(4) {
            val k = w.map { geo.pos(it)!! }; val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
            val j = k.map { floatArrayOf(it[0] + rnd.nextFloat() * .5f - .25f, it[1] + rnd.nextFloat() * .5f - .25f) }
            for (i in 0 until j.size - 1) for (t in 0 until 10) { xs += j[i][0] + (j[i + 1][0] - j[i][0]) * t / 10; ys += j[i][1] + (j[i + 1][1] - j[i][1]) * t / 10 }
            xs += j.last()[0]; ys += j.last()[1]
            val r = g.decode(xs.toFloatArray(), ys.toFloatArray(), null, geo).map { it.text }
            if (r.firstOrNull() == w) top1++ else mal += "$w->$r"; if (w in r.take(3)) top3++
        }
        val n = words.size * 4; println("deslizar: top1 $top1/$n top3 $top3/$n $mal"); assertTrue("$mal", top1 > n * .8 && top3 > n * .9)
    }

    @Test fun puntuacionHablada() {
        assertEquals("Hola, ¿cómo estás?", Voice.punctuate("Hola coma abre interrogación cómo estás cierra interrogación", "es"))
        assertEquals("Vale. Nos vemos", Voice.punctuate("Vale punto nos vemos", "es")); assertEquals("el puntoazul", Voice.punctuate("el puntoazul", "es"))
    }

    @Test fun mayusculasTurcasYGriegas() {
        try {
            Typing.locale = java.util.Locale.forLanguageTag("tr"); assertEquals("İstanbul", "istanbul".capFirst()); assertEquals("ışık", "IŞIK".low())
            Typing.locale = java.util.Locale.forLanguageTag("el"); assertEquals("ΑΘΗΝΑ", "Αθήνα".up()); assertEquals("Ώρα", "ώρα".capFirst())
        } finally { Typing.locale = java.util.Locale.ROOT }
    }

    @Test fun apostrofos() {
        val s = sug(Dictionary("it", asset("dict/it.bin"))); assertTrue(s.isKnown("l'acqua")); assertEquals("l'acqua", fix(s, "l'acqua")); assertEquals("l'acqua", fix(s, "l'acqja"))
        assertTrue(sug(Dictionary("ca", asset("dict/ca.bin"))).isKnown("col·legi"))
    }

    @Test fun compuestosAlemanes() { assertTrue(sug(Dictionary("de", asset("dict/de.bin"))).isKnown("Küchentischlampe".substring(0, 11))) }

    @Test fun gramatica() {
        fun f(s: String, l: String = "es") = Grammar.check(s, l).map { it.fixes[0] }
        assertEquals(listOf("a ver si"), f("haber si vienes")); assertEquals(listOf("ha"), f("esto a sido fácil")); assertEquals(listOf("have"), f("I could of gone", "en"))
        assertEquals(emptyList<String>(), f("Voy a casa de mi madre y luego va a haber una fiesta")); assertEquals(listOf("de"), f("la casa de de Ana"))
    }
}
