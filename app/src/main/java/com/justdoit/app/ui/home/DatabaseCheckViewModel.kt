package com.justdoit.app.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.db.DatabaseSelfCheck
import com.justdoit.app.data.db.JustDoItDatabase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** TEMPORARY (Phase 3): runs [DatabaseSelfCheck] once for the placeholder screen. */
@HiltViewModel
class DatabaseCheckViewModel @Inject constructor(database: JustDoItDatabase) : ViewModel() {

    var lines: List<DatabaseSelfCheck.Line>? by mutableStateOf(null)
        private set

    init {
        viewModelScope.launch {
            lines = try {
                withContext(Dispatchers.IO) { DatabaseSelfCheck(database).run() }
            } catch (e: Exception) {
                listOf(DatabaseSelfCheck.Line(false, "Database check failed: ${e.message}"))
            }
        }
    }
}
