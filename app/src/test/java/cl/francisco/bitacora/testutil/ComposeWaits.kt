package cl.francisco.bitacora.testutil

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText

/** Room emits on its own threads, so screens may need a moment after a save. */
fun ComposeTestRule.waitForText(text: String, substring: Boolean = false, timeoutMillis: Long = 10_000) {
    waitUntil(timeoutMillis) { onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }
}

fun ComposeTestRule.waitForNode(matcher: SemanticsMatcher, timeoutMillis: Long = 10_000) {
    waitUntil(timeoutMillis) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}

/** A text field found by its label. */
fun textField(label: String): SemanticsMatcher = hasSetTextAction() and hasText(label)
