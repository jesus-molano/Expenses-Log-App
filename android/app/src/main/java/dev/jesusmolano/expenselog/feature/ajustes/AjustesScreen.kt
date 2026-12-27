package dev.jesusmolano.expenselog.feature.ajustes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.BuildConfig
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.model.AppTheme
import dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ReminderPreferences
import dev.jesusmolano.expenselog.core.store.SnapshotMeta
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.data.AuthState
import dev.jesusmolano.expenselog.data.DeviceSettings
import dev.jesusmolano.expenselog.data.HapticLevel
import dev.jesusmolano.expenselog.data.MotionStyle
import dev.jesusmolano.expenselog.data.SyncStatus
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.InstrumentSwitch
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.instrumentPressScale
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.InstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.NoctaliaPalettes
import dev.jesusmolano.expenselog.ui.theme.TabIndicatorStyle

/**
 * Ajustes sin cajas anidadas (solo divisores de 1 px sobre el lienzo de la hoja):
 * Plan · Avisos locales · Apariencia (6 paletas Noctalia) · Datos y copias · Cuenta.
 */
@Composable
fun AjustesSheet(
    store: ExpenseStore,
    viewMonthId: String,
    deviceSettings: DeviceSettings,
    authState: AuthState,
    syncStatus: SyncStatus,
    snapshots: List<SnapshotMeta>,
    onDismiss: () -> Unit,
    onUpdateSalary: (amount: Double, day: Int) -> Unit,
    onUpdateSavingsTarget: (Double) -> Unit,
    onOpenCategories: () -> Unit,
    onUpdateCycle: (BudgetCycleAnchor) -> Unit,
    onUpdateReminders: ((ReminderPreferences) -> ReminderPreferences) -> Unit,
    onTestNotification: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSelectTheme: (AppTheme) -> Unit,
    onSelectHaptic: (HapticLevel) -> Unit,
    onSelectMotion: (MotionStyle) -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImportBackup: () -> Unit,
    onCreateSnapshot: () -> Unit,
    onRestoreSnapshot: (String) -> Unit,
    onLoadDebugDemo: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onResolveForeignAccount: () -> Unit,
    onSignOut: (wipeLocal: Boolean) -> Unit,
    onWipeLocal: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current

    val salary = remember(store.finance, viewMonthId) { Finance.getMonthlySalarySettings(store.finance, viewMonthId) }
    val savingsTarget = remember(store.finance, viewMonthId) { Finance.getMonthlySavingsTarget(store.finance, viewMonthId) }
    val cycleAnchor = store.finance.budgetCycle?.anchor ?: BudgetCycleAnchor.CALENDAR
    val reminders = store.preferences.reminders ?: ReminderSchedule.DEFAULT_PREFERENCES

    var showSalaryDialog by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }
    var pendingRestoreSnapshot by remember { mutableStateOf<SnapshotMeta?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = true,
        header = { SheetTitle(title = "Ajustes", subtitle = "Expense Log ${BuildConfig.VERSION_NAME}", showDivider = true) },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 36.dp),
        ) {
            // 1. PLAN
            item("plan") {
                GroupSection("Plan", showTopDivider = false) {
                    SettingsValueRow(
                        title = "Sueldo mensual",
                        value = "${MoneyMath.formatEur(salary.amount)} · día ${salary.dayOfMonth}",
                        onClick = { showSalaryDialog = true },
                    )
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    SettingsValueRow(
                        title = "Objetivo de ahorro",
                        value = MoneyMath.formatEur(savingsTarget),
                        onClick = { showTargetDialog = true },
                    )
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    SettingsValueRow(
                        title = "Categorías",
                        value = "${store.categories.size} configuradas",
                        onClick = onOpenCategories,
                    )
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Ciclo del mes", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        SegmentedControl(
                            options = listOf(
                                BudgetCycleAnchor.CALENDAR to "Día 1 a fin",
                                BudgetCycleAnchor.PAYDAY to "Desde nómina",
                            ),
                            selected = cycleAnchor,
                            onSelect = onUpdateCycle,
                        )
                    }
                }
            }

            // 2. AVISOS
            item("avisos") {
                GroupSection("Avisos locales") {
                    SwitchRow(
                        title = "Avisar antes de cada cobro",
                        checked = reminders.defaultEnabled,
                        onCheckedChange = { on -> onUpdateReminders { it.copy(defaultEnabled = on) } },
                    )
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    SwitchRow(
                        title = "Recordatorio día de cobro",
                        checked = reminders.onChargeDay,
                        onCheckedChange = { on -> onUpdateReminders { it.copy(onChargeDay = on) } },
                    )
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    SwitchRow(
                        title = "Aviso cierre de mes y nómina",
                        checked = reminders.monthClose || reminders.payday,
                        onCheckedChange = { on -> onUpdateReminders { it.copy(monthClose = on, payday = on) } },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onTestNotification,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.surfaceVariant,
                                contentColor = palette.textPrimary,
                            ),
                        ) { Text("Probar aviso", maxLines = 1) }
                        Button(
                            onClick = onOpenBatterySettings,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.surfaceVariant,
                                contentColor = palette.textPrimary,
                            ),
                        ) { Text("Batería", maxLines = 1) }
                    }
                }
            }

            // 3. APARIENCIA — Galería 2×3 de 6 paletas Noctalia con mini-vista previa real.
            item("apariencia") {
                GroupSection("Apariencia (solo este dispositivo)") {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Paleta Noctalia", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        val rows = NoctaliaPalettes.all.chunked(2)
                        rows.forEach { chunk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                chunk.forEach { itemPalette ->
                                    ThemePreviewCard(
                                        preview = itemPalette,
                                        selected = deviceSettings.theme == itemPalette.theme,
                                        onClick = {
                                            InstrumentHaptics.select(view)
                                            onSelectTheme(itemPalette.theme)
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (chunk.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Text("Movimiento", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        SegmentedControl(
                            options = MotionStyle.entries.map { it to it.label },
                            selected = deviceSettings.motionStyle,
                            onSelect = onSelectMotion,
                        )

                        Spacer(Modifier.height(4.dp))
                        Text("Vibración háptica", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        SegmentedControl(
                            options = HapticLevel.entries.map { it to it.label.take(6) },
                            selected = deviceSettings.hapticLevel,
                            onSelect = { lvl ->
                                InstrumentHaptics.select(view, lvl)
                                onSelectHaptic(lvl)
                            },
                        )
                    }
                }
            }

            // 4. DATOS — filas directas separadas por divisores finos (sin rejilla de cajas).
            item("datos") {
                GroupSection("Datos y copias") {
                    ActionRow(icon = Icons.Outlined.FileDownload, title = "Exportar copia JSON", onClick = onExportJson)
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    ActionRow(icon = Icons.Outlined.Description, title = "Exportar CSV", onClick = onExportCsv)
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    ActionRow(icon = Icons.Outlined.FileUpload, title = "Importar copia", onClick = onImportBackup)
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    ActionRow(icon = Icons.Outlined.History, title = "Crear instantánea local", onClick = onCreateSnapshot)
                    if (snapshots.isNotEmpty()) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                        snapshots.take(3).forEach { snap ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${snap.reason.wire} · ${snap.createdAt.take(10)}", style = MonoCaptionStyle, color = palette.textPrimary)
                                    Text("${snap.summary.expenses} gastos · ${snap.summary.payments} pagos", style = MonoCaptionStyle, color = palette.textMuted)
                                }
                                TextButton(onClick = { pendingRestoreSnapshot = snap }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Restaurar", color = palette.accentText)
                                }
                            }
                        }
                    }
                    if (BuildConfig.DEBUG) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                        TextButton(
                            onClick = {
                                onLoadDebugDemo()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Cargar datos de ejemplo (debug)", color = palette.accentText)
                        }
                    }
                }
            }

            // 5. CUENTA Y SINCRONIZACIÓN — directamente sobre el lienzo.
            item("cuenta") {
                GroupSection("Cuenta y sincronización") {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val accountText = when (authState) {
                            is AuthState.Unconfigured -> "Supabase no configurado en este build (modo local)."
                            is AuthState.Initializing -> "Comprobando sesión…"
                            is AuthState.SignedOut -> "Sin sesión iniciada · datos guardados solo en el móvil."
                            is AuthState.SignedIn -> "Conectado como ${authState.email ?: authState.userId}"
                            is AuthState.Error -> authState.message
                        }
                        Text(accountText, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)

                        val syncLabel = when (syncStatus) {
                            is SyncStatus.Idle -> "Sincronización en espera"
                            is SyncStatus.Syncing -> "Sincronizando…"
                            is SyncStatus.Synced -> "Sincronizado (${syncStatus.atIso.take(16).replace('T', ' ')})"
                            is SyncStatus.Offline -> "Sin conexión · cambios pendientes en local"
                            is SyncStatus.Conflict -> "Conflicto CAS pendiente de resolver"
                            is SyncStatus.ForeignAccount -> "Bloqueado: los datos locales pertenecen a otra cuenta"
                            is SyncStatus.Error -> "Error: ${syncStatus.message}"
                        }
                        Text(syncLabel, style = MonoCaptionStyle, color = palette.textMuted)

                        if (syncStatus is SyncStatus.ForeignAccount) {
                            Button(
                                onClick = onResolveForeignAccount,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceVariant,
                                    contentColor = palette.statusWarning,
                                ),
                            ) { Text("Usar datos de la nube (limpiar móvil)") }
                        }

                        when (authState) {
                            is AuthState.SignedIn -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onSyncNow,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(palette.radiusBase),
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                    ) { Text("Sincronizar") }
                                    Button(
                                        onClick = { showSignOutDialog = true },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(palette.radiusBase),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.surfaceVariant,
                                            contentColor = palette.textPrimary,
                                        ),
                                    ) { Text("Cerrar sesión") }
                                }
                            }

                            is AuthState.SignedOut, is AuthState.Error -> {
                                Button(
                                    onClick = onSignInGoogle,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(palette.radiusBase),
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                ) { Text("Entrar con Google") }
                            }

                            else -> Unit
                        }
                    }
                }
            }

            // Zona de peligro aislada.
            item("danger") {
                InstrumentDivider(subtle = true, modifier = Modifier.padding(top = 12.dp))
                TextButton(
                    onClick = { confirmWipe = true },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 48.dp),
                ) {
                    Text("Borrar datos del dispositivo", color = palette.statusError)
                }
            }
        }
    }

    if (showSalaryDialog) {
        var amountText by remember { mutableStateOf(MoneyMath.formatInput(salary.amount)) }
        var dayText by remember { mutableStateOf(salary.dayOfMonth.toString()) }
        AlertDialog(
            onDismissRequest = { showSalaryDialog = false },
            containerColor = palette.surfaceVariant,
            title = { Text("Sueldo mensual", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Se aplica desde ${formatMonthTitle(viewMonthId)}", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    MoneyField(value = amountText, onValueChange = { amountText = it }, label = "Importe neto")
                    OutlinedTextField(
                        value = dayText,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) dayText = it },
                        label = { Text("Día de cobro (1-31)") },
                        singleLine = true,
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val amt = MoneyMath.parseMoneyInput(amountText) ?: salary.amount
                        val day = dayText.toIntOrNull()?.coerceIn(1, 31) ?: salary.dayOfMonth
                        onUpdateSalary(amt, day)
                        showSalaryDialog = false
                    },
                ) { Text("Guardar", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showSalaryDialog = false }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }

    if (showTargetDialog) {
        var amountText by remember { mutableStateOf(MoneyMath.formatInput(savingsTarget)) }
        AlertDialog(
            onDismissRequest = { showTargetDialog = false },
            containerColor = palette.surfaceVariant,
            title = { Text("Objetivo mensual de ahorro", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Se aplica desde ${formatMonthTitle(viewMonthId)}", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    MoneyField(value = amountText, onValueChange = { amountText = it }, label = "Objetivo")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val amt = MoneyMath.parseMoneyInput(amountText) ?: 0.0
                        onUpdateSavingsTarget(amt)
                        showTargetDialog = false
                    },
                ) { Text("Guardar", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showTargetDialog = false }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }

    pendingRestoreSnapshot?.let { snap ->
        AlertDialog(
            onDismissRequest = { pendingRestoreSnapshot = null },
            containerColor = palette.surfaceVariant,
            title = { Text("¿Restaurar instantánea?", color = palette.textPrimary) },
            text = {
                Text(
                    "Se reemplazarán los datos actuales con la copia del ${snap.createdAt.take(10)} (${snap.summary.expenses} gastos, ${snap.summary.payments} pagos). Antes se guardará una instantánea de seguridad.",
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRestoreSnapshot(snap.id)
                        pendingRestoreSnapshot = null
                    },
                ) { Text("Restaurar", color = palette.statusWarning) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreSnapshot = null }) { Text("Cancelar", color = palette.textPrimary) }
            },
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            containerColor = palette.surfaceVariant,
            title = { Text("Cerrar sesión", color = palette.textPrimary) },
            text = { Text("¿Quieres conservar una copia local en este móvil?", color = palette.textSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut(false)
                    },
                ) { Text("Conservar copia", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut(true)
                    },
                ) { Text("Limpiar móvil", color = palette.statusError) }
            },
        )
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            containerColor = palette.surfaceVariant,
            title = { Text("¿Borrar datos locales?", color = palette.textPrimary) },
            text = {
                Text(
                    "Se guardará antes una instantánea de seguridad. No afecta a la nube hasta que sincronices.",
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmWipe = false
                        onWipeLocal()
                    },
                ) { Text("Borrar", color = palette.statusError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) { Text("Cancelar", color = palette.textPrimary) }
            },
        )
    }
}

@Composable
private fun GroupSection(
    title: String,
    showTopDivider: Boolean = true,
    content: @Composable () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            InstrumentDivider(modifier = Modifier.padding(top = 16.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = palette.textMuted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
        )
        content()
    }
}

@Composable
private fun SettingsValueRow(title: String, value: String, onClick: () -> Unit) {
    val palette = LocalInstrumentPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
        Spacer(Modifier.width(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MonoCaptionStyle, color = palette.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    val palette = LocalInstrumentPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ThemePreviewCard(
    preview: InstrumentPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsOn = LocalAnimationsOn.current
    val interactionSource = remember { MutableInteractionSource() }
    val selFrac by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.fast()),
        label = "themeCardSelFrac",
    )
    val borderColor = lerp(preview.borderHairline, preview.accent, selFrac.coerceIn(0f, 1f))
    val modeLabel = if (preview.isLight) "tema claro" else "tema oscuro"

    Surface(
        modifier = modifier
            .instrumentPressScale(interactionSource)
            .semantics(mergeDescendants = true) {
                contentDescription = "${preview.displayName}, ${preview.subtitle}, $modeLabel"
            }
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(preview.radiusBase),
        color = preview.bg,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .padding(10.dp)
                .clearAndSetSemantics {},
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Mini-pantalla fiel al tema: cabecera, barra de progreso y filas con su radio y estilo.
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(preview.radiusSmall))
                        .background(preview.surface)
                        .padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(preview.textPrimary.copy(alpha = 0.82f)),
                        )
                        if (preview.tabIndicatorStyle == TabIndicatorStyle.TOP_BAR) {
                            Box(
                                modifier = Modifier
                                    .width(14.dp)
                                    .height(3.dp)
                                    .background(preview.accent),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .width(14.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(preview.radiusSmall))
                                    .background(preview.accent.copy(alpha = 0.35f)),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(preview.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.62f)
                                .height(3.dp)
                                .background(preview.accent),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(RoundedCornerShape(preview.checkboxCorner))
                                .background(preview.statusPaid),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(preview.textSecondary.copy(alpha = 0.55f)),
                        )
                        Box(
                            modifier = Modifier
                                .width(12.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(preview.textMuted.copy(alpha = 0.6f)),
                        )
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = selected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp),
                    enter = if (animationsOn) {
                        scaleIn(InstrumentMotion.springSnappy(), initialScale = 0.5f) + fadeIn(InstrumentMotion.fast())
                    } else {
                        fadeIn(snap())
                    },
                    exit = if (animationsOn) {
                        scaleOut(InstrumentMotion.springSnappy(), targetScale = 0.5f) + fadeOut(InstrumentMotion.exit())
                    } else {
                        fadeOut(snap())
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(preview.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = preview.onAccent,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = preview.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = preview.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = preview.subtitle,
                    style = MonoCaptionStyle,
                    color = preview.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalInstrumentPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, modifier = Modifier.weight(1f))
        InstrumentSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}
