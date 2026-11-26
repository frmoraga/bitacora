package cl.francisco.bitacora.feature.attachments

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.core.ui.components.AttachmentTile
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.navigation.PhotoViewerDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class PhotoViewerUiState(
    val loading: Boolean = true,
    /** The entry's photos that have their file, in the order they were added. */
    val photos: List<AttachmentTile> = emptyList(),
    /** The photo that was tapped. */
    val startIndex: Int = 0,
)

/** Full-screen photos of an entry (SPEC §10, "Visualización"). */
@HiltViewModel
class PhotoViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    attachments: AttachmentRepository,
    storage: AttachmentStorage,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<PhotoViewerDestination>()

    val uiState: StateFlow<PhotoViewerUiState> = attachments.observeByEntry(route.entryId)
        .map { list ->
            val photos = list.filterNot { it.isPdf }
                .map { AttachmentTile.saved(it, storage) }
                .filter { it.available }
            PhotoViewerUiState(
                loading = false,
                photos = photos,
                startIndex = photos.indexOfFirst { it.attachmentId == route.attachmentId }.coerceAtLeast(0),
            )
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PhotoViewerUiState())
}
