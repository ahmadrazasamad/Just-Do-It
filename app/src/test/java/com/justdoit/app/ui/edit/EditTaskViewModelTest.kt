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

    private fun viewModel(args: Map<String, Any?>): EditTaskViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = SettingsStore(context)
        val prompt = ReminderPrompt(settings, ReminderNotifications(context))
        return EditTaskViewModel(repo, UserMessages(), prompt, TrashNotice(settings), time, SavedStateHandle(args))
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
}
