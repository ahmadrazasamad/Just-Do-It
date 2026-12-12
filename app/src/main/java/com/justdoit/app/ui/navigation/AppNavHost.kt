package com.justdoit.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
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
import com.justdoit.app.ui.main.QuickAddDraft

/** The app's screens. The back stack is saved, so it survives Android killing the app. */
private object Routes {
    const val MAIN = "main"
    const val LISTS = "lists"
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
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    NavHost(
        navController = navController,
        startDestination = Routes.MAIN,
        enterTransition = { fadeIn() },
        exitTransition = { fadeOut() },
    ) {
        composable(Routes.MAIN) {
            MainScreen(
                viewModel = hiltViewModel(),
                onOpenTask = { navController.navigate(Routes.editTask(it)) },
                onExpandQuickAdd = { navController.navigate(Routes.newTask(it)) },
                onManageLists = { navController.navigate(Routes.LISTS) },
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
        composable(Routes.LISTS) {
            ManageListsScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack(Routes.MAIN, inclusive = false) })
        }
    }
}
