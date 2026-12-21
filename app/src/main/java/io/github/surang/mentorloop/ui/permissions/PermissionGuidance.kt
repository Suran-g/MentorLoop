package io.github.surang.mentorloop.ui.permissions

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialDialogSurface
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import java.util.Locale

private data class PermissionSnapshot(
    val notificationsGranted: Boolean,
    val exactAlarmsGranted: Boolean,
    val batteryOptimizationIgnored: Boolean,
)

private enum class OemBrand(val label: String) {
    Xiaomi("小米 / Redmi"),
    Huawei("华为 / 荣耀"),
    Oppo("OPPO / 一加 / realme"),
    Vivo("vivo / iQOO"),
    Other("其他"),
}

/**
 * Shared permission and background guidance UI used by onboarding and Settings. Each optional
 * permission explains why it is needed, what degrades if denied, shows live status, and offers
 * request / settings / re-check actions through the container's permission boundary.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionGuidanceItems(
    container: AppContainer,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshToken by remember { mutableIntStateOf(0) }
    var showOemGuide by remember { mutableStateOf(false) }
    var lastSnapshot by remember {
        mutableStateOf(
            PermissionSnapshot(
                notificationsGranted = container.permissions.notificationsGranted,
                exactAlarmsGranted = container.permissions.exactAlarmsGranted,
                batteryOptimizationIgnored = container.permissions.batteryOptimizationIgnored,
            ),
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshToken += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snapshot = remember(refreshToken) {
        PermissionSnapshot(
            notificationsGranted = container.permissions.notificationsGranted,
            exactAlarmsGranted = container.permissions.exactAlarmsGranted,
            batteryOptimizationIgnored = container.permissions.batteryOptimizationIgnored,
        )
    }
    LaunchedEffect(snapshot) {
        if (snapshot != lastSnapshot) {
            lastSnapshot = snapshot
            runCatching { container.supervisionEngine.onPermissionsChanged() }
        }
    }

    val requestNotifications = {
        container.permissionActions.requestNotificationPermission(context.findActivity())
        refreshToken += 1
        Unit
    }
    val openNotificationSettings = {
        container.permissionActions.openNotificationSettings(context)
        refreshToken += 1
        Unit
    }
    val openExactAlarmSettings = {
        container.permissionActions.openExactAlarmSettings(context)
        refreshToken += 1
        Unit
    }
    val openBatterySettings = {
        container.permissionActions.openBatteryOptimizationSettings(context)
        refreshToken += 1
        Unit
    }

    Column(modifier = modifier.fillMaxWidth()) {
        PermissionBlock(
            title = stringResource(R.string.permission_notifications_title),
            status = stringResource(
                if (snapshot.notificationsGranted) {
                    R.string.permission_notifications_granted
                } else {
                    R.string.permission_notifications_denied
                },
            ),
            granted = snapshot.notificationsGranted,
            why = stringResource(R.string.permission_notifications_why),
            degrade = stringResource(R.string.permission_notifications_degrade),
            actions = {
                if (!snapshot.notificationsGranted) {
                    PermissionAction(
                        text = stringResource(R.string.permission_action_request_notifications),
                        testTag = MentorLoopTestTags.permissionNotificationsRequestTag(testTagPrefix),
                        emphasized = true,
                        onClick = requestNotifications,
                    )
                }
                PermissionAction(
                    text = stringResource(R.string.permission_action_system_settings),
                    testTag = MentorLoopTestTags.permissionNotificationsSettingsTag(testTagPrefix),
                    onClick = openNotificationSettings,
                )
                PermissionAction(
                    text = stringResource(R.string.permission_action_recheck),
                    testTag = MentorLoopTestTags.permissionNotificationsRecheckTag(testTagPrefix),
                    onClick = { refreshToken += 1 },
                )
            },
        )
        Hairline()
        PermissionBlock(
            title = stringResource(R.string.permission_exact_title),
            status = stringResource(
                if (snapshot.exactAlarmsGranted) {
                    R.string.permission_exact_granted
                } else {
                    R.string.permission_exact_denied
                },
            ),
            granted = snapshot.exactAlarmsGranted,
            why = stringResource(R.string.permission_exact_why),
            degrade = stringResource(R.string.permission_exact_degrade),
            actions = {
                if (!snapshot.exactAlarmsGranted) {
                    PermissionAction(
                        text = stringResource(R.string.permission_action_grant_exact),
                        testTag = MentorLoopTestTags.permissionExactRequestTag(testTagPrefix),
                        emphasized = true,
                        onClick = openExactAlarmSettings,
                    )
                }
                PermissionAction(
                    text = stringResource(R.string.permission_action_recheck),
                    testTag = MentorLoopTestTags.permissionExactRecheckTag(testTagPrefix),
                    onClick = { refreshToken += 1 },
                )
            },
        )
        Hairline()
        PermissionBlock(
            title = stringResource(R.string.permission_battery_title),
            status = stringResource(
                if (snapshot.batteryOptimizationIgnored) {
                    R.string.permission_battery_granted
                } else {
                    R.string.permission_battery_denied
                },
            ),
            granted = snapshot.batteryOptimizationIgnored,
            why = stringResource(R.string.permission_battery_why),
            degrade = stringResource(R.string.permission_battery_degrade),
            actions = {
                if (!snapshot.batteryOptimizationIgnored) {
                    PermissionAction(
                        text = stringResource(R.string.permission_action_grant_battery),
                        testTag = MentorLoopTestTags.permissionBatteryRequestTag(testTagPrefix),
                        onClick = openBatterySettings,
                    )
                }
                PermissionAction(
                    text = stringResource(R.string.permission_action_recheck),
                    testTag = MentorLoopTestTags.permissionBatteryRecheckTag(testTagPrefix),
                    onClick = { refreshToken += 1 },
                )
                PermissionAction(
                    text = stringResource(R.string.permission_oem_guide_title),
                    testTag = MentorLoopTestTags.permissionOemGuideTag(testTagPrefix),
                    onClick = { showOemGuide = true },
                )
            },
        )
        Hairline()
        Text(
            text = stringResource(R.string.permission_oem_local_limitation),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
            modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.md),
        )
    }

    if (showOemGuide) {
        OemGuideDialog(
            container = container,
            testTagPrefix = testTagPrefix,
            onDismiss = { showOemGuide = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionBlock(
    title: String,
    status: String,
    granted: Boolean,
    why: String,
    degrade: String,
    actions: @Composable () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.lg),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = status,
                style = MentorTextStyles.eyebrow,
                color = if (granted) colors.inkMuted else colors.accent,
            )
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = why,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = degrade,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            actions()
        }
    }
}

@Composable
private fun PermissionAction(
    text: String,
    testTag: String,
    emphasized: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(MentorShapes.sm)
            .testTag(testTag)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (emphasized) colors.accent else colors.inkMuted,
        )
    }
}

@Composable
private fun OemGuideDialog(
    container: AppContainer,
    testTagPrefix: String,
    onDismiss: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val context = LocalContext.current
    val brand = remember {
        detectOemBrand(Build.MANUFACTURER.orEmpty())
    }
    EditorialDialogSurface(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(MentorLoopTestTags.permissionOemGuideTag("$testTagPrefix-dialog")),
    ) {
        Text(
            text = stringResource(R.string.permission_section_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.permission_oem_guide_title),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.permission_oem_guide_body),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = if (brand == OemBrand.Other) {
                stringResource(R.string.permission_oem_unknown_brand)
            } else {
                stringResource(R.string.permission_oem_current_brand, brand.label)
            },
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        listOf(
            R.string.permission_oem_xiaomi,
            R.string.permission_oem_huawei,
            R.string.permission_oem_oppo,
            R.string.permission_oem_vivo,
            R.string.permission_oem_generic,
        ).forEach { messageRes ->
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkMuted,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.permission_oem_local_limitation),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
        Spacer(Modifier.height(spacing.lg))
        EditorialButton(
            text = stringResource(R.string.permission_action_open_autostart),
            onClick = {
                val opened = runCatching {
                    container.permissionActions.openOemAutostartSettings(context)
                }.getOrDefault(false)
                if (!opened) {
                    container.permissionActions.openAppDetailsSettings(context)
                }
            },
            style = EditorialButtonStyle.Secondary,
            modifier = Modifier.fillMaxWidth(),
            testTag = "$testTagPrefix-oem-open-autostart",
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.permission_action_open_app_details),
            onClick = { container.permissionActions.openAppDetailsSettings(context) },
            style = EditorialButtonStyle.Quiet,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.action_got_it),
            onClick = onDismiss,
            style = EditorialButtonStyle.Primary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun detectOemBrand(manufacturer: String): OemBrand {
    val normalized = manufacturer.lowercase(Locale.ROOT)
    return when {
        normalized.contains("xiaomi") || normalized.contains("redmi") -> OemBrand.Xiaomi
        normalized.contains("huawei") || normalized.contains("honor") -> OemBrand.Huawei
        normalized.contains("oppo") || normalized.contains("realme") ||
            normalized.contains("oneplus") -> OemBrand.Oppo

        normalized.contains("vivo") || normalized.contains("iqoo") -> OemBrand.Vivo
        else -> OemBrand.Other
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
