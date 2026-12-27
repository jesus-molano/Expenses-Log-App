package dev.jesusmolano.expenselog.feature.ajustes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.CategoryNameError
import dev.jesusmolano.expenselog.core.domain.CategoryOption
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.ui.components.CategoryIcons
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle

/**
 * Gestor plano de categorías sin cajas anidadas: iconos lineales `Icons.Outlined.*` sin círculos
 * de fondo, selector de icono y tono, alta/edición de personalizadas y personalización de preestablecidas.
 */
@Composable
fun CategoryManagerSheet(
    store: ExpenseStore,
    onDismiss: () -> Unit,
    onAddCategory: (name: String, tone: CategoryTone, icon: String) -> Unit,
    onUpdateCategory: (categoryId: String, name: String?, tone: CategoryTone?, icon: String?) -> Unit,
    onSetPresetTone: (presetName: String, tone: CategoryTone, icon: String?) -> Unit,
    onDeleteCategory: (categoryId: String) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val options = remember(store.categories) { Categories.buildOptions(store.categories) }

    var newName by remember { mutableStateOf("") }
    var newTone by remember { mutableStateOf(CategoryTone.BLUE) }
    var newIcon by remember { mutableStateOf(Categories.CUSTOM_CATEGORY_ICON) }
    var newError by remember { mutableStateOf<String?>(null) }
    var editingOption by remember { mutableStateOf<CategoryOption?>(null) }
    var deletingOption by remember { mutableStateOf<CategoryOption?>(null) }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = true,
        header = {
            SheetTitle(
                title = "Categorías",
                subtitle = "Personaliza nombres, iconos y colores",
                showDivider = true,
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item("create") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Nueva categoría", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                    OutlinedTextField(
                        value = newName,
                        onValueChange = {
                            newName = it
                            newError = null
                        },
                        label = { Text("Nombre") },
                        singleLine = true,
                        isError = newError != null,
                        supportingText = newError?.let { err -> { Text(err) } },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    TonePickerRow(selected = newTone, onSelect = { newTone = it })
                    IconPickerRow(selectedIcon = newIcon, tone = newTone, onSelect = { newIcon = it })
                    Button(
                        onClick = {
                            val err = Categories.validateName(store.categories, newName)
                            if (err != null) {
                                newError = when (err) {
                                    CategoryNameError.EMPTY -> "Escribe un nombre"
                                    CategoryNameError.TOO_LONG -> "Máximo ${Categories.CATEGORY_NAME_MAX_LENGTH} caracteres"
                                    CategoryNameError.DUPLICATE -> "Ya existe una categoría con ese nombre"
                                }
                            } else {
                                onAddCategory(newName.trim(), newTone, newIcon)
                                newName = ""
                                newError = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                    ) {
                        Text("Crear categoría")
                    }
                }
                InstrumentDivider()
            }

            itemsIndexed(options, key = { _, it -> "${it.custom}-${it.name}" }) { idx, opt ->
                val usage = remember(store, opt.id) {
                    opt.id?.let { Categories.usage(store, it) }
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { editingOption = opt }
                            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.width(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = CategoryIcons.resolve(opt.icon, opt.name),
                                contentDescription = null,
                                tint = palette.categoryToneColor(opt.tone),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = Categories.label(opt.name, AppLanguage.ES),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = if (opt.custom) {
                                    val count = usage?.templates ?: 0
                                    "Personalizada · $count gastos"
                                } else {
                                    "Preestablecida"
                                },
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                        if (opt.custom && opt.id != null) {
                            IconButton(onClick = { deletingOption = opt }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Eliminar categoría", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (idx < options.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }
    }

    editingOption?.let { opt ->
        var editName by remember(opt.name) { mutableStateOf(opt.name) }
        var editTone by remember(opt.tone) { mutableStateOf(opt.tone) }
        var editIcon by remember(opt.icon) { mutableStateOf(opt.icon) }
        var editError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { editingOption = null },
            containerColor = palette.surfaceVariant,
            title = {
                Text(
                    if (opt.custom) "Editar categoría" else Categories.label(opt.name, AppLanguage.ES),
                    color = palette.textPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (opt.custom) {
                        OutlinedTextField(
                            value = editName,
                            onValueChange = {
                                editName = it
                                editError = null
                            },
                            label = { Text("Nombre") },
                            singleLine = true,
                            isError = editError != null,
                            supportingText = editError?.let { err -> { Text(err) } },
                            shape = RoundedCornerShape(palette.radiusBase),
                        )
                    } else {
                        Text("Elige el icono y color para esta categoría.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                    TonePickerRow(selected = editTone, onSelect = { editTone = it })
                    IconPickerRow(selectedIcon = editIcon, tone = editTone, onSelect = { editIcon = it })
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (opt.custom && opt.id != null) {
                            val err = Categories.validateName(store.categories, editName, opt.id)
                            if (err != null) {
                                editError = when (err) {
                                    CategoryNameError.EMPTY -> "Escribe un nombre"
                                    CategoryNameError.TOO_LONG -> "Máximo ${Categories.CATEGORY_NAME_MAX_LENGTH} caracteres"
                                    CategoryNameError.DUPLICATE -> "Ya existe una categoría con ese nombre"
                                }
                                return@TextButton
                            }
                            onUpdateCategory(opt.id!!, editName.trim(), editTone, editIcon)
                        } else {
                            onSetPresetTone(opt.name, editTone, editIcon)
                        }
                        editingOption = null
                    },
                ) { Text("Guardar", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { editingOption = null }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }

    deletingOption?.let { opt ->
        val usage = opt.id?.let { Categories.usage(store, it) }
        AlertDialog(
            onDismissRequest = { deletingOption = null },
            containerColor = palette.surfaceVariant,
            title = { Text("¿Eliminar «${opt.name}»?", color = palette.textPrimary) },
            text = {
                Text(
                    if ((usage?.templates ?: 0) > 0 || (usage?.occurrences ?: 0) > 0) {
                        "Se reasignarán ${usage?.templates ?: 0} gastos y ${usage?.occurrences ?: 0} ajustes a «General»."
                    } else {
                        "No hay gastos usando esta categoría."
                    },
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        opt.id?.let(onDeleteCategory)
                        deletingOption = null
                    },
                ) { Text("Eliminar", color = palette.statusError) }
            },
            dismissButton = {
                TextButton(onClick = { deletingOption = null }) { Text("Cancelar", color = palette.textPrimary) }
            },
        )
    }
}

@Composable
private fun TonePickerRow(
    selected: CategoryTone,
    onSelect: (CategoryTone) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        CategoryTone.entries.forEach { tone ->
            val isSelected = tone == selected
            Surface(
                modifier = Modifier
                    .size(32.dp)
                    .clickable { onSelect(tone) },
                shape = CircleShape,
                color = palette.categoryToneColor(tone),
                border = if (isSelected) BorderStroke(2.5.dp, palette.textPrimary) else null,
            ) {}
        }
    }
}

@Composable
private fun IconPickerRow(
    selectedIcon: String,
    tone: CategoryTone,
    onSelect: (String) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val tint = palette.categoryToneColor(tone)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryIcons.selectable.forEach { (key, vector) ->
            val isSelected = key == selectedIcon
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(palette.radiusBase))
                    .background(if (isSelected) palette.surfaceHover else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(key) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = vector,
                    contentDescription = key,
                    tint = if (isSelected) tint else palette.textMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
