// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.content.Context
import com.ferlagod.teklado.data.Prefs
import com.ferlagod.teklado.data.Store
import com.ferlagod.teklado.engine.Dictionary
import com.ferlagod.teklado.engine.GlideDecoder
import com.ferlagod.teklado.engine.Handwriting
import com.ferlagod.teklado.engine.Languages
import com.ferlagod.teklado.engine.Suggester
import com.ferlagod.teklado.engine.Typing
import java.util.concurrent.Executors

/** Motores compartidos por el teclado y el corrector. */
class Engine private constructor(private val app: Context) {
    val store = Store.get(app)
    val suggester = Suggester(store)
    val glide = GlideDecoder(store)
    val hand by lazy { Handwriting(app.assets.open("hand/model.bin")) }
    /** Cola rápida: sugerencias y trazos. Nada que tarde debe pasar por aquí. */
    val exec = Executors.newSingleThreadExecutor()
    /** Cola lenta: índices para deslizar y modelos. */
    val heavy = Executors.newSingleThreadExecutor()
    /** El corrector del sistema tiene la suya, para no frenar al teclado ni esperar por él. */
    val spell = Executors.newSingleThreadExecutor()
    private val loaded = LinkedHashMap<String, Dictionary>(8, .75f, true)
    private var current: List<String> = emptyList()

    /** Diccionario de un idioma. Se conservan los cuatro últimos usados. */
    fun dict(l: String): Dictionary = synchronized(loaded) {
        loaded.getOrPut(l) { Dictionary(l, app.assets.open("dict/$l.bin")) }.also { val i = loaded.keys.iterator(); while (loaded.size > MAX && i.hasNext()) { if (i.next() != l) i.remove() } }
    }

    fun configure(p: Prefs, active: String, ready: () -> Unit = {}) {
        val langs = langs(p, active); val spec = Languages.of(active); Typing.locale = spec.locale
        exec.execute {
            if (langs != current) {
                val d = langs.map(::dict)
                suggester.dictionaries = d; suggester.resetLanguages(); current = langs
                heavy.execute { glide.build(d, spec.letters) }
            }
            ready()
        }
    }

    companion object {
        // Más de cuatro diccionarios a la vez gastan memoria y se estorban entre sí.
        private const val MAX = 4
        fun langs(p: Prefs, active: String) = if (p.multilingual && active in p.languages) (listOf(active) + (p.languages - active)).take(MAX) else listOf(active)
        @Volatile private var inst: Engine? = null
        fun get(c: Context) = inst ?: synchronized(this) { inst ?: Engine(c.applicationContext).also { inst = it } }
    }
}
