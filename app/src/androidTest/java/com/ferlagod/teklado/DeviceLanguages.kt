// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado

import android.content.Intent
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.translation.TranslationManager
import android.view.translation.TranslationSpec
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Anota en el registro (etiqueta TekladoDev) qué idiomas ofrece este dispositivo sin conexión. */
class DeviceLanguages {
    @Test fun anota() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext; val done = CountDownLatch(1)
        val m = c.getSystemService(TranslationManager::class.java)
        Log.i("TekladoDev", "TRAD " + m?.getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)?.flatMap { listOf(it.sourceSpec.locale.language, it.targetSpec.locale.language) }?.toSortedSet()?.joinToString(" "))
        i.runOnMainSync {
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
            r.checkRecognitionSupport(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), c.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(s: RecognitionSupport) { Log.i("TekladoDev", "VOZ " + (s.supportedOnDeviceLanguages + s.installedOnDeviceLanguages).toSortedSet().joinToString(" ")); done.countDown() }
                override fun onError(e: Int) { Log.i("TekladoDev", "VOZ error $e"); done.countDown() }
            })
        }
        done.await(15, TimeUnit.SECONDS)
    }
}
