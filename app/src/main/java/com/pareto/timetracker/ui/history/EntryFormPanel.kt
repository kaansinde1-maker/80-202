package com.pareto.timetracker.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pareto.timetracker.R
import com.pareto.timetracker.data.db.CategoryEntity
import com.pareto.timetracker.domain.CategoryPalette
import com.pareto.timetracker.domain.ManualEntry
import com.pareto.timetracker.ui.common.BottomPanel
import com.pareto.timetracker.ui.common.SingleDatePickerDialog
import com.pareto.timetracker.ui.common.durationText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TR: Locale = Locale.forLanguageTag("tr-TR")
private val OTHER_DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", TR)
private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/**
 * Geriye dönük kayıt formu: kategori, gün (Bugün / Dün / başka gün), başlangıç ve bitiş saati (rakamlarla, örn. 0800).
 * Bitiş başlangıçtan önceyse ertesi güne sarkar; gelecek saat girilemez; çakışma uyarı verir ama kaydı engellemez.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryFormPanel(
    input: EntryFormInput,
    derived: EntryFormDerived?,
    today: LocalDate,
    categories: List<CategoryEntity>,
    onCategory: (Long) -> Unit,
    onDay: (LocalDate) -> Unit,
    onStart: (String) -> Unit,
    onEnd: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showDayPicker by remember { mutableStateOf(false) }
    val resolution = derived?.resolution
    val valid = resolution as? ManualEntry.Resolution.Valid

    BottomPanel(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.entry_title),
                style = MaterialTheme.typography.titleLarge,
            )

            Labeled(R.string.entry_category_label) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.forEach { category ->
                        FilterChip(
                            selected = input.categoryId == category.id,
                            onClick = { onCategory(category.id) },
                            label = { Text(category.name) },
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(CategoryPalette.color(category.tag, category.colorIndex))),
                                )
                            },
                        )
                    }
                }
            }

            Labeled(R.string.entry_day_label) {
                val isToday = input.day == today
                val isYesterday = input.day == today.minusDays(1)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isToday,
                        onClick = { onDay(today) },
                        label = { Text(stringResource(R.string.entry_day_today)) },
                    )
                    FilterChip(
                        selected = isYesterday,
                        onClick = { onDay(today.minusDays(1)) },
                        label = { Text(stringResource(R.string.entry_day_yesterday)) },
                    )
                    FilterChip(
                        selected = !isToday && !isYesterday,
                        onClick = { showDayPicker = true },
                        label = {
                            Text(
                                if (!isToday && !isYesterday) {
                                    input.day.format(OTHER_DAY_FORMAT)
                                } else {
                                    stringResource(R.string.entry_day_other)
                                },
                            )
                        },
                    )
                }
            }

            Labeled(R.string.entry_time_label) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeField(
                        value = input.startDigits,
                        onValueChange = onStart,
                        labelRes = R.string.entry_start_label,
                        isError = input.startDigits.isNotEmpty() && ManualEntry.parseTime(input.startDigits) == null,
                        modifier = Modifier.weight(1f),
                    )
                    TimeField(
                        value = input.endDigits,
                        onValueChange = onEnd,
                        labelRes = R.string.entry_end_label,
                        isError = input.endDigits.isNotEmpty() && ManualEntry.parseTime(input.endDigits) == null,
                        modifier = Modifier.weight(1f),
                    )
                }

                when {
                    valid != null -> {
                        val zone = ZoneId.systemDefault()
                        val start = Instant.ofEpochMilli(valid.startMs).atZone(zone).format(CLOCK_FORMAT)
                        val end = Instant.ofEpochMilli(valid.endMs).atZone(zone).format(CLOCK_FORMAT)
                        val duration = durationText(valid.endMs - valid.startMs)
                        Text(
                            text = stringResource(
                                if (valid.endsNextDay) R.string.entry_preview_next_day else R.string.entry_preview,
                                start, end, duration,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    resolution == ManualEntry.Resolution.Future -> ErrorText(R.string.entry_error_future)
                    resolution == ManualEntry.Resolution.InvalidTime &&
                        input.startDigits.isNotEmpty() && input.endDigits.isNotEmpty() ->
                        ErrorText(R.string.entry_error_time)
                    else -> Unit
                }
            }

            val overlaps = derived?.overlaps.orEmpty()
            if (valid != null && overlaps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.entry_overlap_title, overlaps.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    val zone = ZoneId.systemDefault()
                    overlaps.take(MAX_OVERLAPS_SHOWN).forEach { row ->
                        Text(
                            text = "${row.categoryName} · " +
                                HistoryFormat.range(row.startedAt, row.endedAt, input.day, zone),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Button(
                onClick = onSave,
                enabled = valid != null && input.categoryId != null,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.editor_save))
            }
        }
    }

    if (showDayPicker) {
        SingleDatePickerDialog(
            initial = input.day,
            onConfirm = {
                onDay(it)
                showDayPicker = false
            },
            onDismiss = { showDayPicker = false },
        )
    }
}

private const val MAX_OVERLAPS_SHOWN = 3

@Composable
private fun Labeled(labelRes: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelLarge)
        content()
    }
}

@Composable
private fun TimeField(
    value: String,
    onValueChange: (String) -> Unit,
    labelRes: Int,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(stringResource(labelRes)) },
        placeholder = { Text(stringResource(R.string.entry_time_hint)) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun ErrorText(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
