package com.justdoit.app.data

import android.content.Context
import com.justdoit.app.data.db.JustDoItDatabase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    abstract fun bindTimeSource(impl: SystemTimeSource): TimeSource

    companion object {
        @Provides
        @Singleton
        fun provideDatabase(@ApplicationContext context: Context): JustDoItDatabase =
            JustDoItDatabase.build(context)
    }
}
