package com.justdoit.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.justdoit.app.AppLink
import com.justdoit.app.AppLinks
import com.justdoit.app.ui.completed.CompletedScreen
import com.justdoit.app.ui.edit.EditTaskScreen
import com.justdoit.app.ui.edit.EditTaskViewModel
import com.justdoit.app.ui.lists.ManageListsScreen
import com.justdoit.app.ui.main.MainScreen
import com.justdoit.app.ui.main.MainViewModel
import com.justdoit.app.ui.main.QuickAddDraft
import com.justdoit.app.ui.search.SearchScreen
import com.justdoit.app.ui.settings.BackupViewModel
import com.justdoit.app.ui.settings.BatteryHelpScreen
import com.justdoit.app.ui.settings.SettingsScreen
import com.justdoit.app.ui.trash.TrashScreen

/**
 * The app's screens. The back stack is saved, so it survives Android killing the app.
 * A screen opens another, or closes, only while it's still on top ([openFrom], [closeIfOnTop]),
 * so a quick double tap opens or closes one screen, never two.
 */
private object Routes {
    const val MAIN = "main"
    const val LISTS = "lists"
    const val SETTINGS = "settings"
    const val BATTERY = "settings/battery"
    const val COMPLETED = "completed"
    const val TRASH = "trash"
    const val SEARCH = "search"
    const val TASK = "task?" +
        "${EditTaskViewModel.ARG_TASK_ID}={${EditTaskViewModel.ARG_TASK_ID}}&" +
        "${EditTaskViewModel.ARG_LIST_ID}={${EditTaskViewModel.ARG_LIST_ID}}&" +
        "${EditTaskViewModel.ARG_TITLE}={${EditTaskViewModel.ARG_TITLE}}&" +
        "${EditTaskViewModel.ARG_DATE}={${EditTaskViewModel.ARG_DATE}}&" +
        "${EditTaskViewModel.ARG_TIME}={${EditTaskViewModel.ARG_TIME}}"

    fun editTask(taskId: Long) = "task?${EditTaskViewModel.ARG_TASK_ID}=$taskId"

    fun newTask(draft: QuickAddDraft) = buildString {
        append("task?${EditTaskViewModel.ARG_LIST_ID}=${draft.listId}")
        append("&${EditTaskViewModel.ARG_DATE}=${draft.date}")
        if (draft.title.isNotEmpty()) append("&${EditTaskViewModel.ARG_TITLE}=${Uri.encode(draft.title)}")
        draft.time?.let { append("&${EditTaskViewModel.ARG_TIME}=$it") }
    }
}

@Composable
fun AppNavHost(links: AppLinks, navController: NavHostController = rememberNavController()) {
    // The Edit screens on the back stack, so a link can tell whether one holds unsaved changes.
    val editors = remember { mutableMapOf<String, EditTaskViewModel>() }

    // A tapped reminder opens its task; the daily summary goes back to the main screen, which
    // then shows All Tasks (see the MAIN destination). Unsaved edits are never thrown away: see
    // [clearForLink].
    val link by links.pending.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        when (val l = link) {
            is AppLink.OpenTask -> {
                // Already editing that task: stay there, with whatever was typed.
                if (!navController.isEditing(l.taskId)) {
                    navController.clearForLink(editors)
                    if (!navController.isEditing(l.taskId)) navController.navigate(Routes.editTask(l.taskId))
                }
                links.consume(l)
            }
            AppLink.Overdue, AppLink.QuickAdd -> {
                // With an unsaved edit kept, All Tasks opens on top of it (Back returns to it).
                if (navController.clearForLink(editors) != null) navController.navigate(Routes.MAIN)
            }
            // Settings shares the backup, then marks the link handled.
            AppLink.ShareBackup -> {
                navController.clearForLink(editors)
                navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
            }
            null -> Unit
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.MAIN,
        // The usual Android motion: a new screen slides in from the right over the current one,
        // which drifts a little to the left; Back reverses it. Screens are opaque, so two are
        // never seen through each other (a cross-fade showed both at once).
        enterTransition = { slideInHorizontally(motion()) { it } },
        exitTransition = { slideOutHorizontally(motion()) { -it / 4 } },
        popEnterTransition = { slideInHorizontally(motion()) { -it / 4 } },
        popExitTransition = { slideOutHorizontally(motion()) { it } },
        // The phone's Back button and back gesture use "predictive back", which by default
        // shrinks the screen over the one below. Use the same slide as the app bar's arrow.
        predictivePopEnterTransition = { slideInHorizontally(motion()) { -it / 4 } },
        predictivePopExitTransition = { slideOutHorizontally(motion()) { it } },
    ) {
        composable(Routes.MAIN) { entry ->
            val viewModel: MainViewModel = hiltViewModel()
            LaunchedEffect(link) {
                if (link == AppLink.Overdue) {
                    viewModel.selectList(null)
                    links.consume(AppLink.Overdue)
                }
                // The widget's "+": All Tasks, then the quick-add sheet (MainScreen consumes it).
                if (link == AppLink.QuickAdd) viewModel.selectList(null)
            }
            MainScreen(
                viewModel = viewModel,
                onOpenTask = { navController.openFrom(entry, Routes.editTask(it)) },
                onExpandQuickAdd = { navController.openFrom(entry, Routes.newTask(it)) },
                onManageLists = { navController.openFrom(entry, Routes.LISTS) },
                onSettings = { navController.openFrom(entry, Routes.SETTINGS) },
                onCompleted = { navController.openFrom(entry, Routes.COMPLETED) },
                onTrash = { navController.openFrom(entry, Routes.TRASH) },
                onSearch = { navController.openFrom(entry, Routes.SEARCH) },
                openQuickAdd = link == AppLink.QuickAdd,
                onQuickAddOpened = { links.consume(AppLink.QuickAdd) },
            )
        }
        composable(
            Routes.TASK,
            arguments = listOf(
                navArgument(EditTaskViewModel.ARG_TASK_ID) { type = NavType.LongType; defaultValue = -1L },
                navArgument(EditTaskViewModel.ARG_LIST_ID) { type = NavType.LongType; defaultValue = -1L },
                navArgument(EditTaskViewModel.ARG_TITLE) { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument(EditTaskViewModel.ARG_DATE) { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument(EditTaskViewModel.ARG_TIME) { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val viewModel: EditTaskViewModel = hiltViewModel()
            SideEffect { editors[entry.id] = viewModel }
            // Forgotten once this Edit screen is closed for good (its back stack entry is destroyed).
            remember(entry) {
                LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_DESTROY) editors.remove(entry.id) }
                    .also { entry.lifecycle.addObserver(it) }
            }
            // Closing goes back to where the task was opened from (main screen, Completed or Search).
            EditTaskScreen(viewModel = viewModel, onClose = { navController.closeIfOnTop(entry) })
        }
        composable(Routes.SETTINGS) { entry ->
            val backup: BackupViewModel = hiltViewModel()
            // The monthly backup reminder's tap: open the share sheet for the latest backup.
            LaunchedEffect(link) {
                if (link == AppLink.ShareBackup) {
                    backup.share()
                    links.consume(AppLink.ShareBackup)
                }
            }
            SettingsScreen(
                viewModel = hiltViewModel(),
                backup = backup,
                onBack = { navController.popBackStack(Routes.MAIN, inclusive = false) },
                onBatteryHelp = { navController.openFrom(entry, Routes.BATTERY) },
                onTrash = { navController.openFrom(entry, Routes.TRASH) },
            )
        }
        composable(Routes.COMPLETED) { entry ->
            CompletedScreen(
                viewModel = hiltViewModel(),
                onBack = { navController.closeIfOnTop(entry) },
                onOpenTask = { navController.openFrom(entry, Routes.editTask(it)) },
            )
        }
        composable(Routes.TRASH) { entry ->
            TrashScreen(viewModel = hiltViewModel(), onBack = { navController.closeIfOnTop(entry) })
        }
        composable(Routes.SEARCH) { entry ->
            SearchScreen(
                viewModel = hiltViewModel(),
                onBack = { navController.closeIfOnTop(entry) },
                onOpenTask = { navController.openFrom(entry, Routes.editTask(it)) },
            )
        }
        composable(Routes.BATTERY) { entry ->
            BatteryHelpScreen(onBack = { navController.closeIfOnTop(entry) })
        }
        composable(Routes.LISTS) {
            ManageListsScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack(Routes.MAIN, inclusive = false) })
        }
    }
}

private fun <T> motion() = tween<T>(durationMillis = 300, easing = FastOutSlowInEasing)

/** Pops [entry] only if it's the screen on top, so a second tap or a late call does nothing. */
private fun NavHostController.closeIfOnTop(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/**
 * Opens [route] from [from] only while [from] is the screen on top. After the first tap the new
 * screen is on top at once (even while it's still sliding in), so a second tap does nothing.
 */
private fun NavHostController.openFrom(from: NavBackStackEntry, route: String) {
    if (currentBackStackEntry?.id == from.id) navigate(route)
}

/** True if the screen on top is the Edit screen of task [taskId]. */
private fun NavHostController.isEditing(taskId: Long): Boolean {
    val top = currentBackStackEntry ?: return false
    return top.destination.route == Routes.TASK && top.arguments?.getLong(EditTaskViewModel.ARG_TASK_ID) == taskId
}

/**
 * Before a link (notification or widget) opens its screen: closes the screens above the main
 * screen, except an Edit screen with unsaved changes. The highest such Edit screen stays, and
 * the link's screen then opens on top of it, so Back returns to the unsaved edit. An Edit screen
 * whose state isn't known (Android killed the app and it hasn't been shown since) counts as
 * unsaved, to be safe. Returns the Edit screen kept, or null.
 */
private fun NavHostController.clearForLink(editors: Map<String, EditTaskViewModel>): NavBackStackEntry? {
    // Closes screens from the top down (public API only), stopping at the main screen, at the
    // first screen of the stack, or at an Edit screen that may have unsaved changes.
    while (true) {
        val top = currentBackStackEntry ?: return null
        if (top.destination.route == Routes.MAIN || previousBackStackEntry == null) return null
        if (top.destination.route == Routes.TASK && editors[top.id]?.hasChanges != false) return top
        if (!popBackStack()) return null
    }
}
