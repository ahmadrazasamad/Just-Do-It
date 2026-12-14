package com.justdoit.app.devtools

import androidx.compose.runtime.Composable
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** The release build has no developer tools: Settings shows nothing extra. */
class NoDevTools @Inject constructor() : DevTools {
    @Composable
    override fun SettingsSection() = Unit
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DevToolsModule {
    @Binds
    abstract fun devTools(tools: NoDevTools): DevTools
}
