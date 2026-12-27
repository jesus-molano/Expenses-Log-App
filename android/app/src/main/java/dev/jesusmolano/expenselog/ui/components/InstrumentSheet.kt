package dev.jesusmolano.expenselog.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsControllerCompat
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import kotlinx.coroutines.launch

private object SheetLayer

/**
 * Hoja inferior mate de Instrumento de Bolsillo (adaptada de `alisio-launcher`):
 * asa funcional, barrera de scroll, gesto atrás predictivo y soporte para dos alturas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstrumentSheet(
    onDismiss: () -> Unit,
    expanded: Boolean = true,
    onBack: (() -> Unit)? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    dismissFromContent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = expanded)
    val scope = rememberCoroutineScope()
    val back = rememberBackFollow()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val policy = if (dismissFromContent) SheetDismissPolicy.CONTENT_FROM_TOP else SheetDismissPolicy.HANDLE_AND_HEADER_ONLY

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        modifier = Modifier.followBack(back, SheetLayer, SHEET_BACK_FADE),
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = false,
            isAppearanceLightStatusBars = palette.isLight,
            isAppearanceLightNavigationBars = palette.isLight,
        ),
        shape = RoundedCornerShape(topStart = palette.radiusSheet, topEnd = palette.radiusSheet),
        containerColor = palette.surface,
        contentColor = palette.textPrimary,
        scrimColor = Color.Black.copy(alpha = if (palette.isLight) 0.28f else 0.56f),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = palette.borderHairline.copy(alpha = 0.6f),
                ) {
                    Spacer(Modifier.size(0.5.dp))
                }
                Box(
                    Modifier
                        .padding(top = 12.dp, bottom = 12.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .background(palette.borderControl, CircleShape),
                )
            }
        },
    ) {
        val undo = LocalUndo.current
        val sheetView = LocalView.current
        // Material3 1.4.0 no reaplica el modo de iconos del sistema en el Dialog al cambiar de tema en vivo.
        if (!sheetView.isInEditMode) {
            LaunchedEffect(palette.isLight) {
                val dialogWindow = (sheetView.parent as? DialogWindowProvider)?.window
                if (dialogWindow != null) {
                    WindowInsetsControllerCompat(dialogWindow, sheetView).apply {
                        isAppearanceLightStatusBars = palette.isLight
                        isAppearanceLightNavigationBars = palette.isLight
                    }
                }
            }
        }
        FollowingBackHandler(back, layer = { SheetLayer }) {
            val step = onBack
            if (step != null) {
                step()
                back.settle()
            } else {
                scope.launch { state.hide() }.invokeOnCompletion { currentOnDismiss() }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                header?.invoke(this)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .sheetScrollBarrier(policy),
                    content = content,
                )
            }
            // M8: muestra UndoBar dentro de la ventana de la hoja para que nunca quede oculto detrás.
            UndoBar(
                state = undo,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            )
        }
    }
}

@Composable
fun SheetTitle(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    showDivider: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = if (onBack != null) 8.dp else 20.dp, end = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Volver",
                        tint = palette.textPrimary,
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) trailing()
        }
        if (showDivider) {
            InstrumentDivider()
        }
    }
}

@Composable
fun InstrumentDivider(
    modifier: Modifier = Modifier,
    subtle: Boolean = false,
) {
    val palette = LocalInstrumentPalette.current
    HorizontalDivider(
        modifier = modifier,
        thickness = palette.dividerThickness,
        color = palette.borderHairline.copy(
            alpha = if (subtle) palette.dividerAlpha * 0.55f else palette.dividerAlpha,
        ),
    )
}
