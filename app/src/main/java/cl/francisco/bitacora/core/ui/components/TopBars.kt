package cl.francisco.bitacora.core.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/**
 * Height of a top bar whose title has two lines (the screen and its item). The standard 64 dp cuts
 * the second line at large font sizes, so it grows with the font scale (section 9: text legible
 * at 200%).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun twoLineTopBarHeight(): Dp = TopAppBarDefaults.TopAppBarExpandedHeight * LocalDensity.current.fontScale.coerceAtLeast(1f)
