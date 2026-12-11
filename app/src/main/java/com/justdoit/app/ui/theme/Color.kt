package com.justdoit.app.ui.theme

import androidx.compose.ui.graphics.Color

// Brand palette (same values as res/values/colors.xml).
val BrandCyan = Color(0xFF00E5FF)      // Accents only. Never text on light backgrounds.
val BrandBlue = Color(0xFF0A70FF)      // Primary: buttons, FAB, links, selected states.
val BrandNavy = Color(0xFF0B1220)      // Dark-theme background, text on light.
val BrandOffWhite = Color(0xFFF6F9FC)  // Light-theme background.
val BrandSlate = Color(0xFF5B6B82)     // Secondary text, completed tasks, metadata (light theme).
val BrandCoral = Color(0xFFFF5C6C)     // Sparingly: overdue and delete only.

// Derived colors.

/** Cards and sheets in the dark theme: a slightly lighter navy. */
val NavySurface = Color(0xFF141C2E)

/**
 * Secondary text in the dark theme. Brand slate on navy is only about 3.4:1, below the 4.5:1
 * accessibility minimum for normal text, so the dark theme uses this lighter slate (about 6.6:1).
 */
val SlateOnDark = Color(0xFF8E9BB0)

/**
 * Overdue/delete text in the light theme. Brand coral on white is only about 2.9:1, so text
 * uses this deeper coral (about 5.2:1 on the off-white background). Brand coral itself is
 * used in the dark theme, where it reaches about 6.4:1 on navy.
 */
val CoralOnLight = Color(0xFFC8293B)

/** Main text on dark backgrounds. */
val TextOnDark = Color(0xFFE8EDF5)
