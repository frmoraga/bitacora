package cl.francisco.bitacora.feature.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.BuildConfig
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.AdvanceDaysPicker
import cl.francisco.bitacora.core.ui.components.SwitchRow
import cl.francisco.bitacora.core.ui.dateWithRelativeText
import cl.francisco.bitacora.core.ui.components.TimePickerModal
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.ThemeMode
import java.time.LocalTime

data class SettingsActions(
    val onBack: () -> Unit = {},
    val onNotifyTimeChange: (LocalTime) -> Unit = {},
    val onOverdueRepeatDaysChange: (Int) -> Unit = {},
    val onDefaultAdvanceDaysChange: (Int) -> Unit = {},
    val onTestNotification: () -> Unit = {},
    val onTestResultShown: () -> Unit = {},
    val onRunCheckNow: () -> Unit = {},
    val onOpenNotificationSettings: () -> Unit = {},
    val onAllowExactAlarms: () -> Unit = {},
    val onBiometricLockChange: (Boolean) -> Unit = {},
    val onSecureScreenChange: (Boolean) -> Unit = {},
    val onOpenBackup: () -> Unit = {},
    val onThemeChange: (ThemeMode) -> Unit = {},
    val onDynamicColorChange: (Boolean) -> Unit = {},
    val onOpenCategories: () -> Unit = {},
    val onGenerateSample: () -> Unit = {},
    val onSampleShown: () -> Unit = {},
    val onAddWidget: () -> Unit = {},
    val onWidgetMessageShown: () -> Unit = {},
)

/** Settings opens from the gear of the top bar (RF-30). */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenCategories: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshAccess()
        onPauseOrDispose {}
    }
    SettingsScreen(
        state = state,
        actions = SettingsActions(
            onBack = onBack,
            onNotifyTimeChange = viewModel::onNotifyTimeChange,
            onOverdueRepeatDaysChange = viewModel::onOverdueRepeatDaysChange,
            onDefaultAdvanceDaysChange = viewModel::onDefaultAdvanceDaysChange,
            onTestNotification = viewModel::onTestNotification,
            onTestResultShown = viewModel::onTestResultShown,
            onRunCheckNow = viewModel::onRunCheckNow,
            onOpenNotificationSettings = { context.openNotificationSettings() },
            onAllowExactAlarms = { context.openExactAlarmSettings() },
            onBiometricLockChange = viewModel::onBiometricLockChange,
            onSecureScreenChange = viewModel::onSecureScreenChange,
            onOpenBackup = onOpenBackup,
            onThemeChange = viewModel::onThemeChange,
            onDynamicColorChange = viewModel::onDynamicColorChange,
            onOpenCategories = onOpenCategories,
            onGenerateSample = viewModel::onGenerateSample,
            onSampleShown = viewModel::onSampleShown,
            onAddWidget = viewModel::onAddWidget,
            onWidgetMessageShown = viewModel::onWidgetMessageShown,
        ),
        showDebugTools = BuildConfig.DEBUG,
        versionName = BuildConfig.VERSION_NAME,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    showDebugTools: Boolean,
    versionName: String,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val sentText = stringResource(R.string.settings_test_sent)
    val blockedText = stringResource(R.string.settings_test_blocked)
    LaunchedEffect(state.testResult) {
        val result = state.testResult ?: return@LaunchedEffect
        snackbar.showSnackbar(if (result == TestNotificationResult.SENT) sentText else blockedText)
        actions.onTestResultShown()
    }
    val resources = LocalResources.current
    val unsupportedText = stringResource(R.string.settings_widget_unsupported)
    LaunchedEffect(state.widgetUnsupported) {
        if (!state.widgetUnsupported) return@LaunchedEffect
        snackbar.showSnackbar(unsupportedText)
        actions.onWidgetMessageShown()
    }
    LaunchedEffect(state.sampleGenerated) {
        val count = state.sampleGenerated ?: return@LaunchedEffect
        snackbar.showSnackbar(resources.getQuantityString(R.plurals.settings_sample_generated, count, count))
        actions.onSampleShown()
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.loading) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_section_notices))
            if (!state.notificationsEnabled) {
                WarningCard(
                    text = stringResource(R.string.settings_notifications_off),
                    action = stringResource(R.string.action_open_notification_settings),
                    onAction = actions.onOpenNotificationSettings,
                )
            }
            if (!state.exactAlarmsAllowed) {
                WarningCard(
                    text = stringResource(R.string.settings_exact_alarms_off),
                    action = stringResource(R.string.action_allow_exact_alarms),
                    onAction = actions.onAllowExactAlarms,
                )
            }
            NotifyTimeRow(state.settings.notifyTime, actions.onNotifyTimeChange)
            OverdueRepeatPicker(state.settings.overdueRepeatDays, actions.onOverdueRepeatDaysChange)
            AdvanceDaysPicker(
                selected = state.settings.defaultAdvanceDays,
                onSelect = actions.onDefaultAdvanceDaysChange,
                title = stringResource(R.string.settings_default_advance),
            )
            Button(onClick = actions.onTestNotification) { Text(stringResource(R.string.settings_test_notification)) }
            if (showDebugTools) {
                OutlinedButton(onClick = actions.onRunCheckNow) { Text(stringResource(R.string.settings_run_check_now)) }
                OutlinedButton(onClick = actions.onGenerateSample, enabled = !state.generatingSample) {
                    Text(stringResource(R.string.settings_generate_sample))
                }
            }

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_privacy))
            SwitchRow(
                text = stringResource(R.string.settings_lock),
                supportingText = stringResource(
                    if (state.lockAvailable) R.string.settings_lock_hint else R.string.settings_lock_unavailable,
                ),
                checked = state.settings.biometricLock,
                onCheckedChange = actions.onBiometricLockChange,
                // Off can always be chosen; on needs a screen lock on the phone.
                enabled = state.lockAvailable || state.settings.biometricLock,
            )
            SwitchRow(
                text = stringResource(R.string.settings_secure_screen),
                supportingText = stringResource(R.string.settings_secure_screen_hint),
                checked = state.settings.secureScreen,
                onCheckedChange = actions.onSecureScreenChange,
            )

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_appearance))
            ThemePicker(state.settings.theme, actions.onThemeChange)
            val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            SwitchRow(
                text = stringResource(R.string.settings_dynamic_color),
                supportingText = stringResource(
                    if (dynamicAvailable) R.string.settings_dynamic_color_hint else R.string.settings_dynamic_color_unavailable,
                ),
                checked = state.settings.dynamicColor && dynamicAvailable,
                onCheckedChange = actions.onDynamicColorChange,
                enabled = dynamicAvailable,
            )

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_categories))
            NavigationRow(stringResource(R.string.settings_categories_row), onClick = actions.onOpenCategories)

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_widget))
            NavigationRow(stringResource(R.string.settings_add_widget), onClick = actions.onAddWidget)

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_backup))
            BackupRow(state, actions.onOpenBackup)

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_about))
            Text(stringResource(R.string.settings_version, versionName), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** "Como el teléfono", "Claro" or "Oscuro" (RF-30). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemePicker(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.settings_theme),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            THEME_OPTIONS.forEach { (mode, label) ->
                FilterChip(selected = mode == selected, onClick = { onSelect(mode) }, label = { Text(stringResource(label)) })
            }
        }
    }
}

private val THEME_OPTIONS = listOf(
    ThemeMode.SYSTEM to R.string.theme_system,
    ThemeMode.LIGHT to R.string.theme_light,
    ThemeMode.DARK to R.string.theme_dark,
)

@Composable
private fun NavigationRow(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
    )
}

@Composable
private fun BackupRow(state: SettingsUiState, onOpenBackup: () -> Unit) {
    val last = state.settings.lastBackupAt
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpenBackup)
            .padding(vertical = 8.dp),
    ) {
        Text(stringResource(R.string.settings_backup_row), style = MaterialTheme.typography.bodyLarge)
        Text(
            text = if (last == null) {
                stringResource(R.string.backup_never)
            } else {
                stringResource(R.string.backup_last, dateWithRelativeText(last.atZone(state.zone).toLocalDate(), state.today))
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun NotifyTimeRow(time: LocalTime, onChange: (LocalTime) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = { picking = true })
            .padding(vertical = 8.dp),
    ) {
        Text(stringResource(R.string.settings_notify_time), style = MaterialTheme.typography.bodyLarge)
        Text(
            text = stringResource(R.string.settings_notify_time_value, BitacoraFormats.time(time)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (picking) {
        TimePickerModal(
            initial = time,
            onConfirm = {
                onChange(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/** Days between repeated overdue notices; 0 means "no repetir" (SPEC §6). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverdueRepeatPicker(selected: Int, onSelect: (Int) -> Unit) {
    val options = (OVERDUE_REPEAT_OPTIONS + selected).distinct().sorted()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.settings_overdue_repeat),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { days ->
                FilterChip(
                    selected = days == selected,
                    onClick = { onSelect(days) },
                    label = {
                        Text(
                            if (days == 0) {
                                stringResource(R.string.settings_overdue_no_repeat)
                            } else {
                                pluralStringResource(R.plurals.settings_overdue_every, days, days)
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun WarningCard(text: String, action: String, onAction: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

private val OVERDUE_REPEAT_OPTIONS = listOf(0, 1, 3, 7, 14)

/** The app's notification settings, to turn them back on (RF-26). */
fun Context.openNotificationSettings() {
    startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/** Android 12: exact alarms can be revoked; this screen grants them again (SPEC §8). */
private fun Context.openExactAlarmSettings() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    startActivity(
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:$packageName".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun SettingsScreenPreview() {
    BitacoraTheme(dynamicColor = false) {
        SettingsScreen(
            state = SettingsUiState(loading = false, notificationsEnabled = false),
            actions = SettingsActions(),
            showDebugTools = true,
            versionName = "0.1.0",
        )
    }
}
