package dev.jesusmolano.expenselog.feature.prevision

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.CatalogItem
import dev.jesusmolano.expenselog.core.domain.CatalogSegment
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.CommitmentKind
import dev.jesusmolano.expenselog.core.domain.ExpenseCatalog
import dev.jesusmolano.expenselog.core.domain.ExpenseCatalogBuilder
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.CategoryIcons
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatDateWithYear
import dev.jesusmolano.expenselog.ui.components.formatSmartDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle

/**
 * Full-height catalog sheet for Previsión: separates live recurring series, yearly-grouped one-offs,
 * and finished series, with bottom thumb-zone segment tabs and accent-insensitive cross-segment search.
 */
@Composable
fun CatalogSheet(
    catalog: ExpenseCatalog,
    store: ExpenseStore,
    today: String,
    selectedCategoryId: String?,
    selectedSegment: CatalogSegment,
    query: String,
    onClearCategory: () -> Unit,
    onSelectSegment: (CatalogSegment) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenSeries: (ExpenseTemplate) -> Unit,
    onOpenOneOff: (templateId: String, occurrenceDate: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val categoriesById = remember(store.categories) { store.categories.associateBy { it.id } }
    val result =
        remember(catalog, selectedCategoryId, query) {
            ExpenseCatalogBuilder.filter(catalog, selectedCategoryId, query)
        }
    val oneOffGroups =
        remember(result.oneOffs) {
            ExpenseCatalogBuilder.groupOneOffsByYear(result.oneOffs)
        }
    val activeFixed = remember(result.fixed) { result.fixed.filter { !it.isPaused } }
    val pausedFixed = remember(result.fixed) { result.fixed.filter { it.isPaused } }
    val fixedListState = rememberLazyListState()
    val oneOffListState = rememberLazyListState()
    val finishedListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val activeListState =
        if (result.isSearching) {
            searchListState
        } else {
            when (selectedSegment) {
                CatalogSegment.FIXED -> fixedListState
                CatalogSegment.ONE_OFF -> oneOffListState
                CatalogSegment.FINISHED -> finishedListState
            }
        }
    LaunchedEffect(selectedCategoryId) {
        fixedListState.requestScrollToItem(0)
        oneOffListState.requestScrollToItem(0)
        finishedListState.requestScrollToItem(0)
    }
    LaunchedEffect(query) {
        searchListState.requestScrollToItem(0)
    }
    val totalMatches = result.fixed.size + result.oneOffs.size + result.finished.size
    val oneOffsTotal =
        remember(result.oneOffs) {
            MoneyMath.roundCents(
                result.oneOffs
                    .filter { it.oneOffStatus != OccurrenceStatus.SKIPPED }
                    .sumOf { it.oneOffPaidAmount ?: it.effectiveAmount },
            )
        }

    val title =
        if (!selectedCategoryId.isNullOrBlank()) {
            Categories.label(categoriesById[selectedCategoryId]?.name ?: "General", AppLanguage.ES)
        } else {
            "Todos los gastos"
        }
    val subtitle =
        when {
            result.isSearching -> {
                if (totalMatches == 1) "1 resultado" else "$totalMatches resultados"
            }

            selectedSegment == CatalogSegment.FIXED -> {
                if (result.summary.fixedTotalCount > 0) {
                    "${MoneyMath.formatEur(result.summary.fixedAnnualTotal)}/año · ${MoneyMath.formatEur(result.summary.fixedMonthlyAverage)}/mes"
                } else {
                    "Sin fijos activos"
                }
            }

            selectedSegment == CatalogSegment.ONE_OFF -> {
                val countLabel = if (result.oneOffs.size == 1) "1 puntual" else "${result.oneOffs.size} puntuales"
                if (result.oneOffs.isNotEmpty()) "$countLabel · ${MoneyMath.formatEur(oneOffsTotal)}" else countLabel
            }

            else -> {
                if (result.finished.size == 1) "1 terminado" else "${result.finished.size} terminados"
            }
        }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = true,
        header = {
            SheetTitle(
                title = title,
                subtitle = subtitle,
                showDivider = true,
                trailing =
                if (!selectedCategoryId.isNullOrBlank()) {
                    {
                        TextButton(
                            onClick = {
                                InstrumentHaptics.select(view)
                                onClearCategory()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Ver todos", color = palette.accentText)
                        }
                    }
                } else {
                    null
                },
            )
        },
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            LazyColumn(
                state = activeListState,
                modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                when {
                    result.isSearching -> {
                        if (totalMatches == 0) {
                            item("search-empty") {
                                CatalogEmptyState(
                                    message = "Ningún gasto coincide con «${query.trim()}».",
                                    actionLabel = "Limpiar búsqueda",
                                    onAction = { onQueryChange("") },
                                )
                            }
                        } else {
                            if (result.fixed.isNotEmpty()) {
                                item("search-fixed-hdr") {
                                    CatalogSectionHeader("Fijos (${result.fixed.size})")
                                }
                                itemsIndexed(result.fixed, key = { _, it -> "sf-${it.template.id}" }) { idx, item ->
                                    FixedCatalogRow(
                                        item = item,
                                        category = categoriesById[item.categoryId],
                                        today = today,
                                        showDivider = idx < result.fixed.lastIndex,
                                        onClick = { onOpenSeries(item.template) },
                                    )
                                }
                            }
                            if (result.oneOffs.isNotEmpty()) {
                                item("search-oneoff-hdr") {
                                    CatalogSectionHeader("Puntuales (${result.oneOffs.size})")
                                }
                                itemsIndexed(result.oneOffs, key = { _, it -> "so-${it.template.id}" }) { idx, item ->
                                    OneOffCatalogRow(
                                        item = item,
                                        category = categoriesById[item.categoryId],
                                        showDivider = idx < result.oneOffs.lastIndex,
                                        onClick = { onOpenOneOff(item.template.id, item.oneOffOccurrenceDate ?: item.template.startDate) },
                                    )
                                }
                            }
                            if (result.finished.isNotEmpty()) {
                                item("search-finished-hdr") {
                                    CatalogSectionHeader("Terminados (${result.finished.size})")
                                }
                                itemsIndexed(result.finished, key = { _, it -> "sd-${it.template.id}" }) { idx, item ->
                                    FinishedCatalogRow(
                                        item = item,
                                        category = categoriesById[item.categoryId],
                                        showDivider = idx < result.finished.lastIndex,
                                        onClick = { onOpenSeries(item.template) },
                                    )
                                }
                            }
                        }
                    }

                    selectedSegment == CatalogSegment.FIXED -> {
                        if (result.fixed.isEmpty()) {
                            item("fixed-empty") {
                                CatalogEmptyState("No hay gastos fijos activos en esta vista.")
                            }
                        } else {
                            itemsIndexed(activeFixed, key = { _, it -> "fix-${it.template.id}" }) { idx, item ->
                                FixedCatalogRow(
                                    item = item,
                                    category = categoriesById[item.categoryId],
                                    today = today,
                                    showDivider = idx < activeFixed.lastIndex,
                                    onClick = { onOpenSeries(item.template) },
                                )
                            }
                            if (pausedFixed.isNotEmpty()) {
                                item("paused-hdr") {
                                    if (activeFixed.isNotEmpty()) {
                                        InstrumentDivider(subtle = true, modifier = Modifier.padding(top = 6.dp))
                                    }
                                    CatalogSectionHeader("En pausa (${pausedFixed.size})")
                                }
                                itemsIndexed(pausedFixed, key = { _, it -> "pause-${it.template.id}" }) { idx, item ->
                                    FixedCatalogRow(
                                        item = item,
                                        category = categoriesById[item.categoryId],
                                        today = today,
                                        showDivider = idx < pausedFixed.lastIndex,
                                        onClick = { onOpenSeries(item.template) },
                                    )
                                }
                            }
                        }
                    }

                    selectedSegment == CatalogSegment.ONE_OFF -> {
                        if (oneOffGroups.isEmpty()) {
                            item("oneoff-empty") {
                                CatalogEmptyState("No hay gastos puntuales en esta vista.")
                            }
                        } else {
                            oneOffGroups.forEachIndexed { groupIdx, group ->
                                item("yr-${group.year}") {
                                    if (groupIdx > 0) {
                                        InstrumentDivider(subtle = true, modifier = Modifier.padding(top = 6.dp))
                                    }
                                    val countTxt = if (group.items.size == 1) "1 gasto" else "${group.items.size} gastos"
                                    Row(
                                        modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (group.year > 0) group.year.toString() else "Sin año",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = palette.textMuted,
                                        )
                                        Text(
                                            text = "$countTxt · ${MoneyMath.formatEur(group.total)}",
                                            style = MonoCaptionStyle,
                                            color = palette.textMuted,
                                        )
                                    }
                                }
                                itemsIndexed(group.items, key = { _, it -> "one-${it.template.id}" }) { idx, item ->
                                    OneOffCatalogRow(
                                        item = item,
                                        category = categoriesById[item.categoryId],
                                        showDivider = idx < group.items.lastIndex,
                                        onClick = { onOpenOneOff(item.template.id, item.oneOffOccurrenceDate ?: item.template.startDate) },
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        if (result.finished.isEmpty()) {
                            item("finished-empty") {
                                CatalogEmptyState("No hay series terminadas todavía.")
                            }
                        } else {
                            itemsIndexed(result.finished, key = { _, it -> "fin-${it.template.id}" }) { idx, item ->
                                FinishedCatalogRow(
                                    item = item,
                                    category = categoriesById[item.categoryId],
                                    showDivider = idx < result.finished.lastIndex,
                                    onClick = { onOpenSeries(item.template) },
                                )
                            }
                        }
                    }
                }
            }

            // Thumb-zone controls: segment tabs and cross-segment search stay anchored at the bottom.
            InstrumentDivider()
            Column(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!result.isSearching) {
                    SegmentedControl(
                        options =
                        listOf(
                            CatalogSegment.FIXED to "Fijos",
                            CatalogSegment.ONE_OFF to "Puntuales",
                            CatalogSegment.FINISHED to "Terminados",
                        ),
                        selected = selectedSegment,
                        onSelect = onSelectSegment,
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Buscar por nombre, nota o categoría…") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon =
                    if (query.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { onQueryChange("") },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Limpiar búsqueda",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(palette.radiusBase),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CatalogSectionHeader(text: String) {
    val palette = LocalInstrumentPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = palette.textMuted,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun CatalogEmptyState(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = palette.textMuted)
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(actionLabel, color = palette.accentText)
            }
        }
    }
}

@Composable
private fun FixedCatalogRow(
    item: CatalogItem,
    category: ExpenseCategory?,
    today: String,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val subtitle =
        when {
            item.isPaused -> {
                if (item.pauseResumesOn != null) {
                    "En pausa · vuelve ${formatSmartDate(item.pauseResumesOn!!, today)}"
                } else {
                    "En pausa · sin fecha"
                }
            }

            item.overdueDueDate != null -> {
                "Atrasado desde ${formatSmartDate(item.overdueDueDate!!, today)}"
            }

            else -> {
                buildString {
                    append(Recurrence.recurrenceLabel(item.template.recurrence))
                    if (item.nextDueDate != null) {
                        append(" · próx. ")
                        append(formatSmartDate(item.nextDueDate!!, today))
                    }
                }
            }
        }
    val subtitleColor =
        when {
            item.isPaused -> palette.textMuted
            item.overdueDueDate != null -> palette.statusWarning
            else -> palette.textMuted
        }
    val commitmentHint =
        item.commitment?.takeIf { it.kind == CommitmentKind.ENDING }?.let { status ->
            when (status.daysLeft) {
                0 -> "Permanencia acaba hoy"
                1 -> "Permanencia acaba mañana"
                else -> "Permanencia acaba en ${status.daysLeft} d (${formatSmartDate(status.endDate, today)})"
            }
        }

    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CategoryIcons.resolve(category?.icon, category?.name),
                contentDescription = null,
                tint = if (item.isPaused) palette.textMuted else palette.categoryToneColor(category?.tone ?: CategoryTone.SLATE),
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.template.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (item.isPaused) palette.textSecondary else palette.textPrimary,
                )
                Text(subtitle, style = MonoCaptionStyle, color = subtitleColor)
                if (commitmentHint != null) {
                    Text(commitmentHint, style = MonoCaptionStyle, color = palette.statusWarning)
                }
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp, end = 4.dp)) {
                Text(
                    text =
                    if (item.isPaused && item.annualCost == 0.0) {
                        "En pausa"
                    } else {
                        "${MoneyMath.formatEur(item.annualCost)}/año"
                    },
                    style = MonoBodyStyle,
                    color = if (item.isPaused) palette.textMuted else palette.textPrimary,
                )
                Text(
                    text = MoneyMath.formatEur(item.effectiveAmount),
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) {
            InstrumentDivider(subtle = true, modifier = Modifier.padding(start = 49.dp, end = 20.dp))
        }
    }
}

@Composable
private fun OneOffCatalogRow(
    item: CatalogItem,
    category: ExpenseCategory?,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val dueDate = item.oneOffDueDate ?: item.template.startDate
    val isPaid = item.oneOffStatus == OccurrenceStatus.PAID
    val isSkipped = item.oneOffStatus == OccurrenceStatus.SKIPPED
    val isPaused = item.isPaused
    val isOverdue = !isPaused && item.overdueDueDate != null
    val statusLabel =
        when {
            isPaid -> "Pagado"
            isPaused -> "En pausa"
            isSkipped -> "Saltado"
            isOverdue -> "Atrasado"
            else -> "Pendiente"
        }
    val displayAmount = item.oneOffPaidAmount ?: item.effectiveAmount
    val amountColor =
        when {
            isPaid -> palette.statusPaid
            isOverdue -> palette.statusWarning
            isSkipped || isPaused -> palette.textMuted
            else -> palette.textPrimary
        }

    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CategoryIcons.resolve(category?.icon, category?.name),
                contentDescription = null,
                tint = if (isSkipped || isPaused) palette.textMuted else palette.categoryToneColor(category?.tone ?: CategoryTone.SLATE),
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.template.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isSkipped || isPaused) palette.textSecondary else palette.textPrimary,
                )
                Text(
                    text = "${formatDateWithYear(dueDate)} · $statusLabel",
                    style = MonoCaptionStyle,
                    color = if (isOverdue) palette.statusWarning else palette.textMuted,
                )
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp, end = 4.dp)) {
                Text(MoneyMath.formatEur(displayAmount), style = MonoBodyStyle, color = amountColor)
                if (isPaid && item.oneOffPaidAmount != null && item.oneOffPaidAmount != item.effectiveAmount) {
                    Text(
                        text = "Prev. ${MoneyMath.formatEur(item.effectiveAmount)}",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                }
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) {
            InstrumentDivider(subtle = true, modifier = Modifier.padding(start = 49.dp, end = 20.dp))
        }
    }
}

@Composable
private fun FinishedCatalogRow(
    item: CatalogItem,
    category: ExpenseCategory?,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val subtitle =
        if (item.finishedOn != null) {
            "Finalizado el ${formatDateWithYear(item.finishedOn!!)}"
        } else {
            "Finalizado"
        }

    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CategoryIcons.resolve(category?.icon, category?.name),
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.template.name, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                Text(subtitle, style = MonoCaptionStyle, color = palette.textMuted)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp, end = 4.dp)) {
                Text(
                    text = MoneyMath.formatEur(item.effectiveAmount),
                    style = MonoBodyStyle,
                    color = palette.textMuted,
                )
                if (item.annualCost > 0.0) {
                    Text(
                        text = "${MoneyMath.formatEur(item.annualCost)}/año",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                }
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) {
            InstrumentDivider(subtle = true, modifier = Modifier.padding(start = 49.dp, end = 20.dp))
        }
    }
}
