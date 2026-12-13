package com.justdoit.app.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the phone's text-to-speech can read, for the note under "Read reminders aloud". */
enum class VoiceInfo {
    /** English and Urdu voices are there. */
    ALL_GOOD,

    /** No Urdu voice: Urdu titles are announced as "You have a reminder". */
    NO_URDU,

    /** No text-to-speech engine (or it didn't start): nothing can be read aloud. */
    NO_ENGINE,
}

object VoiceCheck {
    /** Starts the engine briefly, checks the voices and shuts it down again. */
    suspend fun check(context: Context): VoiceInfo = withContext(Dispatchers.Main) {
        val ready = CompletableDeferred<Boolean>()
        val engine = TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }
        try {
            if (withTimeoutOrNull(5_000) { ready.await() } != true) return@withContext VoiceInfo.NO_ENGINE
            if (!hasVoice(engine, SpeechTexts.ENGLISH)) return@withContext VoiceInfo.NO_ENGINE
            if (hasVoice(engine, SpeechTexts.URDU)) VoiceInfo.ALL_GOOD else VoiceInfo.NO_URDU
        } finally {
            engine.shutdown()
        }
    }
}
