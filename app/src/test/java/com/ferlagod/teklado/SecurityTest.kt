// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import com.ferlagod.teklado.data.Backup
import com.ferlagod.teklado.data.ClipRules
import com.ferlagod.teklado.settings.validPage
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files

class SecurityTest {
    @Test fun soloArchivosDentroDeLaCarpeta() {
        val d = Files.createTempDirectory("clips").toFile()
        try {
            assertEquals(File(d, "a.png"), ClipRules.safeFile(d, "a.png"))
            for (n in listOf("../a.png", "..", ".", "", "x/../../a", "sub/a.png", "../${d.name}x/a.png")) assertNull(n, ClipRules.safeFile(d, n))
        } finally { d.deleteRecursively() }
    }

    @Test fun tiposDeImagen() {
        assertEquals(listOf("png", "jpg", "jpg", "webp", "gif", "png"), listOf("image/png", "image/jpeg", "image/jpg", "image/webp", "image/gif", "IMAGE/PNG; q=1").map(ClipRules::extension))
        for (m in listOf("image/svg+xml", "image/../../x", "image/*", "text/html", "", null)) assertNull("$m", ClipRules.extension(m))
        assertEquals("image/jpeg", ClipRules.mime("jpg")); assertNull(ClipRules.mime("svg"))
    }

    @Test fun copiaLimitada() {
        val o = ByteArrayOutputStream()
        assertTrue(ClipRules.copy(ByteArrayInputStream(ByteArray(100)), o, 100)); assertEquals(100, o.size())
        assertFalse(ClipRules.copy(ByteArrayInputStream(ByteArray(101)), ByteArrayOutputStream(), 100)); assertFalse(ClipRules.copy(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), 100))
        // Un origen sin fin se corta.
        val endless = object : InputStream() { override fun read() = 1; override fun read(b: ByteArray, a: Int, n: Int) = n }
        val e = ByteArrayOutputStream(); assertFalse(ClipRules.copy(endless, e, 50_000)); assertTrue(e.size() <= 50_000)
    }

    @Test fun codigosDeUnSoloUso() {
        for ((t, c) in listOf("123456" to "123456", " 4821 " to "4821", "123-456" to "123456", "Tu código de verificación es 90210." to "90210", "G-551234 is your Google verification code" to null, "Your code: 123 456" to "123456")) if (c != null) assertEquals(t, c, ClipRules.otp(t))
        for (t in listOf("hola", "123", "123456789", "Quedamos en 2027 a las 18:30", "Calle Mayor 1234, Madrid", "+34 600 123 456", "3.1416")) assertNull(t, ClipRules.otp(t))
    }

    @Test fun secretos() {
        for (t in listOf("Tr0ub4dor&3", "aB3\$kLm9Qz", "4111 1111 1111 1111", "ghp_A1b2C3d4E5f6")) assertTrue(t, ClipRules.secret(t))
        for (t in listOf("hola", "Nos vemos mañana a las 8", "https://Example.com/Ruta1?x=2", "Ana.Perez1@example.com", "www.Sitio1.com/A-b", "internacionalización", "docs/Notas_2027.md")) assertFalse(t, ClipRules.secret(t))
    }

    @Test fun paginasDeAjustes() {
        for (p in listOf("langs", "typing", "theme", "layout", "feel", "toolbar", "dict", "mic", "privacy", "about")) assertEquals(p, validPage(p))
        for (p in listOf("otra", "", "../langs", "LANGS", null)) assertNull(validPage(p))
    }

    private val data = Backup.Data(mapOf("glide" to false, "heightPct" to 110, "theme" to "aurora", "recentEmoji" to "😀", "floatX" to 3), mapOf(";dir" to "Calle {fecha}\n\"1\""), listOf(Backup.Word("Teklado", 4), Backup.Word("col·legi", 2)), listOf("perro"))

    @Test fun copiaLocalIdaYVuelta() {
        val s = Backup.encode(data); assertFalse("recentEmoji" in s); assertFalse("floatX" in s)
        val d = Backup.decode(s)
        assertEquals(mapOf("glide" to false, "heightPct" to 110, "theme" to "aurora"), d.prefs); assertEquals(data.shortcuts, d.shortcuts); assertEquals(data.words, d.words); assertEquals(data.blocked, d.blocked)
    }

    @Test fun copiaLocalRechazaLoRaro() {
        val ok = Backup.encode(data)
        val bad = mapOf(
            "vacío" to "", "no es json" to "hola", "lista" to "[]", "otra app" to ok.replace("teklado\"", "otra\""), "versión" to ok.replace("\"version\": 1", "\"version\": 99"), "tipo" to ok.replace("110", "\"110\""), "fuera de rango" to ok.replace("110", "99999"),
            "tema" to ok.replace("aurora", "../../x"), "cuenta" to ok.replace("\"n\": 4", "\"n\": -4"), "palabra" to ok.replace("Teklado\"", "a b<c>\""), "sin campos" to "{\"app\":\"teklado\",\"version\":1}", "anidado" to "{\"app\":" + "[".repeat(200_000), "enorme" to " ".repeat(Backup.MAX_BYTES + 1))
        for ((n, s) in bad) { assertNotEquals(n, ok, s); assertThrows(n, Backup.Invalid::class.java) { Backup.decode(s) } }
        assertEquals(emptyMap<String, Any>(), Backup.decode(ok.replace("\"glide\"", "\"desconocido\"").replace("\"heightPct\"", "\"x\"").replace("\"theme\"", "\"y\"")).prefs)
    }
}
