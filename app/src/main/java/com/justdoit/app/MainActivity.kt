package com.justdoit.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.justdoit.app.ui.home.PlaceholderHomeScreen
import com.justdoit.app.ui.theme.JustDoItTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * The app's single activity. It's an AppCompatActivity so the Light/Dark override from
 * Settings (Phase 7) can be applied app-wide with AppCompatDelegate.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            JustDoItTheme {
                PlaceholderHomeScreen()
            }
        }
    }
}
