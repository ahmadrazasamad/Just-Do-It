package com.justdoit.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Every notification and widget tap gets its own PendingIntent, so one can never replace
 * another's target. Android matches PendingIntents by request code and intent (not extras).
 */
@RunWith(RobolectricTestRunner::class)
class AppLinksTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun links(): Map<String, Intent> = mapOf(
        "task 1" to AppLinks.openTask(context, 1),
        "task 2" to AppLinks.openTask(context, 2),
        "task 7001" to AppLinks.openTask(context, 7_001),
        "daily summary" to AppLinks.overdue(context),
        "backup reminder" to AppLinks.shareBackup(context),
        "widget +" to AppLinks.quickAdd(context),
    )

    @Test
    fun noTwoLinksAreTheSameIntentToAndroid() {
        val all = links().entries.toList()
        for (i in all.indices) for (j in i + 1 until all.size) {
            assertFalse("${all[i].key} and ${all[j].key} match", all[i].value.filterEquals(all[j].value))
        }
    }

    @Test
    fun sameRequestCodeStillGivesSeparatePendingIntents() {
        // The collisions QA found: task 1 vs the daily summary (code 1), task 7001 vs the backup reminder (7001).
        val task1 = PendingIntent.getActivity(context, 1, AppLinks.openTask(context, 1), flags)
        val summary = PendingIntent.getActivity(context, 1, AppLinks.overdue(context), flags)
        val task7001 = PendingIntent.getActivity(context, 7_001, AppLinks.openTask(context, 7_001), flags)
        val backup = PendingIntent.getActivity(context, 7_001, AppLinks.shareBackup(context), flags)

        assertNotEquals(task1, summary)
        assertNotEquals(task7001, backup)
        // Posting the later one didn't replace the earlier one's target.
        assertEquals(AppLink.OpenTask(1), AppLinks().also { it.handle(shadowOf(task1).savedIntent) }.pending.value)
        assertEquals(AppLink.OpenTask(7_001), AppLinks().also { it.handle(shadowOf(task7001).savedIntent) }.pending.value)
        assertEquals(AppLink.Overdue, AppLinks().also { it.handle(shadowOf(summary).savedIntent) }.pending.value)
        assertEquals(AppLink.ShareBackup, AppLinks().also { it.handle(shadowOf(backup).savedIntent) }.pending.value)
    }

    @Test
    fun eachLinkStillOpensItsScreen() {
        val expected = mapOf(
            "task 2" to AppLink.OpenTask(2),
            "daily summary" to AppLink.Overdue,
            "backup reminder" to AppLink.ShareBackup,
            "widget +" to AppLink.QuickAdd,
        )
        for ((name, link) in expected) {
            val links = AppLinks()
            links.handle(links()[name])
            assertEquals(name, link, links.pending.value)
        }
    }
}
