package cl.francisco.bitacora.feature.attachments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.files.AttachmentIntents
import cl.francisco.bitacora.core.ui.components.AttachmentTile
import cl.francisco.bitacora.core.ui.components.ZoomableImage
import cl.francisco.bitacora.core.ui.components.twoLineTopBarHeight
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Attachment
import java.io.File

@Composable
fun PhotoViewerRoute(onBack: () -> Unit, viewModel: PhotoViewerViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    // The entry lost its photos meanwhile (deleted or edited elsewhere).
    LaunchedEffect(state) { if (!state.loading && state.photos.isEmpty()) onBack() }
    PhotoViewerScreen(
        state = state,
        onBack = onBack,
        onShare = { tile ->
            AttachmentIntents.share(context, tile.file, tile.mimeType, tile.displayName, resources.getString(R.string.attachment_share_title))
        },
    )
}

/** Photos at full screen, swiping between them, with pinch and double-tap zoom (RF-20). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoViewerScreen(
    state: PhotoViewerUiState,
    onBack: () -> Unit,
    onShare: (AttachmentTile) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.loading || state.photos.isEmpty()) return
    val photos = state.photos
    val pager = rememberPagerState(initialPage = state.startIndex.coerceIn(0, photos.lastIndex)) { photos.size }
    var zoomed by remember { mutableStateOf(false) }
    // A new page starts at normal size.
    LaunchedEffect(pager.currentPage) { zoomed = false }
    val current = photos[pager.currentPage.coerceIn(0, photos.lastIndex)]

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                expandedHeight = twoLineTopBarHeight(),
                title = {
                    Column {
                        Text(current.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = stringResource(R.string.photo_viewer_position, pager.currentPage + 1, photos.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { onShare(current) }) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.attachment_share, current.displayName))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pager,
                key = { photos[it].key },
                // While zoomed, one-finger drags pan the photo instead of changing page.
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val photo = photos[page]
                ZoomableImage(
                    file = photo.file,
                    contentDescription = photo.displayName,
                    onZoomedChange = { if (page == pager.currentPage) zoomed = it },
                )
            }
        }
    }
}

@Preview
@Composable
private fun PhotoViewerScreenPreview() {
    val photos = listOf("Boleta.jpg", "Taller.jpg").mapIndexed { index, name ->
        AttachmentTile(key = "saved-$index", file = File(name), displayName = name, mimeType = Attachment.MIME_JPEG, sizeBytes = 0)
    }
    BitacoraTheme(dynamicColor = false) {
        PhotoViewerScreen(state = PhotoViewerUiState(loading = false, photos = photos), onBack = {}, onShare = {})
    }
}
