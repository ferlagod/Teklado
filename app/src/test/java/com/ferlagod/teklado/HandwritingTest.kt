// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import com.ferlagod.teklado.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Palabras compuestas con letras reales de seis personas que el modelo no vio al entrenar. */
class HandwritingTest {
    private val hw = Handwriting(File("src/main/assets/hand/model.bin").inputStream())
    private val es = Dictionary("es", File("src/main/assets/dict/es.bin").inputStream())
    private val lm = { w: String -> es.find(w).let { if (it > 0) es.logP(it) * .35f else -9f } }
    private val starts = { w: String -> es.prefix(w) > 0 }
    private val ink = File("src/test/resources/uji_sample.txt").readLines().filter { it[0] != '#' }.associate { l ->
        val (w, c, p) = l.split(' ', limit = 3); (w.toInt() to c[0]) to p.split('|').map { s -> s.split(' ', ',').map(String::toFloat) }
    }
    private fun write(t: String, who: Int): List<Stroke>? {
        val r = Random(t.hashCode() + who); var x = 0f; val out = ArrayList<Stroke>()
        for (c in t) {
            val g = ink[who to c] ?: return null; val xs = g.flatMap { it.filterIndexed { i, _ -> i % 2 == 0 } }
            g.forEach { s -> out += Stroke(FloatArray(s.size) { if (it % 2 == 0) s[it] - xs.min() + x else s[it] }) }
            x += xs.max() - xs.min() + 60 + r.nextInt(90)
        }
        return out
    }
    private val words = ("hola casa que para como bien todo ahora gracias perro gato amigo mucho tiempo vida noche agua bueno libro mesa puerta calle trabajo ciudad familia padre madre " +
        "hermano escuela comida playa verde rojo blanco negro grande lunes jueves domingo enero junio octubre llamar hablar comer vivir llegar poder querer buscar pagar mirar salir").split(' ')
    private val other = "también mejor siempre donde cuando persona mundo semana ventana camino carta fiesta música fuego tierra viento coche tren barco avión médico dinero tienda fruta leche queso carne pan sopa manzana zapato camisa sombrero jardín árbol cielo estrella sol luna nieve lluvia correr saltar dormir abrir cerrar jugar cantar bailar leer pensar".split(' ').filter { w -> w.all { it in 'a'..'z' } }
    private fun hits(l: List<String>, n: Int, same: (String, String) -> Boolean): Float {
        var ok = 0; var all = 0
        for (w in l) for (p in 0..5) { val s = write(w, p) ?: continue; all++; if (hw.recognize(s, starts, lm).take(n).any { same(it, w) }) ok++ }
        return ok * 100f / all
    }

    @Test fun palabras() {
        val low = { a: String, b: String -> a.replaceFirstChar { it.lowercaseChar() } == b }
        for (p in 0..5) assertEquals("hola, persona $p", "hola", hw.recognize(write("hola", p)!!, starts, lm)[0].lowercase())
        for (l in listOf(words, other)) {
            val a = hits(l, 1, low); val b = hits(l, 3, low); println("MED %.0f %.0f".format(a, b))
            assertTrue("a la primera: $a %", a >= 90); assertTrue("entre tres: $b %", b >= 95)
        }
    }

    @Test fun cifras() { val a = hits(listOf("2027", "15", "380", "1492", "64"), 1) { x, y -> x == y }; println("MED cifras $a"); assertTrue("$a %", a >= 80) }

    /** Lo que no está en el diccionario debe poder escribirse: se acepta en cualquiera de las propuestas. */
    @Test fun desconocidas() { val l = listOf("teklado", "ferlagod", "zubimo", "kandero"); val a = hits(l, 4) { x, y -> x.equals(y, true) }; println("MED desconocidas $a"); assertTrue("$a %", a >= 60) }
}
