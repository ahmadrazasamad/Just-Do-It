package com.justdoit.app.ui.theme

import androidx.compose.ui.graphics.Color

// Brand palette (same values as res/values/colors.xml).
val BrandCyan = Color(0xFF00E5FF)      // Accents only. Never text on light backgrounds.
val BrandBlue = Color(0xFF0A70FF)      // The logo's blue. The themes use the two tones below.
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

/**
 * The light theme's primary (buttons, FAB, links, headings, selected states). Brand blue as text
 * is about 4.2:1 on the off-white background, just under the 4.5:1 minimum; this slightly deeper
 * blue reaches about 4.9:1 there (5.1:1 on white), and white on it about 5.1:1.
 */
val BlueOnLight = Color(0xFF0066EB)

/**
 * The dark theme's primary. Brand blue on the navy cards is only about 3.9:1, so the dark theme
 * uses this lighter blue (about 5.5:1 on cards, 6:1 on the background), with navy text and icons
 * on top of it (about 6:1), as Material dark themes do.
 */
val BlueOnDark = Color(0xFF4791FF)

/**
 * Warnings (a setting that may delay reminders, a folder the app can't reach…): amber, so coral
 * stays for overdue dates and delete only. About 5.1:1 on the off-white background (light) and
 * 10.7:1 on navy (dark). Banners use a pale (light) or deep (dark) amber container behind it.
 */
val AmberOnLight = Color(0xFF9A5B00)
val AmberOnDark = Color(0xFFFFB547)
val AmberContainerLight = Color(0xFFFFF1D6)
val OnAmberContainerLight = Color(0xFF5C3600)
val AmberContainerDark = Color(0xFF4A3000)
val OnAmberContainerDark = Color(0xFFFFD9A0)

/** Main text on dark backgrounds. */
val TextOnDark = Color(0xFFE8EDF5)
