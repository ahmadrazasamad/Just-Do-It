package com.justdoit.app.devtools

import androidx.compose.runtime.Composable
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Developer tools shown at the bottom of Settings. Debug builds get the real ones (in
 * src/debug: adding test tasks for the 20,000-task speed test and sample tasks for screenshots,
 * and removing them again). The release build gets an empty version (src/release), so none of
 * that code is in the app that's actually used.
 */
interface DevTools {
    @Composable
    fun SettingsSection()
}

/** How Settings gets the [DevTools] of the current build. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DevToolsEntryPoint {
    fun devTools(): DevTools
}
