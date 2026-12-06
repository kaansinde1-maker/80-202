package com.pareto.timetracker.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * Geriye dönük kayıt girişinin saf (Android'siz) kuralları. Tek kontrol: saat tam 4 rakam olmalı ve
 * geçerli bir saat olmalı (00:00–23:59). Çakışma ve "gelecek saat" kontrolü yoktur; istediğin saati yazabilirsin.
 */
object ManualEntry {

    sealed interface Resolution {
        /** Başlangıç veya bitiş henüz 4 haneye tamamlanmadı. */
        data object Incomplete : Resolution

        /** 4 hane girildi ama geçerli bir saat değil (örn. 2575). */
        data object InvalidTime : Resolution

        data class Valid(val startMs: Long, val endMs: Long, val endsNextDay: Boolean) : Resolution
    }

    /** Tam 4 rakam ("0800", "2000") ve geçerli saat (00–23 : 00–59). Aksi halde null. */
    fun parseTime(digits: String): LocalTime? {
        if (digits.length != 4 || !digits.all { it in '0'..'9' }) return null
        val hour = digits.substring(0, 2).toInt()
        val minute = digits.substring(2).toInt()
        if (hour > 23 || minute > 59) return null
        return LocalTime.of(hour, minute)
    }

    /** Alan 4 haneye ulaştı ama geçerli bir saat değil (yazarken, 4 haneden önce hata gösterilmez). */
    fun isInvalid(digits: String): Boolean = digits.length == 4 && parseTime(digits) == null

    /** "HHmm" (örn. 0800). */
    fun digitsOf(time: LocalTime): String =
        String.format(Locale.ROOT, "%02d%02d", time.hour, time.minute)

    /**
     * Seçilen [day] ve iki saatten başlangıç/bitiş zamanını üretir. Bitiş başlangıçtan önceyse ya da aynıysa bitiş
     * ertesi güne sarkar (gece vardiyası; aynı saat = tam 24 saat), böylece kayıt hiçbir zaman 24 saati aşmaz.
     */
    fun resolve(day: LocalDate, startDigits: String, endDigits: String, zone: ZoneId): Resolution {
        if (startDigits.length < 4 || endDigits.length < 4) return Resolution.Incomplete
        val start = parseTime(startDigits) ?: return Resolution.InvalidTime
        val end = parseTime(endDigits) ?: return Resolution.InvalidTime

        val startAt = day.atTime(start)
        var endAt = day.atTime(end)
        val endsNextDay = !endAt.isAfter(startAt)
        if (endsNextDay) endAt = endAt.plusDays(1)

        val startMs = startAt.atZone(zone).toInstant().toEpochMilli()
        val endMs = endAt.atZone(zone).toInstant().toEpochMilli()
        if (endMs <= startMs) return Resolution.InvalidTime // yalnızca saat dilimi geçiş boşluğu gibi uç durumlar
        return Resolution.Valid(startMs, endMs, endsNextDay)
    }
}
