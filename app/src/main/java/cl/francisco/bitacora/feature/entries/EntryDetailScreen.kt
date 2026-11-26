package cl.francisco.bitacora.feature.entries

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.files.AttachmentIntents
import cl.francisco.bitacora.core.ui.clpText
import cl.francisco.bitacora.core.ui.components.AttachmentThumbnail
import cl.francisco.bitacora.core.ui.components.AttachmentTile
import cl.francisco.bitacora.core.ui.components.CenteredMessage
import cl.francisco.bitacora.core.ui.components.ConfirmDialog
import cl.francisco.bitacora.core.ui.components.EmojiAvatar
import cl.francisco.bitacora.core.ui.dateWithRelativeText
import cl.francisco.bitacora.core.ui.fileSizeTextOf
import cl.francisco.bitacora.core.ui.meterFieldLabelOf
import cl.francisco.bitacora.core.ui.meterTextOf
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Entry
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun EntryDetailRoute(
    onBack: () -> Unit,
    onEdit: (itemId: Long, entryId: Long) -> Unit,
    onOpenPhoto: (entryId: Long, attachmentId: Long) -> Unit,
    viewModel: EntryDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.closed) { if (state.closed) onBack() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    EntryDetailScreen(
        state = state,
        onBack = onBack,
        onEdit = onEdit,
        onShare = { details ->
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, resources.entryShareText(details))
            context.startActivity(Intent.createChooser(send, resources.getString(R.string.entry_share_title)))
        },
        onDeleteRequest = viewModel::onDeleteRequest,
        onDeleteConfirm = viewModel::onDeleteConfirm,
        onDeleteDismiss = viewModel::onDeleteDismiss,
        snackbarHostState = snackbar,
        onOpenAttachment = { tile ->
            val attachmentId = tile.attachmentId
            when {
                !tile.isPdf && attachmentId != null -> state.details?.let { onOpenPhoto(it.entry.id, attachmentId) }
                // PDFs open in the system app (SPEC §10).
                !AttachmentIntents.open(context, tile.file, tile.mimeType) ->
                    scope.launch { snackbar.showSnackbar(resources.getString(R.string.attachment_no_pdf_app)) }
            }
        },
        onShareAttachment = { tile ->
            AttachmentIntents.share(context, tile.file, tile.mimeType, tile.displayName, resources.getString(R.string.attachment_share_title))
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDetailScreen(
    state: EntryDetailUiState,
    onBack: () -> Unit,
    onEdit: (Long, Long) -> Unit,
    onShare: (EntryDetails) -> Unit,
    onDeleteRequest: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenAttachment: (AttachmentTile) -> Unit = {},
    onShareAttachment: (AttachmentTile) -> Unit = {},
) {
    val details = state.details
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { if (details != null) Text(details.taskName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (details != null) {
                        IconButton(onClick = { onShare(details) }) {
                            Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_share))
                        }
                        IconButton(onClick = { onEdit(details.entry.itemId, details.entry.id) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        IconButton(onClick = onDeleteRequest) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        when {
            state.loading -> Unit
            details == null -> CenteredMessage(
                text = stringResource(R.string.entry_not_found),
                modifier = Modifier.padding(innerPadding),
            )
            else -> EntryContent(details, state.today, onOpenAttachment, onShareAttachment, Modifier.padding(innerPadding))
        }
    }

    if (state.confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.entry_delete_title),
            text = stringResource(R.string.cannot_undo),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = onDeleteConfirm,
            onDismiss = onDeleteDismiss,
        )
    }
}

@Composable
private fun EntryContent(
    details: EntryDetails,
    today: LocalDate,
    onOpenAttachment: (AttachmentTile) -> Unit,
    onShareAttachment: (AttachmentTile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entry = details.entry
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiAvatar(details.itemEmoji, size = 48.dp)
            Column(modifier = Modifier.padding(start = 16.dp)) {
                Text(
                    text = details.taskName,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = details.itemName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        LabeledValue(stringResource(R.string.entry_field_date), dateWithRelativeText(entry.date, today))
        entry.description?.let { LabeledValue(stringResource(R.string.entry_field_description), it) }
        entry.outcome?.let { LabeledValue(stringResource(R.string.entry_field_outcome), it) }
        entry.place?.let { LabeledValue(stringResource(R.string.entry_field_place), it) }
        entry.costClp?.let { LabeledValue(stringResource(R.string.entry_field_cost), clpText(it)) }
        details.meter?.let { LabeledValue(meterFieldLabelOf(details.meterUnit), meterTextOf(it, details.meterUnit)) }
        if (details.attachments.isNotEmpty()) AttachmentsBlock(details.attachments, onOpenAttachment, onShareAttachment)
    }
}

/** Photo thumbnails open the viewer; PDFs open in the system app and can be shared (RF-11, RF-20). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentsBlock(
    attachments: List<AttachmentTile>,
    onOpen: (AttachmentTile) -> Unit,
    onShare: (AttachmentTile) -> Unit,
) {
    Column(modifier = Modifier.padding(top = 20.dp)) {
        Text(
            text = stringResource(R.string.entry_field_attachments),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        val photos = attachments.filterNot { it.isPdf }
        if (photos.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                photos.forEach { tile ->
                    val label = stringResource(R.string.attachment_open_photo, tile.displayName)
                    AttachmentThumbnail(
                        tile = tile,
                        modifier = Modifier
                            .size(PHOTO_SIZE)
                            .clickable(enabled = tile.available, role = Role.Image) { onOpen(tile) }
                            .semantics { contentDescription = label },
                    )
                }
            }
        }
        attachments.filter { it.isPdf }.forEach { tile -> PdfRow(tile, onOpen, onShare) }
        if (attachments.any { !it.available }) {
            Text(
                text = stringResource(R.string.attachment_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun PdfRow(tile: AttachmentTile, onOpen: (AttachmentTile) -> Unit, onShare: (AttachmentTile) -> Unit) {
    ListItem(
        onClick = { onOpen(tile) },
        enabled = tile.available,
        leadingContent = { AttachmentThumbnail(tile, modifier = Modifier.size(PDF_THUMBNAIL_SIZE)) },
        supportingContent = { Text(fileSizeTextOf(tile.sizeBytes)) },
        trailingContent = {
            IconButton(onClick = { onShare(tile) }, enabled = tile.available) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.attachment_share, tile.displayName))
            }
        },
    ) {
        Text(tile.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private val PHOTO_SIZE = 96.dp
private val PDF_THUMBNAIL_SIZE = 48.dp

@Composable
private fun LabeledValue(label: String, value: String) {
    Column(modifier = Modifier.padding(top = 20.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
    }
}

@Preview(showBackground = true)
@Composable
private fun EntryDetailScreenPreview() {
    val today = LocalDate.of(2026, 11, 19)
    BitacoraTheme(dynamicColor = false) {
        EntryDetailScreen(
            state = EntryDetailUiState(
                loading = false,
                details = EntryDetails(
                    entry = Entry(
                        id = 1,
                        itemId = 1,
                        taskId = 1,
                        date = today.minusDays(3),
                        description = "Repuesto original",
                        outcome = "Sin filtraciones",
                        place = "Ferretería del barrio",
                        costClp = 12_990,
                    ),
                    itemName = "Filtro de ducha",
                    itemEmoji = "🚿",
                    taskName = "Cambio de filtro",
                    meter = 45_400,
                    meterUnit = "km",
                ),
                today = today,
            ),
            onBack = {},
            onEdit = { _, _ -> },
            onShare = {},
            onDeleteRequest = {},
            onDeleteConfirm = {},
            onDeleteDismiss = {},
        )
    }
}
