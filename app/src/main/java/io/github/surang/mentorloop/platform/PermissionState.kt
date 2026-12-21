package io.github.surang.mentorloop.platform

/**
 * Snapshot of optional OS permissions that affect proactive supervision.
 */
interface PermissionState {
    val notificationsGranted: Boolean
    val exactAlarmsGranted: Boolean
    val batteryOptimizationIgnored: Boolean
}
