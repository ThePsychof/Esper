package com.thepsychof.esper.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object WatchTimestamp {
    private val traktFormatter = DateTimeFormatter
        .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
        .withZone(ZoneOffset.UTC)

    fun toTraktUtc(epochMillis: Long): String =
        traktFormatter.format(Instant.ofEpochMilli(epochMillis))

    fun normalizeTraktUtc(timestamp: String): String =
        traktFormatter.format(Instant.parse(timestamp))

    fun fromLocalDateTime(localDateTime: LocalDateTime, zoneId: ZoneId): Long =
        localDateTime.atZone(zoneId).toInstant().toEpochMilli()

    fun formatLocal(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
            .withLocale(locale)
            .format(Instant.ofEpochMilli(epochMillis).atZone(zoneId))
}
