package io.github.surang.mentorloop.platform

import android.app.Activity
import android.content.Context

/**
 * Side-effect boundary for optional supervision permission prompts and settings deep links.
 * Production launches OS permission/settings surfaces; test containers inject a fake that can
 * mutate [PermissionState] synchronously so UI behavior is deterministic.
 */
interface PermissionActions {
    fun requestNotificationPermission(activity: Activity?)

    fun openNotificationSettings(context: Context)

    fun openExactAlarmSettings(context: Context)

    fun openBatteryOptimizationSettings(context: Context)

    fun openAppDetailsSettings(context: Context)

    /** Attempts to open an OEM-specific autostart/battery screen. Returns true if launched. */
    fun openOemAutostartSettings(context: Context): Boolean
}
