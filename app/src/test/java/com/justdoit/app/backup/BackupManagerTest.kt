package com.justdoit.app.backup

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.db.DbTestBase
import com.justdoit.app.data.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * The automatic backup skips a new file when nothing changed, and the monthly "Copy your backup
 * off the phone" reminder comes once 30 days have passed. A plain folder stands in for the one
 * picked with the system folder picker.
 */
@RunWith(RobolectricTestRunner::class)
class BackupManagerTest : DbTestBase() {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private lateinit var settings: SettingsStore
    private lateinit var manager: BackupManager

    /** The folder: plain files in [dir], always reachable. */
    private inner class PlainFolder : BackupFolder(context) {
        override fun take(tree: Uri, previous: Uri?) = Unit
        override fun hasAccess(tree: Uri) = true
        override fun displayName(tree: Uri) = "Backups"
        override fun files(tree: Uri) = dir.listFiles().orEmpty().map { FolderFile(it.name, Uri.fromFile(it)) }
        override fun create(tree: Uri, name: String): Uri = Uri.fromFile(File(dir, name).apply { createNewFile() })
        override fun delete(file: Uri) = File(file.path!!).delete()
    }

    @Before
    fun setUp() = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        dir = Files.createTempDirectory("backups").toFile()
        settings = SettingsStore(context)
        // The settings file outlives a test: start each one from the same place.
        settings.setBackupFolder(Uri.fromFile(dir).toString())
        settings.setMonthlyReminder(true)
        val notifications = BackupNotifications(context).also { it.createChannel() }
        manager = BackupManager(context, BackupStore(db, repo, time), PlainFolder(), settings, time, notifications)
    }

    @After
    fun removeFolder() {
        dir.deleteRecursively()
    }

    private fun shown() = shadowOf(context.getSystemService(NotificationManager::class.java)).activeNotifications.size

    @Test
    fun aBackupWithNothingChangedWritesNoNewFile() = runBlocking {
        repo.addTask(draft(title = "Pay rent"))

        assertTrue(manager.backUp() is BackupOutcome.Written)
        time.advanceMinutes(60)
        assertTrue("nothing changed", manager.backUp() is BackupOutcome.Unchanged)
        assertEquals(1, dir.listFiles()!!.size)

        repo.addTask(draft(title = "Buy milk"))
        time.advanceMinutes(60)
        assertTrue("a task was added", manager.backUp() is BackupOutcome.Written)
        assertEquals(2, dir.listFiles()!!.size)
    }

    @Test
    fun aBackupIsWrittenAgainWhenTheLastFileIsGone() = runBlocking {
        repo.addTask(draft(title = "Pay rent"))
        assertTrue(manager.backUp() is BackupOutcome.Written)
        dir.listFiles()!!.forEach { it.delete() }

        time.advanceMinutes(60)
        assertTrue(manager.backUp() is BackupOutcome.Written)
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test
    fun theOffPhoneReminderComesAfter30Days() = runBlocking {
        repo.addTask(draft(title = "Pay rent"))
        manager.backUp()
        settings.setLastOffPhone(time.now - TimeUnit.DAYS.toMillis(29))

        manager.remindOffPhoneIfDue()
        assertEquals("29 days: not yet", 0, shown())

        time.advanceDays(1)
        manager.remindOffPhoneIfDue()
        assertEquals("30 days: shown", 1, shown())
        assertEquals(time.now, settings.backupNow().lastOffPhoneAt)
    }

    @Test
    fun noOffPhoneReminderWithoutABackupOrWhenTurnedOff() = runBlocking {
        settings.setLastOffPhone(time.now - TimeUnit.DAYS.toMillis(40))

        manager.remindOffPhoneIfDue()
        assertEquals("no backup yet", 0, shown())

        repo.addTask(draft(title = "Pay rent"))
        manager.backUp()
        settings.setMonthlyReminder(false)
        manager.remindOffPhoneIfDue()
        assertEquals("turned off", 0, shown())
    }
}
