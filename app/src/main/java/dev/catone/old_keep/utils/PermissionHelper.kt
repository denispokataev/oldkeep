package dev.catone.old_keep.utils

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** Helper for requesting notification and alarm permissions. */
object PermissionHelper {

    private const val TAG = "PermissionHelper"

    const val NOTIFICATION_PERMISSION_REQUEST = 1001
    const val ALARM_PERMISSION_REQUEST = 1002

    /** Check if notification permission is granted. */
    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true // Not required on older versions
    }

    /**
     * Check if exact alarm permission is granted. Note: canScheduleExactAlarms only available on
     * Android 12+ (API 31+)
     */
    fun hasAlarmPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ can check permission
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE)
            if (alarmManager != null && Build.VERSION.SDK_INT >= 31) {
                try {
                    val method = alarmManager.javaClass.getMethod("canScheduleExactAlarms")
                    return method.invoke(alarmManager) as? Boolean ?: true
                } catch (e: Exception) {
                    Log.w(
                        TAG,
                        "Failed to check canScheduleExactAlarms via reflection, assuming true",
                        e,
                    )
                    return true
                }
            }
            return true
        }
        return true // Not required on older versions
    }

    /** Request notification permission. */
    fun requestNotificationPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_PERMISSION_REQUEST,
            )
        }
    }

    /** Open settings for alarm permission. */
    fun openAlarmPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent =
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            context.startActivity(intent)
        }
    }

    /** Open app settings for manual permission grant. */
    fun openAppSettings(context: Context) {
        val intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        context.startActivity(intent)
    }

    /** Get permission status message. */
    fun getPermissionStatus(hasNotification: Boolean, hasAlarm: Boolean): String {
        val status = mutableListOf<String>()
        if (hasNotification) status.add("Notifications: OK")
        else status.add("Notifications: Denied")
        if (hasAlarm) status.add("Alarms: OK") else status.add("Alarms: Denied")
        return status.joinToString(" | ")
    }
}
