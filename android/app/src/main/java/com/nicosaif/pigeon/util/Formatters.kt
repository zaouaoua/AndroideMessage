package com.nicosaif.pigeon.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object Formatters {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
    private val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(Locale.FRANCE)

    /** Heure du message, par exemple « 14:05 ». */
    fun time(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        timeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    /** Heure si le message date d'aujourd'hui, sinon la date courte. */
    fun conversationTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val dateTime = Instant.ofEpochMilli(epochMs).atZone(zone)
        return if (dateTime.toLocalDate() == LocalDate.now(zone)) {
            timeFormatter.format(dateTime)
        } else {
            dateFormatter.format(dateTime)
        }
    }

    /** Durée au format « m:ss ». */
    fun duration(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0) / 1000)
        return "%d:%02d".format(Locale.ROOT, totalSeconds / 60, totalSeconds % 60)
    }
}
