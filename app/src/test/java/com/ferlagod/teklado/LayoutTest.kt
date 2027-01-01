// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import com.ferlagod.teklado.engine.Languages
import com.ferlagod.teklado.keyboard.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class LayoutTest {
    private fun spec(l: String, tablet: Boolean, variant: String = "std", prog: Boolean = false, num: Boolean = false) = LayoutSpec(l, num, false, true, tablet, 1, null, 0, variant, prog)
    private fun w(r: List<Key>) = Plan.total(r)

    @Test fun todosLosIdiomasTienenFilasValidas() {
        for (l in Languages.ALL) for (tab in listOf(false, true)) for (v in listOf("std", "colemak", "dvorak")) for (prog in listOf(false, true)) for (num in listOf(false, true)) {
            val s = spec(l.code, tab, v, prog, num); val n = "${l.code} $tab $v $prog $num"
            val a = Layouts.letters(s); assertEquals(n, 4 + (if (prog) 1 else 0) + if (num) 1 else 0, a.size)
            for (r in a + Layouts.symbols(s, false) + Layouts.symbols(s, true)) { assertTrue(n, r.isNotEmpty()); for (k in r) { assertTrue("$n ${k.label}", k.w > 0); assertTrue(n, k.label.isNotEmpty() || k.icon != 0 || k.code == Code.SPACE) } }
            val have = a.flatten().filter { it.isLetter }.map { it.label[0] }.toSet(); assertEquals(n, emptySet<Char>(), l.letters - have)
        }
    }

    @Test fun enTabletaLosSimbolosOcupanLoMismo() {
        for (l in Languages.ALL) for (v in listOf("std", "dvorak")) {
            val s = spec(l.code, true, v); val a = Layouts.letters(s).maxOf(::w)
            for (second in listOf(false, true)) { val b = Layouts.symbols(s, second); for (r in b) assertEquals("${l.code} $v $second", a, w(r), .01f); assertEquals(Layouts.letters(s).last().last().code, b.last().last().code) }
        }
    }

    @Test fun corteEquilibrado() {
        for (l in Languages.ALL) for (tab in listOf(false, true)) for (r in Layouts.letters(spec(l.code, tab))) { val c = Layouts.cut(r); assertTrue("${l.code} ${r.map { it.label }} $c", abs(c - w(r) / 2) <= .76f) }
        fun left(l: String, i: Int) = Layouts.letters(spec(l, false))[i].let { r -> val c = Layouts.cut(r); var x = 0f; r.takeWhile { x += it.w; x <= c + .01f }.joinToString("") { it.label } }
        assertEquals("qwert", left("es", 0)); assertEquals("asdfg", left("es", 1)); assertEquals("asdfg", left("en", 1)); assertEquals("qwert", left("de", 0))
    }

    private fun centers(p: Plan, rows: List<List<Key>>) = buildMap {
        rows.forEachIndexed { i, r -> var u = (p.maxW - w(r)) / 2; for (k in r) { if (k.isLetter) put(k.label[0], p.x(u + k.w / 2, p.shift > 0 && u > p.cuts[i] - .01f)); u += k.w } }
    }

    @Test fun partidoConservaLasVecinasYEsquivaLaBisagra() {
        val rows = Layouts.letters(spec("es", true)); val dp = 2.6f
        for (hinge in listOf(null, 1040..1120, 1000..1000)) {
            val p = Plan(rows, 2160, dp, true, hinge); val c = centers(p, rows)
            for ((a, b) in listOf('t' to 'y', 'g' to 'h', 'v' to 'b')) {
                assertTrue("$hinge $a$b", c.getValue(b) - c.getValue(a) > 2 * p.unit)
                assertEquals("$hinge $a$b", 1f, (p.flat(c.getValue(b)) - p.flat(c.getValue(a))) / p.unit, .02f)
            }
            if (hinge != null) for ((k, x) in c) assertTrue("$k", x + p.unit / 2 <= hinge.first + 1 || x - p.unit / 2 >= hinge.last - 1)
            // Cruzar el hueco no da saltos.
            var last = -1f; for (x in 0..2160 step 5) { val f = p.flat(x.toFloat()); assertTrue(abs(f - last) < 20); last = f }
        }
        val whole = Plan(rows, 2160, dp, false); assertEquals(0f, whole.shift); assertEquals(777f, whole.flat(777f))
    }

    @Test fun numericoYMorseCentradosSinPartir() {
        val s = spec("es", true)
        for (rows in listOf(Layouts.numpad(s, false), Layouts.numpad(s, true), Layouts.morse(s))) {
            val p = Plan(rows, 2160, 2.6f, false, null, 480 * 2.6f); assertEquals(0f, p.shift); assertEquals(1080f, p.x(p.maxW / 2, false), 1f); assertTrue(p.unit * p.maxW <= 480 * 2.6f)
        }
    }

    @Test fun variantes() {
        val en = Languages.of("en"); assertEquals("qwfpgjluy", Layouts.rows(en, "colemak")[0]); assertEquals("aoeuidhtns", Layouts.rows(en, "dvorak")[1])
        assertTrue('ñ' in Layouts.rows(Languages.of("es"), "colemak").joinToString("")); assertEquals(Languages.of("fr").rows, Layouts.rows(Languages.of("fr"), "colemak")); assertEquals(Languages.of("el").rows, Layouts.rows(Languages.of("el"), "dvorak"))
        assertEquals(listOf(Code.ESC, Code.TAB, Code.CTRL, Code.ALT, Code.LEFT, Code.RIGHT, Code.HOME, Code.END), Layouts.letters(spec("en", false, prog = true))[0].map { it.code })
    }

    @Test fun elPuntoOfreceInterrogacion() { val k = Layouts.letters(spec("es", false)).last().first { it.label == "." }; assertEquals("?", k.pops[k.pick].text) }
}
