package com.justdoit.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** The application class. Hilt builds the app-wide dependency graph from here. */
@HiltAndroidApp
class JustDoItApp : Application()
