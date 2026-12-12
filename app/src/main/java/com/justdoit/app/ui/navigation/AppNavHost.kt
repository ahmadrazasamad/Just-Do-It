package com.justdoit.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.AppLink
import com.justdoit.app.AppLinks
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.justdoit.app.ui.edit.EditTaskScreen
import com.justdoit.app.ui.edit.EditTaskViewModel
import com.justdoit.app.ui.lists.ManageListsScreen
import com.justdoit.app.ui.main.MainScreen
import com.justdoit.app.ui.main.MainViewModel
import com.justdoit.app.ui.main.QuickAddDraft
import com.justdoit.app.ui.settings.BatteryHelpScreen
import com.justdoit.app.ui.settings.SettingsScreen

/** The app's screens. The back stack is saved, so it survives Android killing the app. */
private object Routes {
    const val MAIN = "main"
    const val LISTS = "lists"
    const val SETTINGS = "settings"
    const val BATTERY = "settings/battery"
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
    // A tapped reminder opens its task; the daily summary goes back to the main screen, which
    // then shows All Tasks (see the MAIN destination).
    val link by links.pending.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        when (val l = link) {
            is AppLink.OpenTask -> {
                navController.navigate(Routes.editTask(l.taskId)) { popUpTo(Routes.MAIN) }
                links.consume(l)
            }
            AppLink.Overdue -> navController.popBackStack(Routes.MAIN, inclusive = false)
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
        composable(Routes.MAIN) {
            val viewModel: MainViewModel = hiltViewModel()
            LaunchedEffect(link) {
                if (link == AppLink.Overdue) {
                    viewModel.selectList(null)
                    links.consume(AppLink.Overdue)
                }
            }
            MainScreen(
                viewModel = viewModel,
                onOpenTask = { navController.navigate(Routes.editTask(it)) },
                onExpandQuickAdd = { navController.navigate(Routes.newTask(it)) },
                onManageLists = { navController.navigate(Routes.LISTS) },
                onSettings = { navController.navigate(Routes.SETTINGS) },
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
        ) {
            EditTaskScreen(viewModel = hiltViewModel(), onClose = { navController.popBackStack(Routes.MAIN, inclusive = false) })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = hiltViewModel(),
                onBack = { navController.popBackStack(Routes.MAIN, inclusive = false) },
                onBatteryHelp = { navController.navigate(Routes.BATTERY) },
            )
        }
        composable(Routes.BATTERY) {
            BatteryHelpScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.LISTS) {
            ManageListsScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack(Routes.MAIN, inclusive = false) })
        }
    }
}

private fun <T> motion() = tween<T>(durationMillis = 300, easing = FastOutSlowInEasing)
