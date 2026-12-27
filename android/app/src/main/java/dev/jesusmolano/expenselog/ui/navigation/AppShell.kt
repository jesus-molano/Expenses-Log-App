package dev.jesusmolano.expenselog.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.UndoBar
import dev.jesusmolano.expenselog.ui.components.UndoState
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle

enum class AppTab(val label: String, val icon: ImageVector) {
    MES("Mes", Icons.Filled.CalendarMonth),
    AHORRO("Ahorro", Icons.Filled.Savings),
    PREVISION("Previsión", Icons.AutoMirrored.Filled.ShowChart),
}

/**
 * Contenedor principal con 3 pestañas (`Mes`, `Ahorro`, `Previsión`), cabecera compactable al
 * desplazar en `Ahorro` y `Previsión` (`Mes` usa cabecera flotante propia con `showDefaultTopBar = false`),
 * botón de Ajustes y barra global `UndoBar`.
 */
@Composable
fun AppShell(
    activeTab: AppTab,
    compactHeaderVisible: Boolean,
    compactHeaderValue: String,
    undoState: UndoState,
    onSelectTab: (AppTab) -> Unit,
    onOpenSettings: () -> Unit,
    onFabClick: () -> Unit,
    showDefaultTopBar: Boolean = true,
    content: @Composable (AppTab) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = palette.bg,
        // `topBar` y `bottomBar` ya aplican sus propios insets: evita el doble espaciado.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AnimatedVisibility(
                visible = showDefaultTopBar,
                enter = if (animationsOn) {
                    fadeIn(InstrumentMotion.fast()) + expandVertically(InstrumentMotion.fast())
                } else {
                    EnterTransition.None
                },
                exit = if (animationsOn) {
                    fadeOut(InstrumentMotion.exit()) + shrinkVertically(InstrumentMotion.exit())
                } else {
                    ExitTransition.None
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.bg)
                        .statusBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(start = 20.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = activeTab.label,
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.textPrimary,
                            )
                            AnimatedVisibility(visible = compactHeaderVisible) {
                                Text(
                                    text = compactHeaderValue,
                                    style = MonoBodyStyle,
                                    color = palette.accentText,
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Ajustes",
                                tint = palette.textSecondary,
                            )
                        }
                    }
                    InstrumentDivider()
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .navigationBarsPadding(),
            ) {
                InstrumentDivider()
                BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(64.dp)) {
                    val tabWidth = maxWidth / AppTab.entries.size
                    val targetX = tabWidth * activeTab.ordinal
                    val indicatorX by animateDpAsState(
                        targetValue = targetX,
                        animationSpec = if (animationsOn) InstrumentMotion.move() else InstrumentMotion.fast(),
                        label = "tabIndicator",
                    )
                    // Indicador superior minimalista sobre `offset`.
                    Box(
                        modifier = Modifier
                            .offset(x = (if (animationsOn) indicatorX else targetX) + tabWidth * 0.25f)
                            .width(tabWidth * 0.5f)
                            .height(2.dp)
                            .background(palette.accent),
                    )
                    Row(modifier = Modifier.fillMaxSize()) {
                        AppTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .semantics { this.selected = selected }
                                    .clickable(role = Role.Tab) {
                                        if (!selected) {
                                            InstrumentHaptics.select(view)
                                            onSelectTab(tab)
                                        }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    tint = if (selected) palette.accentText else palette.textMuted,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) palette.textPrimary else palette.textMuted,
                                )
                            }
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (activeTab == AppTab.MES || activeTab == AppTab.AHORRO) {
                FloatingActionButton(
                    onClick = {
                        InstrumentHaptics.select(view)
                        onFabClick()
                    },
                    shape = RoundedCornerShape(palette.radiusBase),
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = if (activeTab == AppTab.AHORRO) "Apuntar ahorro" else "Nuevo gasto",
                    )
                }
            }
        },
        snackbarHost = {
            UndoBar(undoState, modifier = Modifier.padding(bottom = 8.dp))
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (animationsOn) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn(InstrumentMotion.fast()) togetherWith fadeOut(InstrumentMotion.exit()) },
                    label = "tabContent",
                ) { tab ->
                    content(tab)
                }
            } else {
                content(activeTab)
            }
        }
    }
}
