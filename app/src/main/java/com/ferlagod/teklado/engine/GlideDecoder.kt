// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.engine

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Escritura deslizando. Compara el trazo con el recorrido ideal de cada palabra candidata
 * (posición y forma, al estilo SHARK2) y pondera con la frecuencia y el contexto.
 */
class GlideDecoder(@Volatile var user: UserWords) {
    private class Entry(val d: Dictionary, val node: Int, val path: String)
    private class Index(val d: Dictionary, val letters: Set<Char>) { val buckets = HashMap<Int, ArrayList<Entry>>() }
    @Volatile private var indexes: List<Index> = emptyList()
    /** Índices recientes: alternar entre idiomas no obliga a rehacerlos. Solo se toca desde [build]. */
    private val cache = LinkedHashMap<Pair<String, Set<Char>>, Index>(8, .75f, true)

    /** Agrupa las palabras por primera y última letra. Costoso: fuera del hilo principal. */
    @Synchronized fun build(dicts: List<Dictionary>, letters: Set<Char>) {
        indexes = dicts.map { d ->
            cache[d.lang to letters]?.takeIf { it.d === d } ?: Index(d, letters).also { ix ->
                for (n in 1 until d.chars.size) {
                    if (!d.suggestable(n) || d.logP(n) < MIN_LOGP) continue
                    val p = path(d.lower(n), letters) ?: continue; if (p.length < 2) continue
                    ix.buckets.getOrPut(key(p.first(), p.last())) { ArrayList() } += Entry(d, n, p)
                }
                cache[d.lang to letters] = ix
            }
        }
        val it = cache.entries.iterator(); while (cache.size > CACHE && it.hasNext()) if (it.next().value !in indexes) it.remove()
    }

    private fun key(a: Char, b: Char) = (a.code shl 16) or b.code

    /** Teclas por las que pasa la palabra, o null si alguna letra no está en el teclado. */
    private fun path(w: String, letters: Set<Char>): String? {
        val sb = StringBuilder()
        for (c in w) { if (!c.isLetter()) continue; val f = if (c in letters) c else fold(c); if (f !in letters) return null; if (sb.isEmpty() || sb.last() != f) sb.append(f) }
        return sb.toString()
    }

    fun decode(xs: FloatArray, ys: FloatArray, prev: String?, geo: KeyGeometry, limit: Int = 4): List<Suggestion> {
        if (xs.size < 2) return emptyList()
        val g = resample(xs, ys); val gLen = length(xs, ys)
        val gs = normalize(g)
        fun near(x: Float, y: Float) = geo.centers.entries.filter { it.key.isLetter() }
            .map { it.key to hypot(it.value[0] - x, it.value[1] - y) }.sortedBy { it.second }
            .filterIndexed { i, p -> i == 0 || (i < 4 && p.second < 1.25f) }.map { it.first }
        val starts = near(xs.first(), ys.first()); val ends = near(xs.last(), ys.last())
        val follow = prev?.let { user.followers(it.low()) } ?: emptyMap()
        val out = HashMap<String, Suggestion>()
        for (ix in indexes) for (a in starts) for (b in ends) for (e in ix.buckets[key(a, b)] ?: continue) {
            val kx = FloatArray(e.path.length); val ky = FloatArray(e.path.length)
            var ok = true
            for (i in e.path.indices) { val c = geo.pos(e.path[i]); if (c == null) { ok = false; break }; kx[i] = c[0]; ky[i] = c[1] }
            if (!ok) continue
            val len = length(kx, ky)
            if (abs(len - gLen) > 1.3f + 0.35f * max(len, gLen)) continue
            val t = resample(kx, ky)
            var loc = 0f
            for (i in 0 until N) loc += hypot(t[i * 2] - g[i * 2], t[i * 2 + 1] - g[i * 2 + 1])
            loc /= N
            if (loc > 1.1f) continue
            val ts = normalize(t); var shape = 0f
            for (i in 0 until N) shape += hypot(ts[i * 2] - gs[i * 2], ts[i * 2 + 1] - gs[i * 2 + 1])
            shape /= N
            val word = e.d.word(e.node); val k = word.low()
            if (user.isBlocked(k)) continue
            val lang = e.d.logP(e.node) * 0.55f +
                (e.d.bigram(if (prev == null) 0 else e.d.find(prev), e.node)?.let { (it + 9f) * 0.35f } ?: 0f) +
                min(user.count(k), 10) * 0.15f + min(follow[k] ?: 0, 5) * 0.5f
            val s = -(loc * loc * 14f) - loc * 3f - shape * 14f + lang
            val o = out[k]; if (o == null || o.score < s) out[k] = Suggestion(word, s, lang = ix.d.lang)
        }
        return out.values.sortedByDescending { it.score }.take(limit)
    }

    private fun length(x: FloatArray, y: FloatArray): Float {
        var s = 0f; for (i in 1 until x.size) s += hypot(x[i] - x[i - 1], y[i] - y[i - 1]); return s
    }

    private fun resample(x: FloatArray, y: FloatArray): FloatArray {
        val total = length(x, y); val step = total / (N - 1); val r = FloatArray(N * 2)
        var seg = 0; var done = 0f
        for (k in 0 until N) {
            val target = step * k
            while (seg < x.size - 2) {
                val l = hypot(x[seg + 1] - x[seg], y[seg + 1] - y[seg])
                if (done + l >= target) break
                done += l; seg++
            }
            val l = hypot(x[seg + 1] - x[seg], y[seg + 1] - y[seg])
            val t = if (l < 1e-6f) 0f else ((target - done) / l).coerceIn(0f, 1f)
            r[k * 2] = x[seg] + (x[seg + 1] - x[seg]) * t; r[k * 2 + 1] = y[seg] + (y[seg + 1] - y[seg]) * t
        }
        return r
    }

    private fun normalize(p: FloatArray): FloatArray {
        var cx = 0f; var cy = 0f; var x0 = 1e9f; var x1 = -1e9f; var y0 = 1e9f; var y1 = -1e9f
        for (i in 0 until N) {
            val x = p[i * 2]; val y = p[i * 2 + 1]; cx += x; cy += y
            x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
        }
        cx /= N; cy /= N; val s = max(max(x1 - x0, y1 - y0), 1f)
        return FloatArray(N * 2) { if (it % 2 == 0) (p[it] - cx) / s else (p[it] - cy) / s }
    }

    companion object { private const val CACHE = 4; private const val N = 40; private const val MIN_LOGP = -19f }
}
