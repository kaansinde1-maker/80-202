package com.pareto.timetracker.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/** Geriye dönük kayıt girişinin saf (Android'siz) kuralları: kısa saat yazımı, gece vardiyası, gelecek kontrolü. */
object ManualEntry {

    sealed interface Resolution {
        /** Başlangıç veya bitiş henüz girilmedi. */
        data object Incomplete : Resolution

        /** Saat biçimi geçersiz ya da başlangıç = bitiş. */
        data object InvalidTime : Resolution

        /** Bitiş şu andan sonra. */
        data object Future : Resolution

        data class Valid(val startMs: Long, val endMs: Long, val endsNextDay: Boolean) : Resolution
    }

    /**
     * Rakamlarla yazılan saat: "8" -> 08:00, "20" -> 20:00, "800" -> 08:00, "0830" -> 08:30, "2000" -> 20:00.
     * Geçersizse null.
     */
    fun parseTime(digits: String): LocalTime? {
        if (digits.isEmpty() || digits.length > 4 || !digits.all { it in '0'..'9' }) return null
        val hour: Int
        val minute: Int
        when (digits.length) {
            1, 2 -> {
                hour = digits.toInt()
                minute = 0
            }
            3 -> {
                hour = digits.substring(0, 1).toInt()
                minute = digits.substring(1).toInt()
            }
            else -> {
                hour = digits.substring(0, 2).toInt()
                minute = digits.substring(2).toInt()
            }
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }

    /** "HHmm" (örn. 0800). */
    fun digitsOf(time: LocalTime): String =
        String.format(Locale.ROOT, "%02d%02d", time.hour, time.minute)

    /**
     * Seçilen [day] ve iki saatten başlangıç/bitiş zamanını üretir. Bitiş başlangıçtan önceyse
     * (veya aynı dakikaysa değil, o geçersizdir) bitiş ertesi güne sarkar (gece vardiyası).
     * Bitişi [nowMs]'den sonra olan kayıt gelecek sayılır.
     */
    fun resolve(
        day: LocalDate,
        startDigits: String,
        endDigits: String,
        zone: ZoneId,
        nowMs: Long,
    ): Resolution {
        if (startDigits.isEmpty() || endDigits.isEmpty()) return Resolution.Incomplete
        val start = parseTime(startDigits) ?: return Resolution.InvalidTime
        val end = parseTime(endDigits) ?: return Resolution.InvalidTime
        if (start == end) return Resolution.InvalidTime

        val startAt = day.atTime(start)
        var endAt = day.atTime(end)
        val endsNextDay = endAt.isBefore(startAt)
        if (endsNextDay) endAt = endAt.plusDays(1)

        val startMs = startAt.atZone(zone).toInstant().toEpochMilli()
        val endMs = endAt.atZone(zone).toInstant().toEpochMilli()
        if (endMs > nowMs) return Resolution.Future
        if (endMs <= startMs) return Resolution.InvalidTime
        return Resolution.Valid(startMs, endMs, endsNextDay)
    }
}
