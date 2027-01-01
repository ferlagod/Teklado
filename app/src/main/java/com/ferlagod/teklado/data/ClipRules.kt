// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.data

import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Qué se admite en el portapapeles y qué no debe quedar guardado. Sin dependencias de Android para poder probarlo. */
object ClipRules {
    const val MAX_IMAGE = 10L * 1024 * 1024
    private val TYPES = mapOf("image/png" to "png", "image/jpeg" to "jpg", "image/jpg" to "jpg", "image/webp" to "webp", "image/gif" to "gif")

    /** Extensión para un tipo admitido, o null. Nunca se deriva del texto recibido. */
    fun extension(mime: String?): String? = TYPES[mime?.lowercase()?.substringBefore(';')?.trim()]
    fun mime(ext: String): String? = TYPES.entries.firstOrNull { it.value == ext }?.key

    /** El archivo solo si cae directamente dentro de [dir]. */
    fun safeFile(dir: File, name: String): File? {
        if (name.isBlank()) return null
        val f = File(dir, name)
        return f.takeIf { runCatching { it.canonicalFile.parentFile == dir.canonicalFile }.getOrDefault(false) }
    }

    /** Copia como mucho [max] bytes. Devuelve false si el origen está vacío o se pasa. */
    fun copy(a: InputStream, b: OutputStream, max: Long = MAX_IMAGE): Boolean {
        val buf = ByteArray(16 * 1024); var n = 0L
        while (true) { val r = a.read(buf); if (r < 0) break; n += r; if (n > max) return false; b.write(buf, 0, r) }
        return n > 0
    }

    private val KEYWORD = Regex("(?iu)(c[oó]dig|codi\\b|code\\b|\\botp\\b|\\bpin\\b|2fa|verific|verifik|contrase|passcode|kod\\b|clave)")
    private val DIGITS = Regex("(?<![\\d.,/:-])(\\d{3}[ -]\\d{3}|\\d{4,8})(?![\\d/:-]|[.,]\\d)")

    /** Código de un solo uso: 4–8 cifras solas, o dentro de un mensaje que habla de códigos. */
    fun otp(text: String): String? {
        val t = text.trim(); if (t.length > 400) return null
        val m = DIGITS.findAll(t).toList()
        val code = if (m.size == 1 && m[0].value == t) m[0] else if (KEYWORD.containsMatchIn(t)) m.firstOrNull() else null
        return code?.value?.filter(Char::isDigit)
    }

    /** Parece una contraseña, una clave o una tarjeta: no debe quedar en el historial. */
    fun secret(text: String): Boolean {
        val t = text.trim()
        val d = t.filter { it != ' ' && it != '-' }
        if (d.length in 13..19 && d.all { it in '0'..'9' } && luhn(d)) return true
        if (t.length !in 8..128 || t.any(Char::isWhitespace) || "://" in t || t.startsWith("www.") || '/' in t && '.' in t || Regex("[^@]+@[^@]+\\.\\p{L}{2,}").matches(t)) return false
        val kinds = listOf(t.any(Char::isLowerCase), t.any(Char::isUpperCase), t.any(Char::isDigit), t.any { !it.isLetterOrDigit() }).count { it }
        return kinds >= 3
    }

    private fun luhn(d: String): Boolean {
        var s = 0
        d.reversed().forEachIndexed { i, c -> var n = c - '0'; if (i % 2 == 1) { n *= 2; if (n > 9) n -= 9 }; s += n }
        return s % 10 == 0
    }
}
