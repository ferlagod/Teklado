// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import android.content.Context
import android.content.Intent
import com.ferlagod.teklado.R
import com.ferlagod.teklado.engine.Languages
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Dictado con el reconocedor del propio dispositivo. Si no existe no hay alternativa en la nube: se avisa y ya está. */
class Voice(private val c: Context, private val cb: Callback) {
    interface Callback { fun voiceText(text: String, final: Boolean); fun voiceState(msg: String, listening: Boolean); fun voiceEnd()
        /** Falta el paquete de voz: [go] pide a Android que lo descargue. Solo debe llamarse si el usuario lo acepta. */
        fun voiceDownload(go: () -> Unit)
    }
    private var sr: SpeechRecognizer? = null
    private var tag = "es-ES"
    val active get() = sr != null

    fun start(lang: String) {
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) {
            cb.voiceState(c.getString(R.string.voice_none), false); return
        }
        val locale = c.resources.configuration.locales
        tag = (0 until locale.size()).map { locale[it] }.firstOrNull { it.language == lang && it.country.isNotEmpty() }?.toLanguageTag()
            ?: Languages.of(lang).dictation
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(c); sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) = cb.voiceState(c.getString(R.string.voice_speak), true)
            override fun onPartialResults(b: Bundle?) { text(b)?.let { cb.voiceText(it, false) } }
            override fun onResults(b: Bundle?) { text(b)?.let { cb.voiceText(it, true) }; if (sr === r) listen(r) }
            override fun onError(e: Int) {
                if (sr !== r) return
                when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { stop(); cb.voiceEnd() }
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> download(r)
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { stop(); cb.voiceState(c.getString(R.string.voice_perm), false) }
                    else -> { stop(); cb.voiceState(c.getString(R.string.voice_error, e), false) }
                }
            }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(v: Float) = Unit
            override fun onBufferReceived(b: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(t: Int, b: Bundle?) = Unit
        })
        cb.voiceState(c.getString(R.string.voice_wait), true); listen(r)
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)

    private fun listen(r: SpeechRecognizer) = r.startListening(intent())
    private fun text(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private fun download(r: SpeechRecognizer) {
        if (Build.VERSION.SDK_INT < 33) { stop(); cb.voiceState(c.getString(R.string.voice_pack), false); return }
        r.checkRecognitionSupport(intent(), c.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(s: RecognitionSupport) {
                // Otra variante del mismo idioma ya instalada sirve (pt-BR si no hay pt-PT).
                val other = s.installedOnDeviceLanguages.firstOrNull { it.substringBefore('-') == tag.substringBefore('-') && it != tag }
                if (other != null && sr === r) { tag = other; listen(r); return }
                val near = s.supportedOnDeviceLanguages.let { l -> l.firstOrNull { it == tag } ?: l.firstOrNull { it.substringBefore('-') == tag.substringBefore('-') } }
                stop()
                if (near == null) { cb.voiceState(c.getString(R.string.voice_lang), false); return }
                tag = near
                cb.voiceDownload { val d = SpeechRecognizer.createOnDeviceSpeechRecognizer(c); d.triggerModelDownload(intent()); d.destroy() }
            }
            override fun onError(e: Int) { stop(); cb.voiceState(c.getString(R.string.voice_pack), false) }
        })
    }

    fun stop() { val r = sr; sr = null; r?.cancel(); r?.destroy() }

    companion object {
        private val ES = listOf("punto y coma" to ";", "dos puntos" to ":", "puntos suspensivos" to "…", "punto y aparte" to ".\n", "punto y seguido" to ".", "nueva línea" to "\n",
            "abre interrogación" to "¿", "abrir interrogación" to "¿", "cierra interrogación" to "?", "cerrar interrogación" to "?", "abre exclamación" to "¡", "abrir exclamación" to "¡", "cierra exclamación" to "!", "cerrar exclamación" to "!",
            "signo de interrogación" to "?", "signo de exclamación" to "!", "coma" to ",", "punto" to ".")
        private val EN = listOf("question mark" to "?", "exclamation mark" to "!", "exclamation point" to "!", "semicolon" to ";", "new line" to "\n", "full stop" to ".", "colon" to ":", "comma" to ",", "period" to ".")

        private fun signs(vararg w: String) = w.map { it.substringBefore('=') to it.substringAfter('=').replace("\\n", "\n") }
        /** Idiomas con puntuación hablada. En el resto se respeta la que ponga el reconocedor. */
        val SIGNS: Map<String, List<Pair<String, String>>> = mapOf("es" to ES, "en" to EN,
            "fr" to signs("point d'interrogation=?", "point d'exclamation=!", "point-virgule=;", "deux points=:", "à la ligne=\\n", "virgule=,", "point=."),
            "de" to signs("fragezeichen=?", "ausrufezeichen=!", "strichpunkt=;", "doppelpunkt=:", "neue zeile=\\n", "komma=,", "punkt=."),
            "it" to signs("punto interrogativo=?", "punto esclamativo=!", "punto e virgola=;", "due punti=:", "a capo=\\n", "virgola=,", "punto=."),
            "pt" to signs("ponto de interrogação=?", "ponto de exclamação=!", "ponto e vírgula=;", "dois pontos=:", "nova linha=\\n", "vírgula=,", "ponto=."),
            "ca" to signs("signe d'interrogació=?", "signe d'exclamació=!", "punt i coma=;", "dos punts=:", "línia nova=\\n", "coma=,", "punt=."),
            "gl" to signs("signo de interrogación=?", "signo de exclamación=!", "punto e coma=;", "dous puntos=:", "nova liña=\\n", "coma=,", "punto=."),
            "nl" to signs("vraagteken=?", "uitroepteken=!", "puntkomma=;", "dubbele punt=:", "nieuwe regel=\\n", "komma=,", "punt=."),
            "sv" to signs("frågetecken=?", "utropstecken=!", "semikolon=;", "kolon=:", "ny rad=\\n", "kommatecken=,", "punkt=."),
            "da" to signs("spørgsmålstegn=?", "udråbstegn=!", "semikolon=;", "kolon=:", "ny linje=\\n", "komma=,", "punktum=."),
            "pl" to signs("znak zapytania=?", "wykrzyknik=!", "średnik=;", "dwukropek=:", "nowa linia=\\n", "przecinek=,", "kropka=."),
            "cs" to signs("otazník=?", "vykřičník=!", "středník=;", "dvojtečka=:", "nový řádek=\\n", "čárka=,", "tečka=."),
            "ro" to signs("semnul întrebării=?", "semnul exclamării=!", "punct și virgulă=;", "două puncte=:", "linie nouă=\\n", "virgulă=,", "punct=."))

        /** Convierte los signos dictados («coma», «abre interrogación») en puntuación bien espaciada. */
        fun punctuate(s: String, lang: String): String {
            var r = s
            for ((w, p) in SIGNS[lang] ?: return s) {
                val open = p == "¿" || p == "¡"
                r = Regex(if (open) "(?i)(?<![\\p{L}\\d])$w\\s*" else "(?i)\\s*(?<![\\p{L}\\d])$w(?![\\p{L}\\d])").replace(r, Regex.escapeReplacement(p))
            }
            return Regex("([.?!]\\s+[¿¡]?|\\n\\s*[¿¡]?|^[¿¡])(\\p{Ll})").replace(r) { it.groupValues[1] + it.groupValues[2].uppercase() }
        }
    }
}
