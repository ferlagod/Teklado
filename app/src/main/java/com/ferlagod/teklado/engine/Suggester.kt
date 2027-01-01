// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.engine

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Una pulsación: el carácter elegido y dónde cayó el dedo, en anchos de tecla. x < 0 = sin coordenadas. */
data class Tap(val c: Char, val x: Float = -1f, val y: Float = -1f)

data class Suggestion(val text: String, val score: Float, val exact: Boolean = false, val lang: String = "")

data class Result(val items: List<Suggestion>, /** Índice que se aplicará al pulsar espacio, o -1. */ val auto: Int)

/** Centros de tecla, en unidades de ancho de tecla, del teclado visible. */
class KeyGeometry(val centers: Map<Char, FloatArray>) {
    fun pos(c: Char): FloatArray? = centers[c] ?: centers[fold(c)]
    /** Letra base, salvo que tenga tecla propia (ñ, å, ч…). */
    fun base(c: Char): Char = if (c in centers) c else fold(c)
}

/** Lo aprendido del usuario, en memoria. La persistencia la lleva data/Store. */
interface UserWords {
    fun count(word: String): Int
    fun withPrefix(prefix: String): List<Pair<String, Int>>
    fun followers(prev: String): Map<String, Int>
    fun isBlocked(word: String): Boolean
}

/** Sin nada aprendido: pantalla bloqueada o corrector en incógnito. */
object NoWords : UserWords {
    override fun count(word: String) = 0
    override fun withPrefix(prefix: String) = emptyList<Pair<String, Int>>()
    override fun followers(prev: String) = emptyMap<String, Int>()
    override fun isBlocked(word: String) = false
}

/** Con [fixed] usa siempre ese idioma para las mayúsculas, sin depender del que tenga activo el teclado. */
class Suggester(words: UserWords, private val fixed: Locale? = null) {
    @Volatile var user: UserWords = words
    private fun String.low() = lowercase(fixed ?: Typing.locale)
    @Volatile var dictionaries: List<Dictionary> = emptyList()
    /** Peso de cada idioma; se adapta a lo que se va escribiendo. */
    private val weight = ConcurrentHashMap<String, Float>()

    fun isKnown(word: String): Boolean {
        val ds = dictionaries
        return word.isNotEmpty() && (user.count(word) > 1 || ds.any { it.find(word) > 0 || it.isCompound(word) } || elision(word)?.let { i -> ds.any { d -> d.elides && d.find(word.substring(i)) > 0 } } == true)
    }

    /** Artículos, preposiciones y otras palabras que están en casi cualquier frase. */
    fun isVeryCommon(word: String) = dictionaries.any { d -> d.find(word).let { it > 0 && d.logP(it) > -6.7f } }

    /** Letras que continúan alguna palabra conocida tras [prefix], con las tildes reducidas a su tecla. */
    fun nextChars(prefix: String): Set<Char> = buildSet {
        for (d in dictionaries) { val n = d.prefix(prefix); if (n > 0) for (c in d.first[n] until d.first[n + 1]) if (d.bestLogP(c) > -15f) { add(d.chars[c]); add(fold(d.chars[c])) } }
    }

    /** Dónde empieza la palabra tras un artículo apostrofado (l'|acqua), o null. */
    private fun elision(w: String): Int? = if (dictionaries.none { it.elides }) null else w.lastIndexOfAny(charArrayOf('\'', '’')).let { if (it in 1..6 && it < w.length - 1) it + 1 else null }

    /** Ajusta la confianza en cada idioma con la última palabra confirmada. */
    fun observe(word: String) {
        val dictionaries = dictionaries; if (dictionaries.size < 2) return
        val hits = dictionaries.map { d -> d.find(word).let { if (it > 0) max(d.logP(it), -14f) else -16f } }
        val top = hits.max()
        dictionaries.forEachIndexed { i, d ->
            val w = weight[d.lang] ?: 0f
            weight[d.lang] = (w * 0.7f + max(hits[i] - top, -5f) * 0.45f).coerceIn(-6f, 0f)
        }
        val m = dictionaries.maxOf { weight[it.lang] ?: 0f }
        dictionaries.forEach { weight[it.lang] = (weight[it.lang] ?: 0f) - m }
    }

    fun resetLanguages() = weight.clear()

    private fun lw(d: Dictionary) = weight[d.lang] ?: 0f

    /** ln P de la palabra en contexto: interpola bigrama, unigrama y uso personal. */
    private fun lm(d: Dictionary, n: Int, prevNode: Int, uses: Int, follow: Int): Float {
        val uni = exp(d.logP(n))
        val bi = d.bigram(prevNode, n)?.let { exp(it) } ?: 0f
        var p = 0.45f * uni + 0.55f * bi
        if (uses > 0) p += min(uses, 30) * 2e-4f
        if (follow > 0) p += 0.06f * min(follow, 8)
        return ln(max(p, 1e-12f)) + lw(d)
    }

    private fun prevNode(d: Dictionary, prev: String?) = if (prev == null) 0 else d.find(prev)

    fun suggest(taps: List<Tap>, prev: String?, geo: KeyGeometry, limit: Int = 3): Result {
        if (taps.isEmpty()) return Result(predict(prev, limit), -1)
        val dictionaries = dictionaries; if (dictionaries.isEmpty()) return Result(listOf(Suggestion(String(CharArray(taps.size) { taps[it].c }), -99f, true)), -1)
        val typed = String(CharArray(taps.size) { taps[it].c })
        elision(typed)?.let { i ->
            if (dictionaries.none { it.find(typed) > 0 }) {
                val r = suggest(taps.drop(i), null, geo, limit); val head = typed.substring(0, i)
                return Result(r.items.map { it.copy(text = head + it.text) }, r.auto)
            }
        }
        val low = typed.low()
        val follow = prev?.let { user.followers(it.low()) } ?: emptyMap()
        val out = HashMap<String, Suggestion>()
        fun put(s: String, score: Float, exact: Boolean, lang: String) {
            if (user.isBlocked(s.low())) return
            val k = s.low(); val o = out[k]
            if (o == null || o.score < score) out[k] = Suggestion(s, score, exact || o?.exact == true, lang)
        }
        for (d in dictionaries) {
            val pn = prevNode(d, prev)
            for (h in search(d, taps, geo)) {
                val w = d.word(h.node); val k = w.low()
                val s = h.cost + lm(d, h.node, pn, user.count(k), follow[k] ?: 0)
                put(w, s, k == low, d.lang)
            }
        }
        for ((w, c) in user.withPrefix(low)) {
            val extra = w.length - low.length
            put(w, ln(min(c, 30) * 3e-4f + 0.05f * (follow[w.low()] ?: 0)) - extra * 0.35f - if (extra > 0) 1f else 0f, extra == 0, "")
        }
        val ranked = out.values.sortedByDescending { it.score }
        val typedHit = out[low]
        val top = ranked.firstOrNull()
        // Lo que se ha escrito va siempre primero; el centro es la mejor propuesta.
        val items = ArrayList<Suggestion>()
        items += typedHit?.copy(text = typed, exact = true) ?: Suggestion(typed, -99f, true)
        ranked.filter { it.text.low() != low || (it.text != typed && low == typed && it.text != low) }
            .take(limit - 1).forEach { items += it }
        var auto = -1
        if (top != null && items.size > 1 && typed.length > 1 || (typed == "i" && dictionaries.size == 1)) {
            val cand = items.getOrNull(1)
            if (cand != null) {
                val sameLetters = cand.text.length == typed.length && cand.text.low().map(geo::base) == low.map(geo::base)
                val longer = cand.text.length > typed.length + 1
                auto = when {
                    typedHit == null && isKnown(low) -> -1
                    longer -> -1
                    // Largas y desconocidas: en alemán o finés casi siempre son compuestos válidos.
                    typedHit == null && typed.length > 10 && dictionaries[0].compounds && !sameLetters -> -1
                    typedHit == null -> if (cand.score > -15.5f - typed.length * 0.55f) 1 else -1
                    user.count(low) > 1 -> -1
                    sameLetters && cand.score > typedHit.score + 1.6f -> 1
                    // Una palabra válida solo se cambia por otra si es rarísima.
                    typedHit.score < -16f && cand.score > typedHit.score + 8f && typed.length > 2 -> 1
                    else -> -1
                }
            }
        }
        return Result(items, auto)
    }

    fun predict(prev: String?, limit: Int = 3): List<Suggestion> {
        val out = HashMap<String, Float>()
        for (d in dictionaries) {
            val pn = prevNode(d, prev)
            for ((n, lp) in d.followers(pn)) if (d.suggestable(n)) {
                val w = d.word(n); if (!user.isBlocked(w.low())) out.merge(w, lp + lw(d), ::max)
            }
        }
        user.followers(prev?.low() ?: START).forEach { (w, c) ->
            if (!user.isBlocked(w.low())) out.merge(w, ln(min(0.9f, 0.06f * c)), ::max)
        }
        return out.entries.sortedByDescending { it.value }.distinctBy { it.key.low() }
            .take(limit).map { Suggestion(it.key, it.value) }
    }

    private class Hyp(val node: Int, val i: Int, val cost: Float, val edits: Int, val last: Char)
    private class Hit(val node: Int, val cost: Float)

    /** Búsqueda en haz por el trie, letra a letra, con errores de puntería, omisiones, repeticiones y trasposiciones. */
    private fun search(d: Dictionary, taps: List<Tap>, geo: KeyGeometry): List<Hit> {
        val n = taps.size
        val maxEdits = if (n <= 2) 0 else if (n <= 5) 1 else 2
        val beams = Array(n + 2) { ArrayList<Hyp>() }
        beams[0] += Hyp(0, 0, 0f, 0, ' ')
        for (i in 0 until n) {
            val cur = beams[i]
            // Letras omitidas: avanzan en el trie sin consumir pulsación.
            val base = cur.size
            for (k in 0 until base) {
                val h = cur[k]; if (h.edits >= maxEdits || i == 0) continue
                for (c in d.first[h.node] until d.first[h.node + 1]) {
                    val pen = if (d.chars[c] == '\'') -1.2f else if (d.chars[c] == h.last) -3.2f else -4.6f
                    cur += Hyp(c, i, h.cost + pen, h.edits + if (d.chars[c] == '\'') 0 else 1, d.chars[c])
                }
            }
            prune(d, cur)
            val t = taps[i].c.low(fixed ?: Typing.locale)
            for (h in cur) {
                for (c in d.first[h.node] until d.first[h.node + 1]) {
                    val s = spatial(taps[i], t, d.chars[c], geo, maxEdits > 0 || n == 2) ?: continue
                    beams[i + 1] += Hyp(c, i + 1, h.cost + s, h.edits + if (s < -3f) 1 else 0, d.chars[c])
                }
                if (h.edits < maxEdits && i > 0) {
                    beams[i + 1] += Hyp(h.node, i + 1, h.cost - if (t == h.last) 3f else 5f, h.edits + 1, h.last)
                    if (i + 1 < n) {
                        val a = d.child(h.node, taps[i + 1].c.low(fixed ?: Typing.locale))
                        val b = if (a >= 0) d.child(a, t) else -1
                        if (b >= 0) beams[i + 2] += Hyp(b, i + 2, h.cost - 3.8f, h.edits + 1, t)
                    }
                }
            }
        }
        val end = beams[n]; prune(d, end)
        val hits = HashMap<Int, Float>()
        for (h in end) if (h.edits <= maxEdits) {
            if (d.suggestable(h.node)) hits.merge(h.node, h.cost, ::max)
            complete(d, h, n, hits)
        }
        return hits.entries.sortedByDescending { it.value + d.logP(it.key) }.take(40).map { Hit(it.key, it.value) }
    }

    private fun prune(d: Dictionary, l: ArrayList<Hyp>) {
        if (l.size <= BEAM) return
        l.sortByDescending { it.cost + d.bestLogP(it.node) * 0.6f }
        l.subList(BEAM, l.size).clear()
    }

    /** Amplía un prefijo hacia las palabras más frecuentes que cuelgan de él. */
    private fun complete(d: Dictionary, h: Hyp, typed: Int, hits: HashMap<Int, Float>) {
        val q = java.util.PriorityQueue<Pair<Int, Int>>(16) { a, b ->
            (d.best[b.first].toInt() and 255) - (d.best[a.first].toInt() and 255)
        }
        q += h.node to 0
        var found = 0; var steps = 0
        while (q.isNotEmpty() && found < 4 && steps++ < 120) {
            val (node, depth) = q.poll()!!
            if (depth > 0 && d.suggestable(node)) {
                hits.merge(node, h.cost - 1.2f - depth * (if (typed < 3) 0.45f else 0.25f), ::max); found++
            }
            if (depth < 14) for (c in d.first[node] until d.first[node + 1]) if (d.best[c].toInt() != 0) q += c to depth + 1
        }
    }

    private fun spatial(tap: Tap, t: Char, c: Char, geo: KeyGeometry, neighbours: Boolean): Float? {
        if (c == t) return 0f
        if (fold(c) == fold(t)) return if (t != fold(t)) -1.2f else if (c in geo.centers) -1f else -0.35f
        if (!neighbours) return null
        val k = geo.pos(c) ?: return null
        val own = geo.pos(t) ?: return null
        val x = if (tap.x >= 0) tap.x else own[0]; val y = if (tap.x >= 0) tap.y else own[1]
        val dist = hypot(x - k[0], (y - k[1]) * 0.8f)
        if (dist > 1.55f) return null
        val self = hypot(x - own[0], (y - own[1]) * 0.8f)
        return min(-1f, -(dist * dist - self * self) * 2.6f - 1.1f)
    }

    companion object { private const val BEAM = 70; const val START = "^" }
}
