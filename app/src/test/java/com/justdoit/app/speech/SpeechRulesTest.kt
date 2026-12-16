package com.justdoit.app.speech

import android.app.NotificationManager
import android.media.AudioAttributes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The gate's rules: when "Read reminders aloud" speaks, waits or skips. */
class SpeechRulesTest {

    /** Everything allows speaking: sound on, nobody else playing, no call, no Do Not Disturb. */
    private val quiet = SpeechState(
        notificationsOn = true,
        channelImportance = NotificationManager.IMPORTANCE_HIGH,
        ringerNormal = true,
        notificationVolume = 5,
        dndBlocks = false,
        inCall = false,
        othersPlaying = 0,
    )

    private fun skips(state: SpeechState) = assertTrue("$state", SpeechRules.decide(state) is SpeechCheck.Skip)
    private fun waits(state: SpeechState) = assertTrue("$state", SpeechRules.decide(state) is SpeechCheck.Wait)

    @Test
    fun `speaks when everything is quiet`() {
        assertEquals(SpeechCheck.Go, SpeechRules.decide(quiet))
        assertEquals(SpeechCheck.Go, SpeechRules.decide(quiet.copy(channelImportance = null))) // channel not made yet
        assertEquals(SpeechCheck.Go, SpeechRules.decide(quiet.copy(channelImportance = NotificationManager.IMPORTANCE_DEFAULT)))
    }

    @Test
    fun `silent or vibrate, volume 0 and notifications off skip`() {
        skips(quiet.copy(ringerNormal = false))
        skips(quiet.copy(notificationVolume = 0))
        skips(quiet.copy(notificationsOn = false))
    }

    @Test
    fun `Do Not Disturb skips`() {
        skips(quiet.copy(dndBlocks = true))
        // Even with music playing: a skip, not a wait.
        skips(quiet.copy(dndBlocks = true, othersPlaying = 1))
    }

    @Test
    fun `a channel set to Silent or turned off skips`() {
        skips(quiet.copy(channelImportance = NotificationManager.IMPORTANCE_LOW)) // "Silent"
        skips(quiet.copy(channelImportance = NotificationManager.IMPORTANCE_MIN))
        skips(quiet.copy(channelImportance = NotificationManager.IMPORTANCE_NONE)) // off
    }

    @Test
    fun `a call waits, and speaks once it has ended`() {
        waits(quiet.copy(inCall = true))
        assertEquals(SpeechCheck.Go, SpeechRules.decide(quiet.copy(inCall = false)))
    }

    @Test
    fun `other sound waits, whatever is playing`() {
        waits(quiet.copy(othersPlaying = 1))
        waits(quiet.copy(othersPlaying = 3))
        waits(quiet.copy(othersPlaying = 1, inCall = true))
    }

    @Test
    fun `a paused music or video player doesn't count, a playing one does`() {
        val media = listOf(AudioAttributes.USAGE_MEDIA)
        assertEquals("paused: the music stream is quiet", 0, SpeechRules.playingNow(media, musicActive = false))
        assertEquals("playing", 1, SpeechRules.playingNow(media, musicActive = true))
        assertEquals(0, SpeechRules.playingNow(listOf(AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN), musicActive = false))
    }

    @Test
    fun `an alarm or a call counts even while the music stream is quiet`() {
        val usages = listOf(AudioAttributes.USAGE_ALARM, AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.USAGE_MEDIA)
        assertEquals(2, SpeechRules.playingNow(usages, musicActive = false))
        assertEquals(3, SpeechRules.playingNow(usages, musicActive = true))
        assertEquals(0, SpeechRules.playingNow(emptyList(), musicActive = true))
    }
}
