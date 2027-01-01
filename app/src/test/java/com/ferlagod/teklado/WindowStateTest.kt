// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import com.ferlagod.teklado.ime.Fold
import com.ferlagod.teklado.ime.TekladoService
import com.ferlagod.teklado.ime.WindowState
import org.junit.Assert.*
import org.junit.Test

class WindowStateTest {
    private fun dp(w: Int, h: Int, sw: Int = minOf(w, h), fold: Fold? = null) = WindowState(w * 2, h * 2, 2f, sw, fold)
    private val phone = dp(411, 914); private val side = dp(914, 411); private val tabLand = dp(1280, 800); private val tabPort = dp(800, 1280)
    private fun total(w: WindowState, rows: Int, pct: Int = 100) = w.rowDp(rows, pct) * rows + 6 + WindowState.STRIP_DP

    @Test fun clasifica() {
        assertFalse(phone.large); assertFalse(phone.landscapePhone)
        assertFalse("un móvil girado no es una tableta", side.large); assertTrue(side.landscapePhone); assertFalse(dp(1000, 500).large)
        assertTrue(tabLand.large); assertTrue(tabPort.large); assertFalse(tabLand.landscapePhone); assertFalse(tabLand.oneHandAllowed); assertTrue(tabPort.oneHandAllowed)
        assertFalse(dp(360, 840).large); assertTrue(dp(690, 830).large)
        // Plegable abierto pequeño: lo delata la bisagra vertical.
        val v = Fold(true, false, 600, 0, 600, 1100); assertFalse(dp(610, 550).large); assertTrue(dp(610, 550, fold = v).large)
        // Media pantalla de una tableta.
        assertFalse(dp(400, 800, 400).large)
    }

    @Test fun medioPlegado() {
        val f = Fold(false, true, 0, 900, 822, 900); val w = dp(411, 914, fold = f)
        assertTrue(w.tabletop); assertFalse(w.copy(fold = f.copy(halfOpen = false)).tabletop); assertFalse(w.copy(fold = f.copy(vertical = true)).tabletop)
        assertTrue(total(w, 5, 140) <= (w.heightPx - 900) / 2f)
    }

    @Test fun alturaMaxima() {
        for (rows in 4..5) { assertTrue(total(tabLand, rows) <= 800 * .42f + .1f); assertTrue(total(tabPort, rows) <= 1280 * .45f); assertTrue(total(side, rows) <= 411 * .48f + .1f) }
        for (w in listOf(phone, side, tabLand, tabPort)) for (rows in 4..6) assertTrue("$w $rows", total(w, rows, 140) <= maxOf(w.heightDp * .6f + .1f, 28f * rows + 50))
        assertEquals(54f, phone.rowDp(4, 100), .01f); assertTrue(phone.rowDp(4, 120) > phone.rowDp(4, 100)); assertTrue(phone.rowDp(4, 100, true) < 54f)
    }

    @Test fun flotanteNuncaSeSale() {
        for (win in listOf(300, 500, 1080, 2400)) for (left in listOf(-50, 0, 200, win - 10, win + 500)) for (w in listOf(0, 400, 9000)) {
            val (a, x) = TekladoService.floatSize(w, left, 480, win); assertTrue("$win $left $w", x >= 0 && a > 0 && x + a <= win && a >= minOf(480, win))
        }
    }

    @Test fun mayusculasSegunElCampo() {
        val caps = 0x4000; val multi = 0x20000
        assertEquals(1, TekladoService.capsType(1)); assertEquals(1 or multi or caps, TekladoService.capsType(1 or multi)); assertEquals(1 or 0x40 or caps, TekladoService.capsType(1 or 0x40))
        assertEquals(1 or 0xb0, TekladoService.capsType(1 or 0xb0)); assertEquals(1 or 0x1000 or multi, TekladoService.capsType(1 or 0x1000 or multi))
    }
}
