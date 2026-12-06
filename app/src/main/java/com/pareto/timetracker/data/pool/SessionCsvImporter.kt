package com.pareto.timetracker.data.pool

import com.pareto.timetracker.domain.CategoryPalette
import com.pareto.timetracker.domain.EndReason
import com.pareto.timetracker.domain.StartSource
import com.pareto.timetracker.domain.Tag
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/** İçe aktarılan CSV'deki bir oturum satırı (alanlar dosyada yoksa null). */
data class ImportedSession(
    val uuid: String?,
    val startedAt: Long,
    val endedAt: Long,
    val tzOffsetSeconds: Int,
    val categoryName: String,
    val tag: Tag?,
    val archived: Boolean,
    val endReason: EndReason?,
    val startSource: StartSource?,
    val focusRating: Int?,
    val snapshotName: String?,
    val snapshotTag: Tag?,
    val snapshotColorIndex: Int?,
    val appVersion: String?,
)

data class SessionCsvParseResult(
    /** Zorunlu sütunlar (start, end, category) bulundu mu. */
    val recognized: Boolean,
    val sessions: List<ImportedSession>,
    /** Okunamayan satır sayısı (geçersiz tarih, boş kategori, bitiş <= başlangıç). */
    val invalidRows: Int,
)

/**
 * Uygulamanın dışa aktardığı oturum CSV'sini (PoolCsv.sessions) okur. Eski dışa aktarma biçimini
 * (start,end,duration_seconds,category,tag,archived; etiket "Yatırım/Tüketim") de tanır.
 */
object SessionCsvImporter {

    fun parse(text: String): SessionCsvParseResult {
        val rows = CsvParser.parse(text)
        if (rows.isEmpty()) return SessionCsvParseResult(false, emptyList(), 0)

        val header = rows[0].map { it.trim().lowercase(Locale.ROOT) }
        val index = HashMap<String, Int>()
        header.forEachIndexed { i, name -> index.putIfAbsent(name, i) }
        if ("start" !in index || "end" !in index || "category" !in index) {
            return SessionCsvParseResult(false, emptyList(), 0)
        }

        fun cell(row: List<String>, name: String): String? =
            index[name]?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }

        val sessions = mutableListOf<ImportedSession>()
        var invalid = 0
        for (row in rows.drop(1)) {
            val start = cell(row, "start")?.let(::parseInstant)
            val end = cell(row, "end")?.let(::parseInstant)
            val name = cell(row, "category")?.take(MAX_NAME_LENGTH)
            if (start == null || end == null || name == null || end.first <= start.first) {
                invalid++
                continue
            }
            sessions += ImportedSession(
                uuid = cell(row, "session_uuid"),
                startedAt = start.first,
                endedAt = end.first,
                tzOffsetSeconds = cell(row, "tz_offset_seconds")?.toIntOrNull() ?: start.second,
                categoryName = name,
                tag = cell(row, "tag")?.let(::parseTag),
                archived = cell(row, "archived")?.equals("true", ignoreCase = true) ?: false,
                endReason = cell(row, "end_reason")?.let { runCatching { EndReason.valueOf(it) }.getOrNull() },
                startSource = cell(row, "start_source")?.let { runCatching { StartSource.valueOf(it) }.getOrNull() },
                focusRating = cell(row, "focus_rating")?.toIntOrNull()?.takeIf { it in 1..5 },
                snapshotName = cell(row, "category_snapshot")?.take(MAX_NAME_LENGTH),
                snapshotTag = cell(row, "tag_snapshot")?.let(::parseTag),
                snapshotColorIndex = cell(row, "color_index_snapshot")?.toIntOrNull()
                    ?.coerceIn(0, CategoryPalette.TONE_COUNT - 1),
                appVersion = cell(row, "app_version"),
            )
        }
        return SessionCsvParseResult(true, sessions, invalid)
    }

    /**
     * INVESTMENT/CONSUMPTION veya eski "Yatırım"/"Tüketim" (büyük/küçük harf ve Türkçe karakter duyarsız).
     * Küçük harfe çevirme Locale.ROOT ile yapılır: Türkçe kuralıyla "INVESTMENT" -> "ınvestment" olur ve eşleşmez.
     * "TÜKETİM" büyük İ'si ROOT'ta "i" + birleştirici nokta üretir; o nokta temizlenir.
     */
    fun parseTag(value: String): Tag? =
        when (value.trim().lowercase(Locale.ROOT).replace("\u0307", "")) {
            "investment", "yatırım", "yatirim" -> Tag.INVESTMENT
            "consumption", "tüketim", "tuketim" -> Tag.CONSUMPTION
            else -> null
        }

    /** ISO 8601 ofsetli ("2026-11-24T08:10:00+03:00"); ofsetsizse cihaz saat dilimi. (epoch ms, ofset saniye) */
    private fun parseInstant(value: String): Pair<Long, Int>? {
        try {
            val dt = OffsetDateTime.parse(value)
            return dt.toInstant().toEpochMilli() to dt.offset.totalSeconds
        } catch (e: java.time.format.DateTimeParseException) {
            // ofsetsiz olabilir
        }
        return try {
            val zone = ZoneId.systemDefault()
            val zoned = LocalDateTime.parse(value).atZone(zone)
            zoned.toInstant().toEpochMilli() to zoned.offset.totalSeconds
        } catch (e: java.time.format.DateTimeParseException) {
            null
        }
    }

    private const val MAX_NAME_LENGTH = 40
}
