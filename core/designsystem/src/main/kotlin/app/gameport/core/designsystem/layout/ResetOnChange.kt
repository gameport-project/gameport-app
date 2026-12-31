package app.gameport.core.designsystem.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Sends a list back to its top when what it shows changes ([shape] says what: tab, search, filters, order). The first composition, and the return to the page from another
 * one, keep the place the list was at.
 */
@Composable
fun ResetOnChange(shape: String, reset: suspend () -> Unit) {
    var seenShape by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(shape) {
        if (seenShape != null && seenShape != shape) reset()
        seenShape = shape
    }
}
