// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.content.Context
import android.icu.util.ULocale
import android.os.Build
import android.os.CancellationSignal
import android.view.translation.TranslationCapability
import android.view.translation.TranslationContext
import android.view.translation.TranslationManager
import android.view.translation.TranslationRequest
import android.view.translation.TranslationRequestValue
import android.view.translation.TranslationResponse
import android.view.translation.TranslationSpec
import android.view.translation.Translator
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.ferlagod.teklado.R
import java.util.concurrent.Executors

/** Traducción con el servicio en el dispositivo de Android (12 o posterior). */
class Translate(private val c: Context) {
    private val ex = Executors.newSingleThreadExecutor()
    private var tr: Translator? = null
    private var pair = ""
    private var cancel: CancellationSignal? = null
    private val main get() = ContextCompat.getMainExecutor(c)
    @RequiresApi(31) private fun spec(l: String) = TranslationSpec(ULocale(l), TranslationSpec.DATA_FORMAT_TEXT)

    /** Destinos posibles desde cada idioma. Llamar fuera del hilo principal. */
    fun pairs(): List<Pair<String, String>> {
        if (Build.VERSION.SDK_INT < 31) return emptyList()
        val m = c.getSystemService(TranslationManager::class.java) ?: return emptyList()
        return runCatching {
            m.getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)
                .filter { it.state != TranslationCapability.STATE_NOT_AVAILABLE }
                .map { it.sourceSpec.locale.language to it.targetSpec.locale.language }.distinct()
        }.getOrDefault(emptyList())
    }

    /** El idioma existe pero Android aún no lo ha descargado. */
    fun needsDownload(from: String, to: String): Boolean = Build.VERSION.SDK_INT >= 31 && runCatching {
        c.getSystemService(TranslationManager::class.java)!!.getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)
            .firstOrNull { it.sourceSpec.locale.language == from && it.targetSpec.locale.language == to }?.state.let { it != null && it != TranslationCapability.STATE_ON_DEVICE }
    }.getOrDefault(false)

    /** Pantalla de Android para descargar idiomas, si el dispositivo la ofrece. */
    fun downloads(): android.app.PendingIntent? = if (Build.VERSION.SDK_INT < 31) null else c.getSystemService(TranslationManager::class.java)?.onDeviceTranslationSettingsActivityIntent

    fun run(text: String, from: String, to: String, done: (String?, String?) -> Unit) {
        fun fail(m: String) = main.execute { done(null, m) }
        if (Build.VERSION.SDK_INT < 31) return fail(c.getString(R.string.tr_old))
        ex.execute {
            try {
                cancel?.cancel()
                val key = "$from>$to"
                if (tr == null || pair != key || tr?.isDestroyed == true) {
                    tr?.destroy(); tr = null
                    val m = c.getSystemService(TranslationManager::class.java) ?: return@execute fail(c.getString(R.string.tr_none))
                    m.createOnDeviceTranslator(TranslationContext.Builder(spec(from), spec(to)).build(), ex) { t ->
                        if (t == null) fail(if (needsDownload(from, to)) DOWNLOAD else c.getString(R.string.tr_langs)) else { tr = t; pair = key; go(t, text, done) }
                    }
                } else go(tr!!, text, done)
            } catch (e: Exception) { fail(c.getString(R.string.tr_error, e.message.orEmpty())) }
        }
    }

    @RequiresApi(31) private fun go(t: Translator, text: String, done: (String?, String?) -> Unit) {
        val sig = CancellationSignal(); cancel = sig
        t.translate(TranslationRequest.Builder().setTranslationRequestValues(listOf(TranslationRequestValue.forText(text))).build(), sig, main) { r ->
            val v = if (r.translationStatus == TranslationResponse.TRANSLATION_STATUS_SUCCESS) r.translationResponseValues[0]?.text?.toString() else null
            done(v, if (v == null) c.getString(R.string.tr_empty) else null)
        }
    }

    companion object { const val DOWNLOAD = "download" }

    fun close() { if (Build.VERSION.SDK_INT >= 31) ex.execute { tr?.destroy(); tr = null } }
}
