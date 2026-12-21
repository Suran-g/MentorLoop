package io.github.surang.mentorloop.platform

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import java.util.Locale

/**
 * Production permission/settings launcher. Notification permission is requested through the
 * host Activity; exact-alarm, battery-optimization, app-details and OEM autostart actions open
 * the relevant system settings screen with graceful fallbacks.
 */
class AndroidPermissionActions : PermissionActions {
    override fun requestNotificationPermission(activity: Activity?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val host = activity ?: return
        runCatching {
            ActivityCompat.requestPermissions(
                host,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_POST_NOTIFICATIONS,
            )
        }
    }

    override fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        launchOrFallback(context, intent)
    }

    override fun openExactAlarmSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            appDetailsIntent(context)
        }
        launchOrFallback(context, intent)
    }

    override fun openBatteryOptimizationSettings(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        if (launch(context, direct)) return
        if (launch(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) return
        launchOrFallback(context, appDetailsIntent(context))
    }

    override fun openAppDetailsSettings(context: Context) {
        launchOrFallback(context, appDetailsIntent(context))
    }

    override fun openOemAutostartSettings(context: Context): Boolean {
        val brand = Build.MANUFACTURER.orEmpty().lowercase(Locale.ROOT)
        val candidates = when {
            brand.contains("xiaomi") || brand.contains("redmi") -> listOf(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity",
                ),
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                ),
            )

            brand.contains("huawei") || brand.contains("honor") -> listOf(
                ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
                ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
                ),
            )

            brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") -> listOf(
                ComponentName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                ),
                ComponentName(
                    "com.oppo.safe",
                    "com.oppo.safe.permission.startup.StartupAppListActivity",
                ),
            )

            brand.contains("vivo") || brand.contains("iqoo") -> listOf(
                ComponentName(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                ),
                ComponentName(
                    "com.iqoo.secure",
                    "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                ),
            )

            else -> emptyList()
        }
        candidates.forEach { component ->
            val intent = Intent().setComponent(component)
            if (launch(context, intent)) return true
        }
        return false
    }

    private fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }

    private fun launchOrFallback(context: Context, intent: Intent) {
        if (!launch(context, intent)) {
            launch(context, appDetailsIntent(context))
        }
    }

    private fun launch(context: Context, intent: Intent): Boolean =
        runCatching {
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.isSuccess

    companion object {
        const val REQUEST_POST_NOTIFICATIONS = 4101
    }
}
