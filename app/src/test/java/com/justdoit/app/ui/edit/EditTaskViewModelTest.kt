package com.justdoit.app.ui.edit

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.Weekdays
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.reminders.ReminderNotifications
import com.justdoit.app.reminders.ReminderPrompt
import com.justdoit.app.trash.TrashNotice
import com.justdoit.app.ui.common.RepeatChoice
import com.justdoit.app.data.db.DbTestBase
import com.justdoit.app.ui.common.UserMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek

/** The edit screen ignores a second tap on Save or Delete while the first one runs. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditTaskViewModelTest : DbTestBase() {

    @Before
    fun mainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun viewModel(args: Map<String, Any?>, messages: UserMessages = UserMessages()): EditTaskViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = SettingsStore(context)
        val prompt = ReminderPrompt(settings, ReminderNotifications(context))
        return EditTaskViewModel(repo, messages, prompt, TrashNotice(settings), time, SavedStateHandle(args))
    }

    private suspend fun activeTitles(): List<String> = repo.observeActive().first().map { it.title }

    @Test
    fun doubleTapOnSaveAddsOneTask() = runBlocking {
        val vm = viewModel(
            mapOf(
                EditTaskViewModel.ARG_LIST_ID to list("Personal").id,
                EditTaskViewModel.ARG_TITLE to "Buy milk",
                EditTaskViewModel.ARG_TIME to "18:00",
            ),
        )
        withTimeout(5_000) { vm.loaded.first { it } }

        vm.save()
        assertTrue("Save is disabled while saving", vm.busy.value)
        vm.save()
        withTimeout(5_000) { vm.closed.first { it } }

        assertEquals(listOf("Buy milk"), activeTitles())
    }

    @Test
    fun savesTheRepeatRule() = runBlocking {
        val vm = viewModel(
            mapOf(
                EditTaskViewModel.ARG_LIST_ID to list("Work").id,
                EditTaskViewModel.ARG_TITLE to "Upload digital asset",
                EditTaskViewModel.ARG_DATE to "2026-12-12",
                EditTaskViewModel.ARG_TIME to "20:00",
            ),
        )
        withTimeout(5_000) { vm.loaded.first { it } }
        val saturday = Weekdays.of(DayOfWeek.SATURDAY)
        vm.update(vm.form.value.copy(repeat = RepeatChoice(RepeatType.WEEKLY, 1, saturday, IfMissed.CATCH_UP)))
        vm.save()
        withTimeout(5_000) { vm.closed.first { it } }

        val task = repo.observeActive().first().single()
        assertEquals(RepeatType.WEEKLY, task.repeatType)
        assertEquals(saturday, task.repeatWeekdays)
        assertEquals(IfMissed.CATCH_UP, task.repeatIfMissed)
        assertEquals(task.uid, task.seriesUid)
    }

    @Test
    fun weeklyWithoutDaysCantBeSaved() = runBlocking {
        val vm = viewModel(
            mapOf(
                EditTaskViewModel.ARG_LIST_ID to list("Work").id,
                EditTaskViewModel.ARG_TITLE to "Gym",
                EditTaskViewModel.ARG_TIME to "07:00",
            ),
        )
        withTimeout(5_000) { vm.loaded.first { it } }
        vm.update(vm.form.value.copy(repeat = RepeatChoice(RepeatType.WEEKLY, 1, weekdays = 0)))
        assertEquals("Check the repeat settings", vm.form.value.hint)
        vm.save()
        assertEquals(false, vm.busy.value)
        assertEquals(emptyList<String>(), activeTitles())
    }

    @Test
    fun doubleTapOnDeleteTrashesOnce() = runBlocking {
        val task = repo.addTask(draft(title = "Old task"))
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id))
        withTimeout(5_000) { vm.loaded.first { it } }

        vm.delete()
        assertTrue("Delete is disabled while deleting", vm.busy.value)
        vm.delete()
        withTimeout(5_000) { vm.closed.first { it } }

        assertEquals(emptyList<String>(), activeTitles())
        // One Trash batch, so one Undo brings it back.
        assertEquals(1L, longQuery("SELECT COUNT(DISTINCT trash_batch) FROM tasks WHERE trashed_at IS NOT NULL"))
    }

    @Test
    fun taskFinishedIsAppliedOnlyBySaveWithTheOtherEdits() = runBlocking {
        val task = repo.addTask(draft(title = "Helo"))
        val messages = UserMessages()
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id), messages)
        withTimeout(5_000) { vm.loaded.first { it } }
        assertFalse(vm.form.value.finished)

        // Ticking only changes the form: nothing is saved and the screen stays open.
        vm.update(vm.form.value.copy(title = "Hello", finished = true))
        assertFalse(vm.closed.value)
        assertNull(repo.getTask(task.id)!!.completedAt)
        assertTrue("Back asks before discarding the tick", vm.hasChanges)

        vm.save()
        withTimeout(5_000) { vm.closed.first { it } }
        val done = repo.getTask(task.id)!!
        assertEquals("Hello", done.title)
        assertNotNull(done.completedAt)
        assertEquals(emptyList<String>(), activeTitles())

        // Undo (on the screen it goes back to) reverses only the finishing.
        val message = withTimeout(5_000) { messages.messages.first() }
        assertEquals("Completed: Hello", message.text)
        message.undo!!.invoke()
        assertEquals(listOf("Hello"), activeTitles())
    }

    @Test
    fun taskFinishedFollowsDoneFromTheReminder() = runBlocking {
        val task = repo.addTask(draft(title = "Upload the assignment"))
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id))
        withTimeout(5_000) { vm.loaded.first { it } }
        vm.update(vm.form.value.copy(title = "Upload the report"))

        // Done on the reminder while the screen is open: the box ticks, the typed title stays,
        // and the tick doesn't count as the user's change.
        repo.completeTask(task.id)
        withTimeout(5_000) { vm.form.first { it.finished } }
        assertEquals("Upload the report", vm.form.value.title)
        vm.update(vm.form.value.copy(title = "Upload the assignment"))
        assertFalse(vm.hasChanges)

        // Made active again somewhere else: the box follows back.
        repo.uncompleteTask(task.id)
        withTimeout(5_000) { vm.form.first { !it.finished } }
        Unit
    }

    @Test
    fun aTaskFinishedBoxTheUserChangedIsKept() = runBlocking {
        val task = repo.addTask(draft(title = "Gym"))
        repo.completeTask(task.id)
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id))
        withTimeout(5_000) { vm.loaded.first { it } }
        vm.update(vm.form.value.copy(finished = false)) // the user unticks it here

        repo.uncompleteTask(task.id)
        repo.completeTask(task.id)
        Thread.sleep(300)
        assertFalse("The user's own choice wins", vm.form.value.finished)
        assertTrue(vm.hasChanges)
    }

    @Test
    fun untickingAFinishedTaskAndSavingMakesItActive() = runBlocking {
        val task = repo.addTask(draft(title = "Pay rent"))
        repo.completeTask(task.id)
        val messages = UserMessages()
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id), messages)
        withTimeout(5_000) { vm.loaded.first { it } }
        assertTrue(vm.form.value.finished)

        vm.update(vm.form.value.copy(finished = false))
        assertNotNull("Not until Save", repo.getTask(task.id)!!.completedAt)
        vm.save()
        withTimeout(5_000) { vm.closed.first { it } }

        assertNull(repo.getTask(task.id)!!.completedAt)
        assertEquals(listOf("Pay rent"), activeTitles())
        assertEquals("Restored: Pay rent", withTimeout(5_000) { messages.messages.first() }.text)
    }

    @Test
    fun savingWithoutTouchingTaskFinishedKeepsItsState() = runBlocking {
        val task = repo.addTask(draft(title = "Gym"))
        repo.completeTask(task.id)
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id))
        withTimeout(5_000) { vm.loaded.first { it } }

        vm.update(vm.form.value.copy(title = "Gym session"))
        vm.save()
        withTimeout(5_000) { vm.closed.first { it } }

        val saved = repo.getTask(task.id)!!
        assertEquals("Gym session", saved.title)
        assertNotNull("Still completed", saved.completedAt)
    }

    @Test
    fun saveWithNoChangesKeepsUpdatedAt() = runBlocking {
        val task = repo.addTask(draft(title = "Water the plants"))
        val before = repo.getTask(task.id)!!.updatedAt
        time.advanceMinutes(30) // a write now would give a later updated_at
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id))
        withTimeout(5_000) { vm.loaded.first { it } }

        vm.save()
        withTimeout(5_000) { vm.closed.first { it } }

        assertEquals("Untouched: updated_at stays", before, repo.getTask(task.id)!!.updatedAt)
    }

    @Test
    fun restoredAfterProcessDeathSaveUpdatesInsteadOfAddingACopy() = runBlocking {
        val task = repo.addTask(draft(title = "Call the plumber"))
        // What SavedStateHandle holds when Android recreates the screen: the task id and the
        // form as it was, with an unsaved change to the title.
        val initial = EditForm(
            title = "Call the plumber", listId = task.listId, date = task.dueDate, time = task.dueTime,
        )
        val typed = initial.copy(title = "Call the plumber again")
        val vm = viewModel(
            mapOf(
                EditTaskViewModel.ARG_TASK_ID to task.id,
                "form" to EditFormState.of(typed),
                "initialForm" to EditFormState.of(initial),
            ),
        )
        vm.save() // straight away: until the task has been read again, Save does nothing
        withTimeout(5_000) { vm.loaded.first { it } }
        assertEquals("The typed text is kept", "Call the plumber again", vm.form.value.title)
        if (!vm.closed.value) vm.save()
        withTimeout(5_000) { vm.closed.first { it } }

        assertEquals(listOf("Call the plumber again"), activeTitles())
        assertEquals(1L, longQuery("SELECT COUNT(*) FROM tasks"))
    }

    @Test
    fun aTaskThatIsGoneOrInTrashSaysSoInsteadOfClosing() = runBlocking {
        val trashed = repo.addTask(draft(title = "Old idea"))
        repo.trashTasks(listOf(trashed.id))
        val inTrash = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to trashed.id))
        assertEquals("That task is in Trash.", withTimeout(5_000) { inTrash.gone.first { it != null } })
        assertFalse(inTrash.closed.value)

        val missing = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to 999L))
        assertEquals("That task was deleted.", withTimeout(5_000) { missing.gone.first { it != null } })
        assertFalse(missing.closed.value)
    }

    @Test
    fun aRefusedSaveIsExplainedOnTheEditScreen() = runBlocking {
        val shared = UserMessages()
        val task = repo.addTask(draft(title = "Call the plumber"))
        val vm = viewModel(mapOf(EditTaskViewModel.ARG_TASK_ID to task.id), shared)
        withTimeout(5_000) { vm.loaded.first { it } }
        vm.update(vm.form.value.copy(title = "Call the plumber today"))
        repo.trashTasks(listOf(task.id)) // deleted meanwhile (e.g. from the notification)

        vm.save()

        val error = withTimeout(5_000) { vm.errors.first() }
        assertTrue(error, error.isNotBlank())
        assertFalse("The screen stays open", vm.closed.value)
        assertFalse("Save can be tried again", vm.busy.value)
    }
}
