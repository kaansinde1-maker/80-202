package com.pareto.timetracker.ui.history

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Geçmiş listesindeki metin biçimleri (saf fonksiyonlar). */
object HistoryFormat {
    private val TR: Locale = Locale.forLanguageTag("tr-TR")
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", TR)

    /** "08:10 – 09:10". Uç, görüntülenen günde değilse tarihiyle yazılır ("23 Kas 23:30 – 00:30" gibi). */
    fun range(startMs: Long, endMs: Long, viewedDay: LocalDate, zone: ZoneId): String {
        fun format(ms: Long): String {
            val zoned = Instant.ofEpochMilli(ms).atZone(zone)
            return if (zoned.toLocalDate() == viewedDay) TIME.format(zoned) else DATE_TIME.format(zoned)
        }
        return "${format(startMs)} – ${format(endMs)}"
    }

    /** Oturumun görüntülenen güne düşen kısmı (ms). */
    fun clippedMs(startMs: Long, endMs: Long, viewedDay: LocalDate, zone: ZoneId): Long {
        val dayStart = viewedDay.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = viewedDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return (minOf(endMs, dayEnd) - maxOf(startMs, dayStart)).coerceAtLeast(0L)
    }
}
