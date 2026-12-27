package dev.jesusmolano.expenselog.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.data.UndoTicket
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val UNDO_MILLIS = 6_000L
private const val INFORM_MILLIS = 3_500L

@Stable
class UndoState internal constructor(
    private val scope: CoroutineScope,
    private val accessibility: AccessibilityManager?,
) {
    internal val host = SnackbarHostState()
    private var showing: Job? = null

    fun show(ticket: UndoTicket) = show(ticket.message, "Deshacer", ticket.undo, UNDO_MILLIS)

    fun show(message: String, onUndo: () -> Unit) = show(message, "Deshacer", onUndo, UNDO_MILLIS)

    fun inform(message: String) = show(message, null, {}, INFORM_MILLIS)

    private fun show(message: String, action: String?, onAction: () -> Unit, millis: Long) {
        showing?.cancel()
        showing = scope.launch {
            val timeout = accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = millis,
                containsText = true,
                containsControls = action != null,
            ) ?: millis
            val result = withTimeoutOrNull(timeout) {
                host.showSnackbar(message, action, duration = SnackbarDuration.Indefinite)
            }
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

@Composable
fun rememberUndoState(): UndoState {
    val scope = rememberCoroutineScope()
    val accessibility = LocalAccessibilityManager.current
    return remember(scope, accessibility) { UndoState(scope, accessibility) }
}

val LocalUndo = staticCompositionLocalOf<UndoState> { error("Falta UndoState") }

@Composable
fun UndoBar(state: UndoState, modifier: Modifier = Modifier) {
    val palette = LocalInstrumentPalette.current
    SnackbarHost(state.host, modifier) { data ->
        Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            shape = RoundedCornerShape(palette.radiusBase),
            color = palette.surfaceVariant,
            border = BorderStroke(1.dp, palette.borderControl),
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                data.visuals.actionLabel?.let { label ->
                    TextButton(
                        onClick = data::performAction,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = label,
                            color = palette.accentText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
