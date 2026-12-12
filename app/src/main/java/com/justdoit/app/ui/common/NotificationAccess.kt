package com.justdoit.app.ui.common

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.justdoit.app.reminders.ReminderNotifications
import com.justdoit.app.data.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Whether notifications are allowed, re-checked each time the screen comes back. */
class NotificationAccess(val enabled: Boolean, val turnOn: () -> Unit)

/**
 * The notification state plus a "turn on" action: Android's permission dialog while Android
 * still shows it, otherwise the app's notification settings (after two refusals Android stops
 * showing the dialog, and when notifications are switched off there, only settings can help).
 */
@Composable
fun rememberNotificationAccess(settings: SettingsStore, onAnswered: () -> Unit = {}): NotificationAccess {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val check = { ReminderNotifications(context.applicationContext).enabled() }
    var enabled by remember { mutableStateOf(check()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { enabled = check() }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        enabled = check()
        onAnswered()
    }
    val turnOn: () -> Unit = {
        scope.launch {
            val permissionMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            val canAsk = permissionMissing && (
                settings.notificationRequests.first() == 0 ||
                    activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
                )
            if (canAsk) {
                settings.countNotificationRequest()
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openNotificationSettings(context)
                onAnswered()
            }
        }
    }
    return NotificationAccess(enabled, turnOn)
}

/** The system screen with this app's notification settings. */
fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        openAppInfo(context)
    }
}

/** The system "App info" screen for this app (Battery is one tap from there). */
fun openAppInfo(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/** Battery usage is "Unrestricted": Android doesn't put the app to sleep. */
@Composable
fun rememberBatteryUnrestricted(): Boolean {
    val context = LocalContext.current
    val check = {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
    var unrestricted by remember { mutableStateOf(check()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { unrestricted = check() }
    return unrestricted
}
