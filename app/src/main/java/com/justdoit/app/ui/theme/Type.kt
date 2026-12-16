package com.justdoit.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.justdoit.app.R

/**
 * Century Gothic Bold, the logo's font. Used for headings, screen titles and the app name.
 * The file isn't in Git (licensing); see the font check in app/build.gradle.kts.
 */
val CenturyGothic = FontFamily(Font(R.font.century_gothic_bold, FontWeight.Bold))

private val Default = Typography()

private fun TextStyle.heading() = inHeadingFont()

/**
 * This style in Century Gothic Bold, for headings set in the smaller title styles: group and
 * day headings, Settings sections, empty-state titles and headings inside dialogs.
 */
fun TextStyle.inHeadingFont(): TextStyle = copy(fontFamily = CenturyGothic, fontWeight = FontWeight.Bold)

/**
 * Display, headline and large title styles use Century Gothic Bold. Everything else (task
 * text, body text, labels) keeps the phone's default sans-serif for readability.
 */
val Typography = Typography(
    displayLarge = Default.displayLarge.heading(),
    displayMedium = Default.displayMedium.heading(),
    displaySmall = Default.displaySmall.heading(),
    headlineLarge = Default.headlineLarge.heading(),
    headlineMedium = Default.headlineMedium.heading(),
    headlineSmall = Default.headlineSmall.heading(),
    titleLarge = Default.titleLarge.heading(),
)
