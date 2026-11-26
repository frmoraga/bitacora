package cl.francisco.bitacora.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.backup.BackupFormat
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.components.ConfirmDialog
import cl.francisco.bitacora.core.ui.dateWithRelativeText
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.BackupSummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class BackupActions(
    val onBack: () -> Unit = {},
    val onExport: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onConfirmImport: () -> Unit = {},
    val onCancelImport: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
)

@Composable
fun BackupRoute(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The system picker, Google Drive included, decides where the file goes and where it comes from.
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFormat.MIME_TYPE)) { uri ->
        uri?.let(viewModel::onExportTo)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::onImportPicked)
    }
    LaunchedEffect(state.startExport) {
        if (state.startExport) {
            viewModel.onAutoExportStarted()
            exportLauncher.launch(state.suggestedFileName)
        }
    }
    BackupScreen(
        state = state,
        actions = BackupActions(
            onBack = onBack,
            onExport = { exportLauncher.launch(state.suggestedFileName) },
            onImport = { importLauncher.launch(ZIP_TYPES) },
            onConfirmImport = viewModel::onConfirmImport,
            onCancelImport = viewModel::onCancelImport,
            onMessageShown = viewModel::onMessageShown,
        ),
    )
}

/** Some providers label a .zip in other ways; the importer checks the content anyway. */
private val ZIP_TYPES = arrayOf(BackupFormat.MIME_TYPE, "application/x-zip-compressed", "application/x-zip", "application/octet-stream")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(state: BackupUiState, actions: BackupActions, modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val message = state.message
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        snackbar.showSnackbar(resources.backupMessageText(message))
        actions.onMessageShown()
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val busy = state.working != null
            SectionTitle(stringResource(R.string.backup_export_title))
            BodyText(stringResource(R.string.backup_export_body))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Text(
                    text = stringResource(R.string.backup_export_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(16.dp),
                )
            }
            BodyText(lastBackupText(state.lastBackupAt, state.today, state.zone))
            Button(onClick = actions.onExport, enabled = !busy) { Text(stringResource(R.string.backup_export_action)) }

            HorizontalDivider()
            SectionTitle(stringResource(R.string.backup_import_title))
            BodyText(stringResource(R.string.backup_import_body))
            OutlinedButton(onClick = actions.onImport, enabled = !busy) { Text(stringResource(R.string.backup_import_action)) }

            state.working?.let { work ->
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                BodyText(stringResource(if (work == BackupWork.EXPORTING) R.string.backup_exporting else R.string.backup_importing))
            }
        }
    }

    state.pendingImport?.let { summary ->
        ConfirmDialog(
            title = stringResource(R.string.backup_import_confirm_title),
            text = stringResource(R.string.backup_import_confirm_body, LocalResources.current.backupSummaryText(summary, state.zone)),
            confirmLabel = stringResource(R.string.backup_import_action),
            onConfirm = actions.onConfirmImport,
            onDismiss = actions.onCancelImport,
        )
    }
}

@Composable
private fun lastBackupText(lastBackupAt: Instant?, today: LocalDate, zone: ZoneId): String {
    if (lastBackupAt == null) return stringResource(R.string.backup_never)
    return stringResource(R.string.backup_last, dateWithRelativeText(lastBackupAt.atZone(zone).toLocalDate(), today))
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
private fun BodyText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium)
}

/** "del 19-11-2026, con 3 elementos, 25 registros y 4 adjuntos". */
fun android.content.res.Resources.backupSummaryText(summary: BackupSummary, zone: ZoneId): String = getString(
    R.string.backup_summary,
    BitacoraFormats.shortDate(summary.exportedAt.atZone(zone).toLocalDate()),
    getQuantityString(R.plurals.backup_items, summary.items, summary.items),
    getQuantityString(R.plurals.backup_entries, summary.entries, summary.entries),
    getQuantityString(R.plurals.backup_attachments, summary.attachments, summary.attachments),
)

private fun android.content.res.Resources.backupMessageText(message: BackupMessage): String = when (message) {
    BackupMessage.Exported -> getString(R.string.backup_exported)
    BackupMessage.ExportFailed -> getString(R.string.backup_export_failed)
    is BackupMessage.Imported -> getString(R.string.backup_imported)
    BackupMessage.NewerVersion -> getString(R.string.backup_newer_version)
    BackupMessage.NotABackup -> getString(R.string.backup_not_a_backup)
    BackupMessage.Damaged -> getString(R.string.backup_damaged)
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun BackupScreenPreview() {
    BitacoraTheme(dynamicColor = false) {
        BackupScreen(
            state = BackupUiState(
                lastBackupAt = Instant.parse("2026-10-02T15:00:00Z"),
                working = BackupWork.EXPORTING,
                suggestedFileName = "bitacora-2026-11-19.zip",
                today = LocalDate.of(2026, 11, 19),
                zone = ZoneId.of("America/Santiago"),
            ),
            actions = BackupActions(),
        )
    }
}
