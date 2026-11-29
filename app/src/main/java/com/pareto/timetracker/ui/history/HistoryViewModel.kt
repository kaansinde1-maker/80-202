package com.pareto.timetracker.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pareto.timetracker.data.db.CategoryEntity
import com.pareto.timetracker.data.db.HistoryRow
import com.pareto.timetracker.data.repo.CategoryRepository
import com.pareto.timetracker.data.repo.SessionRepository
import com.pareto.timetracker.domain.ManualEntry
import com.pareto.timetracker.domain.todayRangeFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Kayıt formunun girdileri. Metin alanları bunu (eşzamanlı) okur; yazım gecikmesi olmasın diye türetilmiş durum ayrıdır. */
data class EntryFormInput(
    val categoryId: Long?,
    val day: LocalDate,
    val startDigits: String = "",
    val endDigits: String = "",
    /** Saatler kullanıcı tarafından değiştirildi mi (kategori değişince ön doldurma ezmesin). */
    val timesTouched: Boolean = false,
)

data class EntryFormDerived(
    val resolution: ManualEntry.Resolution,
    /** Girilen aralıkla çakışan kayıtlar: uyarı için gösterilir, kaydı engellemez. */
    val overlaps: List<HistoryRow>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    categoryRepository: CategoryRepository,
) : ViewModel() {

    val today: StateFlow<LocalDate> = todayRangeFlow()
        .map { LocalDate.now(ZoneId.systemDefault()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalDate.now())

    private val _day = MutableStateFlow(LocalDate.now())
    val day: StateFlow<LocalDate> = _day.asStateFlow()

    /** null: henüz yüklenmedi. */
    val rows: StateFlow<List<HistoryRow>?> = _day
        .flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            sessionRepository.observeInRange(
                d.atStartOfDay(zone).toInstant().toEpochMilli(),
                d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            )
        }
        .stateIn<List<HistoryRow>?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Görüntülenen güne düşen toplam süre (gece yarısını aşan oturumlar günlere bölünür). */
    val dayTotalMs: StateFlow<Long> = combine(rows, _day) { list, d ->
        val zone = ZoneId.systemDefault()
        list.orEmpty().sumOf { HistoryFormat.clippedMs(it.startedAt, it.endedAt, d, zone) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val categories: StateFlow<List<CategoryEntity>> = categoryRepository.activeCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------- gün gezinmesi ----------

    fun previousDay() = _day.update { it.minusDays(1) }

    /** Gelecek gün yok. */
    fun nextDay() = _day.update { if (it.isBefore(today.value)) it.plusDays(1) else it }

    fun setDay(date: LocalDate) {
        _day.value = if (date.isAfter(today.value)) today.value else date
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch { sessionRepository.delete(sessionId) }
    }

    // ---------- kayıt formu ----------

    private val _form = MutableStateFlow<EntryFormInput?>(null)
    val form: StateFlow<EntryFormInput?> = _form.asStateFlow()
    private var saving = false

    val formDerived: StateFlow<EntryFormDerived?> = _form
        .flatMapLatest { input ->
            if (input == null) {
                flowOf<EntryFormDerived?>(null)
            } else {
                flow<EntryFormDerived?> {
                    val resolution = ManualEntry.resolve(
                        input.day, input.startDigits, input.endDigits,
                        ZoneId.systemDefault(), System.currentTimeMillis(),
                    )
                    val overlaps = if (resolution is ManualEntry.Resolution.Valid) {
                        sessionRepository.findOverlaps(resolution.startMs, resolution.endMs)
                    } else {
                        emptyList()
                    }
                    emit(EntryFormDerived(resolution, overlaps))
                }
            }
        }
        .stateIn<EntryFormDerived?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun openForm() {
        val categoryId = categories.value.firstOrNull()?.id
        _form.value = EntryFormInput(categoryId = categoryId, day = _day.value)
        categoryId?.let { prefill(it) }
    }

    fun dismissForm() {
        _form.value = null
    }

    fun onFormCategory(categoryId: Long) {
        _form.update {
            it?.copy(
                categoryId = categoryId,
                startDigits = if (it.timesTouched) it.startDigits else "",
                endDigits = if (it.timesTouched) it.endDigits else "",
            )
        }
        prefill(categoryId)
    }

    fun onFormDay(date: LocalDate) {
        val day = if (date.isAfter(today.value)) today.value else date
        _form.update { it?.copy(day = day) }
    }

    fun onStartDigits(value: String) {
        _form.update { it?.copy(startDigits = value.filter(Char::isDigit).take(4), timesTouched = true) }
    }

    fun onEndDigits(value: String) {
        _form.update { it?.copy(endDigits = value.filter(Char::isDigit).take(4), timesTouched = true) }
    }

    /** Bu kategoride en son elle girilen saatlerle doldurur (kullanıcı saatlere dokunmadıysa). */
    private fun prefill(categoryId: Long) {
        viewModelScope.launch {
            val last = sessionRepository.lastManual(categoryId) ?: return@launch
            val zone = ZoneId.systemDefault()
            val start = ManualEntry.digitsOf(Instant.ofEpochMilli(last.startedAt).atZone(zone).toLocalTime())
            val end = ManualEntry.digitsOf(Instant.ofEpochMilli(last.endedAt).atZone(zone).toLocalTime())
            _form.update { current ->
                if (current != null && current.categoryId == categoryId && !current.timesTouched &&
                    current.startDigits.isEmpty() && current.endDigits.isEmpty()
                ) {
                    current.copy(startDigits = start, endDigits = end)
                } else {
                    current
                }
            }
        }
    }

    fun saveForm() {
        val input = _form.value ?: return
        val categoryId = input.categoryId ?: return
        val resolution = ManualEntry.resolve(
            input.day, input.startDigits, input.endDigits,
            ZoneId.systemDefault(), System.currentTimeMillis(),
        )
        val valid = resolution as? ManualEntry.Resolution.Valid ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            try {
                sessionRepository.addManual(categoryId, valid.startMs, valid.endMs)
                _day.value = input.day // eklenen kaydı hemen gör
                _form.value = null
            } finally {
                saving = false
            }
        }
    }
}
