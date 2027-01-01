// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.engine

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer

/** Trie estático de un idioma más sus bigramas. Formato descrito en tools/build_dicts.py. */
class Dictionary(val lang: String, input: InputStream) {
    private val spec = Languages.of(lang)
    val compounds get() = spec.compounds
    val elides get() = spec.elides
    val chars: CharArray
    val first: IntArray
    val freq: ByteArray
    private val flags: ByteArray
    private val parent: IntArray
    /** Mayor frecuencia en el subárbol de cada nodo: guía la búsqueda de palabras a medio escribir. */
    val best: ByteArray
    private val forms = HashMap<Int, String>()
    private val biPrev: IntArray
    private val biOff: IntArray
    private val biNext: IntArray
    private val biCost: ByteArray

    init {
        val bytes = input.use { it.readBytes() }
        val b = ByteBuffer.wrap(bytes)
        require(b.int == 0x544B4431) { "Diccionario no válido" }
        val n = b.int; val bp = b.int; val bm = b.int; val nf = b.int
        chars = CharArray(n).also { b.asCharBuffer().get(it); b.position(b.position() + n * 2) }
        fun ints(c: Int) = IntArray(c).also { b.asIntBuffer().get(it); b.position(b.position() + c * 4) }
        first = ints(n + 1)
        freq = ByteArray(n).also { b.get(it) }
        flags = ByteArray(n).also { b.get(it) }
        biPrev = ints(bp); biOff = ints(bp + 1); biNext = ints(bm)
        biCost = ByteArray(bm).also { b.get(it) }
        val d = DataInputStream(bytes.inputStream(b.position(), bytes.size - b.position()))
        repeat(nf) { forms[d.readInt()] = d.readUTF() }
        parent = IntArray(n)
        for (i in 0 until n) for (c in first[i] until first[i + 1]) parent[c] = i
        best = ByteArray(n)
        for (i in n - 1 downTo 1) {
            if (flags[i].toInt() and OFFENSIVE == 0 && f(i) > (best[i].toInt() and 255)) best[i] = freq[i]
            val p = parent[i]
            if ((best[i].toInt() and 255) > (best[p].toInt() and 255)) best[p] = best[i]
        }
    }

    private fun f(n: Int) = freq[n].toInt() and 255
    fun isWord(n: Int) = freq[n].toInt() != 0
    fun suggestable(n: Int) = isWord(n) && flags[n].toInt() and OFFENSIVE == 0
    fun logP(n: Int) = (f(n) - 255) * K
    fun bestLogP(n: Int) = ((best[n].toInt() and 255) - 255) * K

    fun child(n: Int, c: Char): Int {
        var lo = first[n]; var hi = first[n + 1] - 1
        while (lo <= hi) {
            val m = (lo + hi) ushr 1
            if (chars[m] < c) lo = m + 1 else if (chars[m] > c) hi = m - 1 else return m
        }
        return -1
    }

    fun find(word: String): Int = prefix(word).let { if (it > 0 && isWord(it)) it else -1 }

    /** Nodo al que lleva [p], sea o no una palabra completa; -1 si ninguna empieza así. */
    fun prefix(p: String): Int {
        var n = 0
        for (c in p) { n = child(n, if (c == '’') '\'' else c.low(spec.locale)); if (n < 0) return -1 }
        return n
    }

    /** Palabra unida a partir de dos conocidas (Haustür, työpaikka). */
    fun isCompound(word: String): Boolean {
        if (!compounds || word.length < 7) return false
        for (i in 3..word.length - 3) { val a = find(word.substring(0, i)); if (a > 0 && f(a) > 70) { val b = find(word.substring(i)); if (b > 0 && f(b) > 70) return true } }
        return false
    }

    fun lower(n: Int): String {
        val sb = StringBuilder(); var i = n
        while (i > 0) { sb.append(chars[i]); i = parent[i] }
        return sb.reverse().toString()
    }

    fun word(n: Int): String {
        val fl = flags[n].toInt()
        if (fl and FORM != 0) return forms.getValue(n)
        val s = lower(n)
        return if (fl and CAP != 0) s.capFirst(spec.locale) else s
    }

    private fun slot(prev: Int) = if (prev < 0) -1 else biPrev.binarySearch(prev)

    /** ln P(next | prev) según el corpus, o null si no se ha visto. prev = 0 es inicio de frase. */
    fun bigram(prev: Int, next: Int): Float? {
        val s = slot(prev); if (s < 0) return null
        for (i in biOff[s] until biOff[s + 1]) if (biNext[i] == next) return -(biCost[i].toInt() and 255) / 16f
        return null
    }

    fun followers(prev: Int): List<Pair<Int, Float>> {
        val s = slot(prev); if (s < 0) return emptyList()
        return (biOff[s] until biOff[s + 1]).map { biNext[it] to -(biCost[it].toInt() and 255) / 16f }
    }

    companion object {
        private const val CAP = 1
        private const val OFFENSIVE = 2
        private const val FORM = 4
        const val K = 0.09f
    }
}
