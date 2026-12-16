package com.justdoit.app.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Whether the phone can read reminders aloud, for the note under "Read reminders aloud". */
object VoiceCheck {
    /**
     * Starts the engine briefly, checks there's an English voice and shuts it down again. False
     * when the phone has no text-to-speech engine (or it didn't start), so nothing can be read.
     */
    suspend fun canSpeak(context: Context): Boolean = withContext(Dispatchers.Main) {
        val ready = CompletableDeferred<Boolean>()
        val engine = TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }
        try {
            withTimeoutOrNull(5_000) { ready.await() } == true &&
                engine.isLanguageAvailable(SpeechTexts.ENGLISH) >= TextToSpeech.LANG_AVAILABLE
        } finally {
            engine.shutdown()
        }
    }
}
