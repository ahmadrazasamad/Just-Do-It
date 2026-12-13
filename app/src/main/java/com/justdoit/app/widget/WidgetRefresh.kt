package com.justdoit.app.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll

/**
 * Keeps the widget current. While it's on screen the widget watches the tasks itself; the app
 * also redraws it whenever tasks or the theme change (see JustDoItApp), so a widget that wasn't
 * running picks the change up, and after a reboot or a change of time, time zone or 12/24 hours.
 * The widget shows plain dates and times, so nothing in it changes with the clock alone.
 */
object WidgetRefresh {
    private const val TAG = "WidgetRefresh"

    /** Redraws every widget on the home screen (does nothing if there's none). */
    suspend fun now(context: Context) {
        try {
            TasksWidget().updateAll(context.applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't update the widget", e)
        }
    }

    /**
     * Android 15+ shows a picture of the widget in the phone's widget list. Glance draws it
     * from example tasks; Android limits how often it can be set, so it's set once per version.
     */
    suspend fun publishPreview(context: Context) {
        if (android.os.Build.VERSION.SDK_INT < 35) return
        val prefs = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
        val version = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        if (prefs.getLong("preview_version", -1) == version) return
        try {
            val result = GlanceAppWidgetManager(context).setWidgetPreviews(TasksWidgetReceiver::class)
            if (result != GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_RATE_LIMITED) {
                prefs.edit().putLong("preview_version", version).apply()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't set the widget preview", e)
        }
    }
}

/** The widget on the home screen. Android sends it the "add / resize / remove" events. */
class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TasksWidget()
}
