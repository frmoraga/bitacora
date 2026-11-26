package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImage
import java.io.File

/**
 * A photo that zooms with two fingers or a double tap and pans while zoomed (RF-20). At normal
 * size one-finger drags are left alone, so a pager around it can swipe between photos.
 */
@Composable
fun ZoomableImage(
    file: File,
    contentDescription: String?,
    onZoomedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val latestOnZoomedChange by rememberUpdatedState(onZoomedChange)

    fun clamp(value: Offset, atScale: Float): Offset {
        val maxX = size.width * (atScale - 1) / 2
        val maxY = size.height * (atScale - 1) / 2
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    fun zoomTo(newScale: Float, newOffset: Offset) {
        val wasZoomed = scale > 1f
        scale = newScale.coerceIn(1f, MAX_SCALE)
        offset = if (scale == 1f) Offset.Zero else clamp(newOffset, scale)
        if (wasZoomed != scale > 1f) latestOnZoomedChange(scale > 1f)
    }

    AsyncImage(
        model = file,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { if (scale > 1f) zoomTo(1f, Offset.Zero) else zoomTo(DOUBLE_TAP_SCALE, Offset.Zero) },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1f) {
                            zoomTo(scale * event.calculateZoom(), offset + event.calculatePan())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2.5f
