// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.engine

import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Un trazo: coordenadas x0,y0,x1,y1… */
class Stroke(val p: FloatArray) {
    val size get() = p.size / 2
    val minX get() = (0 until size).minOf { p[it * 2] }
    val maxX get() = (0 until size).maxOf { p[it * 2] }
    val minY get() = (0 until size).minOf { p[it * 2 + 1] }
    val maxY get() = (0 until size).maxOf { p[it * 2 + 1] }
}

/** Reconocedor de caracteres manuscritos. Debe calcular las mismas características que tools/train_handwriting.py. */
class Handwriting(input: InputStream) {
    private val d: Int; private val h: Int; private val c: Int
    val classes: CharArray
    private val w1: FloatArray; private val b1: FloatArray; private val w2: FloatArray; private val b2: FloatArray

    init {
        val b = ByteBuffer.wrap(input.use { it.readBytes() })
        d = b.int; h = b.int; c = b.int
        classes = CharArray(c) { b.char }
        fun fl(n: Int) = FloatArray(n).also { b.asFloatBuffer().get(it); b.position(b.position() + n * 4) }
        w1 = fl(d * h); b1 = fl(h); w2 = fl(h * c); b2 = fl(c)
    }

    /** ln P de cada clase para un grupo de trazos que forman un carácter. */
    fun classify(strokes: List<Stroke>): FloatArray {
        val x = features(strokes); val a = b1.copyOf()
        for (i in 0 until d) { val v = x[i]; if (v != 0f) for (j in 0 until h) a[j] += v * w1[i * h + j] }
        val z = b2.copyOf()
        for (j in 0 until h) if (a[j] > 0) for (k in 0 until c) z[k] += a[j] * w2[j * c + k]
        val m = z.max(); var s = 0f; for (v in z) s += exp(v - m)
        val l = m + kotlin.math.ln(s)
        return FloatArray(c) { z[it] - l }
    }

    private fun features(src: List<Stroke>): FloatArray {
        var x0 = 1e9f; var x1 = -1e9f; var y0 = 1e9f; var y1 = -1e9f
        for (s in src) for (i in 0 until s.size) {
            x0 = min(x0, s.p[i * 2]); x1 = max(x1, s.p[i * 2]); y0 = min(y0, s.p[i * 2 + 1]); y1 = max(y1, s.p[i * 2 + 1])
        }
        val sc = max(max(x1 - x0, y1 - y0), 1e-3f); val cx = (x0 + x1) / 2; val cy = (y0 + y1) / 2
        val st = src.map { s -> FloatArray(s.p.size) { (s.p[it] - if (it % 2 == 0) cx else cy) / sc } }
        fun seg(p: FloatArray, j: Int) = hypot(p[j * 2 + 2] - p[j * 2], p[j * 2 + 3] - p[j * 2 + 1])
        val lens = st.map { p -> var l = 0f; for (j in 0 until p.size / 2 - 1) l += seg(p, j); l }
        val tot = max(lens.sum(), 1e-6f)
        val f = FloatArray(d); var k = 0; var acc = 0f
        for ((i, p) in st.withIndex()) {
            val last = i == st.size - 1; val end = acc + lens[i]; val n = p.size / 2
            while (k < NP && (tot * k / (NP - 1) <= end + 1e-6f || last)) {
                val t = (tot * k / (NP - 1) - acc).coerceIn(0f, lens[i])
                var j = 0; var done = 0f
                while (j < n - 2 && done + seg(p, j) < t) { done += seg(p, j); j++ }
                if (n < 2) { f[k * 3] = p[0]; f[k * 3 + 1] = p[1] } else {
                    val l = seg(p, j); val u = if (l < 1e-9f) 0f else ((t - done) / l).coerceIn(0f, 1f)
                    f[k * 3] = p[j * 2] + (p[j * 2 + 2] - p[j * 2]) * u
                    f[k * 3 + 1] = p[j * 2 + 1] + (p[j * 2 + 3] - p[j * 2 + 1]) * u
                }
                f[k * 3 + 2] = (i % 2).toFloat(); k++
            }
            acc = end
            for (j in 0 until n - 1) {
                val l = seg(p, j); if (l < 1e-9f) continue
                var ang = atan2(p[j * 2 + 3] - p[j * 2 + 1], p[j * 2 + 2] - p[j * 2]) % PI.toFloat()
                if (ang < 0) ang += PI.toFloat()
                val a = ang / (PI.toFloat() / 4); val o = a.toInt() % 4; val fr = a - a.toInt()
                val m = max(1, ceil(l / .04f).toInt()); val w = l / m * 4
                for (t in 0 until m) {
                    val u = (t + .5f) / m
                    val gx = (p[j * 2] + (p[j * 2 + 2] - p[j * 2]) * u + .5f) * (G - 1)
                    val gy = (p[j * 2 + 1] + (p[j * 2 + 3] - p[j * 2 + 1]) * u + .5f) * (G - 1)
                    val xi = min(max(gx.toInt(), 0), G - 2); val yi = min(max(gy.toInt(), 0), G - 2); val fx = gx - xi; val fy = gy - yi
                    fun add(y: Int, x: Int, v: Float) {
                        f[BASE + o * G * G + y * G + x] += w * v * (1 - fr)
                        f[BASE + (o + 1) % 4 * G * G + y * G + x] += w * v * fr
                    }
                    add(yi, xi, (1 - fx) * (1 - fy)); add(yi, xi + 1, fx * (1 - fy)); add(yi + 1, xi, (1 - fx) * fy); add(yi + 1, xi + 1, fx * fy)
                }
            }
        }
        for (i in BASE until BASE + 4 * G * G) f[i] = min(f[i], 1.5f)
        f[d - 3] = (x1 - x0) / sc; f[d - 2] = (y1 - y0) / sc; f[d - 1] = min(st.size, 4) / 4f
        return f
    }

    /**
     * Reconoce una línea en letra de imprenta: agrupa trazos en caracteres por programación dinámica y
     * puntúa cada lectura con [lm], que recibe solo palabras de letras (0 = habitual, -9 = desconocida).
     * [starts] dice si alguna palabra empieza así: esas lecturas no se descartan a mitad de camino.
     */
    fun recognize(strokes: List<Stroke>, starts: (String) -> Boolean = { false }, lm: (String) -> Float): List<String> {
        if (strokes.isEmpty()) return emptyList()
        val s = strokes.sortedBy { it.minX }
        val hgt = max(s.maxOf { it.maxY } - s.minOf { it.minY }, 1f)
        // Palabras: separadas por huecos anchos.
        val words = ArrayList<ArrayList<Stroke>>(); var right = -1e9f
        for (t in s) {
            if (words.isEmpty() || t.minX - right > hgt * 0.42f) words += ArrayList<Stroke>()
            words.last() += t; right = max(right, t.maxX)
        }
        val reads = words.map { readWord(it, hgt, starts, lm) }
        val first = reads.joinToString(" ") { it.first() }
        val alts = reads.last().drop(1).map { a -> (reads.dropLast(1).map { it.first() } + a).joinToString(" ") }
        return (listOf(first) + alts).distinct().take(4)
    }

    private fun readWord(s: List<Stroke>, hgt: Float, starts: (String) -> Boolean, lm: (String) -> Float): List<String> {
        val beams = Array(s.size + 1) { HashMap<String, Read>() }; beams[0][""] = Read(0f, FloatArray(0))
        for (i in s.indices) {
            val sorted = beams[i].entries.sortedByDescending { it.value.score }
            val cur = (sorted.take(BEAM) + sorted.asSequence().drop(BEAM).take(4000).filter { starts(it.key) }.take(GUIDED)).toList()
            for (n in 1..min(4, s.size - i)) {
                val grp = s.subList(i, i + n)
                // Trazos de una misma letra se solapan en horizontal.
                var gap = 0f; var r = grp[0].maxX
                for (q in grp.drop(1)) { gap = max(gap, q.minX - r); r = max(r, q.maxX) }
                if (n > 1 && gap > hgt * 0.12f) break
                var split = 0f
                if (i + n < s.size) split = min(0f, (s[i + n].minX - r) / hgt) * 9f // separar trazos solapados penaliza
                val lp = classify(grp); val top = lp.indices.filter { classes[it] != NONE }.sortedByDescending { lp[it] }.take(TOP)
                val box = floatArrayOf(grp.minOf { it.minY }, grp.maxOf { it.maxY })
                for (b in cur) { val boxes = b.value.boxes + box; for (t in top) beams[i + n].merge(b.key + classes[t], Read(b.value.score + lp[t] + split - gap / hgt * 8f - (n - 1) * 0.1f, boxes)) { x, y -> if (x.score >= y.score) x else y } }
            }
        }
        return beams[s.size].entries.map { (w, r) -> w to r.score + line(w, r.boxes) * LINE_W }.sortedByDescending { it.second }
            .let { l -> l.take(120) + l.drop(120).filter { starts(it.first) } }
            .map { (w, v) ->
                val fixed = if (w.length > 1 && w.drop(1).any { it.isLowerCase() }) w.take(1) + w.drop(1).low() else w
                fixed to v + (prior(fixed, lm) * LM_W)
            }.sortedByDescending { it.second }.map { it.first }.distinct().take(4).ifEmpty { listOf("") }
    }

    /** Las cifras sueltas dentro de una palabra («7ara», «2O27») casi siempre son una letra mal leída. */
    private fun prior(w: String, lm: (String) -> Float): Float {
        if (w.length == 1) return -5f
        val core = w.trim { !it.isLetterOrDigit() }; val sym = (w.length - core.length) * 2f
        return when {
            core.isEmpty() -> -9f
            core.all { it.isDigit() } -> -4f - sym
            core.all { it.isLetter() || it == '\'' || it == '-' } -> lm(core) - sym
            else -> -13f
        }
    }

    private class Read(val score: Float, val boxes: FloatArray)

    /**
     * Cuánto encajan las letras en un mismo renglón. Ampliadas por separado, «o» y «O» o «l» y «1» son iguales; en la palabra
     * las delata su altura. Ajusta el renglón a las letras leídas y devuelve lo que se desvían (0 = perfecto).
     */
    private fun line(w: String, b: FloatArray): Float {
        if (w.length < 2) return 0f
        var n = 0; var sm = 0f; var sy = 0f; var smm = 0f; var smy = 0f; var syy = 0f
        for (i in w.indices) { val z = ZONE[w[i]] ?: continue; for (k in 0..1) { val m = z[k]; val y = b[i * 2 + k]; n++; sm += m; sy += y; smm += m * m; smy += m * y; syy += y * y } }
        if (n < 4) return 0f
        val vm = smm - sm * sm / n; val vy = syy - sy * sy / n; val c = smy - sm * sy / n
        if (vy < 1e-3f) return 0f
        // Error relativo al alto de la palabra, pasado a la escala de las letras.
        return if (c <= 0) -MAX_OFF * w.length else max(-(1 - c * c / (vm * vy)) * vm / (2 * SPREAD * SPREAD), -MAX_OFF * w.length)
    }

    companion object {
        /** Clase «no es un carácter». */
        private const val NONE = '\u0000'
        /** Peso del renglón y del diccionario, ajustados con HandwritingTest. */
        private const val LINE_W = .6f; private const val LM_W = 3f
        private const val BEAM = 40; private const val GUIDED = 120; private const val TOP = 12; private const val SPREAD = 2.5f; private const val MAX_OFF = 5f
        /** Borde superior e inferior de cada carácter, en décimas del alto de una «x» sobre el renglón. Medianas de UJI Pen Characters v2. */
        private val ZONE = HashMap<Char, FloatArray>().apply {
            ("!-17,1 \"-18,-12 \$-19,0 %-15,-1 '-18,-12 (-17,0 )-16,1 --7,-6 .-3,-3 0-14,-1 1-15,-1 2-14,-1 3-14,-1 4-16,-1 5-14,-1 6-15,-1 7-15,-2 8-15,-1 9-15,0 :-10,-2 ;-10,3 <-12,-3 >-12,-1 ?-16,1 @-15,0 A-16,-1 B-15,0 C-14,-2 D-15,-1 E-15,-1 F-15,-1 G-15,-1 H-15,-1 I-14,-1 J-15,0 K-14,0 L-14,0 M-14,0 N-14,-1 O-13,-1 P-15,-1 Q-13,0 R-15,-1 S-14,-1 T-14,-1 U-14,-1 V-14,-1 W-14,0" +
                " X-15,0 Y-15,1 Z-15,0 a-11,-1 b-18,0 c-10,-1 d-18,-1 e-10,0 f-18,7 g-10,8 h-19,0 i-16,-1 j-16,8 k-17,0 l-18,1 m-9,0 n-9,-1 o-10,-1 p-9,6 q-9,7 r-9,-1 s-10,0 t-17,-1 u-10,-1 v-10,-1 w-9,0 x-10,0 y-10,7 z-11,-1 ¡-18,-2 ª-18,-10 º-17,-10 ¿-19,-2 Á-21,-1 É-21,-1 Í-21,-1 Ñ-18,-1 Ó-21,-2 Ú-21,-1 Ü-19,-1 á-17,-1 é-17,-1 í-17,-1 ñ-15,-1 ó-17,-1 ú-18,-1 ü-15,-1 €-15,-2").split(' ').forEach { z -> val (t, b) = z.drop(1).split(','); put(z[0], floatArrayOf(t.toFloat(), b.toFloat())) }
        }
        private const val NP = 32; private const val G = 8; private const val BASE = NP * 3
    }
}
