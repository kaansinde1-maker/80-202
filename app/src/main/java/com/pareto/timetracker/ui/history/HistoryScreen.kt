package com.pareto.timetracker.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pareto.timetracker.R
import com.pareto.timetracker.data.db.CategoryEntity
import com.pareto.timetracker.data.db.HistoryRow
import com.pareto.timetracker.domain.CategoryPalette
import com.pareto.timetracker.domain.StartSource
import com.pareto.timetracker.ui.common.SingleDatePickerDialog
import com.pareto.timetracker.ui.common.durationText
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_LABEL_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", Locale.forLanguageTag("tr-TR"))

/**
 * Geçmiş: günün kayıtları (timer ve elle girilenler), gün gezinmesi, kayıt silme ve "Kayıt ekle".
 * Düzenleme yoktur: yanlış kaydı silip yeniden girersin.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val day by viewModel.day.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val total by viewModel.dayTotalMs.collectAsStateWithLifecycle()
    val formOpen by viewModel.formOpen.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()

    var showDayPicker by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<HistoryRow?>(null) }
    val zone = remember { ZoneId.systemDefault() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.desc_back),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = viewModel::openForm) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.history_add),
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = viewModel::previousDay) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.desc_previous_period),
                    )
                }
                Text(
                    text = day.format(DAY_LABEL_FORMAT),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.clickable { showDayPicker = true }.padding(8.dp),
                )
                IconButton(onClick = viewModel::nextDay, enabled = day.isBefore(today)) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.desc_next_period),
                    )
                }
            }

            val list = rows
            when {
                list == null -> Box(Modifier.fillMaxSize())
                list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    Text(
                        text = stringResource(R.string.history_total, durationText(total)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(list, key = { it.sessionId }) { row ->
                            HistoryRowCard(
                                row = row,
                                rangeText = HistoryFormat.range(row.startedAt, row.endedAt, day, zone),
                                onDelete = { pendingDelete = row },
                            )
                        }
                    }
                }
            }
        }
    }

    if (formOpen) {
        EntryFormHost(viewModel = viewModel, today = today, categories = categories)
    }

    if (showDayPicker) {
        SingleDatePickerDialog(
            initial = day,
            onConfirm = {
                viewModel.setDay(it)
                showDayPicker = false
            },
            onDismiss = { showDayPicker = false },
        )
    }

    pendingDelete?.let { row ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.history_delete_message,
                        row.categoryName,
                        HistoryFormat.range(row.startedAt, row.endedAt, day, zone),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSession(row.sessionId)
                        pendingDelete = null
                    },
                ) { Text(stringResource(R.string.history_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.dialog_dismiss))
                }
            },
        )
    }
}

@Composable
private fun HistoryRowCard(
    row: HistoryRow,
    rangeText: String,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color(CategoryPalette.color(row.tag, row.colorIndex))),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = row.categoryName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    text = rangeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        if (row.startSource == StartSource.MANUAL_ENTRY) {
                            R.string.history_source_manual
                        } else {
                            R.string.history_source_timer
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = durationText(row.endedAt - row.startedAt),
                style = MaterialTheme.typography.titleSmall,
            )
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.history_delete_confirm),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Form girdisi kendi kapsamında okunur: her tuş vuruşunda sadece form yeniden çizilir, liste değil. */
@Composable
private fun EntryFormHost(
    viewModel: HistoryViewModel,
    today: LocalDate,
    categories: List<CategoryEntity>,
) {
    val input by viewModel.form.collectAsStateWithLifecycle()
    val current = input ?: return
    EntryFormPanel(
        input = current,
        today = today,
        categories = categories,
        onCategory = viewModel::onFormCategory,
        onDay = viewModel::onFormDay,
        onStart = viewModel::onStartDigits,
        onEnd = viewModel::onEndDigits,
        onSave = viewModel::saveForm,
        onDismiss = viewModel::dismissForm,
    )
}
