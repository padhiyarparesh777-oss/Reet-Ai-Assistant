package com.reet.reetu2.util

import com.reet.reetu2.core.DateBucket
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Pure date grouping helpers used by the sidebar and library. */
object TimeUtils {

    private val dayFormatter = DateTimeFormatter.ofPattern("d MMM")
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, HH:mm")

    fun bucketFor(timestamp: Long, today: LocalDate = LocalDate.now()): DateBucket {
        val date = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(date, today)
        return when {
            days <= 0 -> DateBucket.TODAY
            days == 1L -> DateBucket.YESTERDAY
            days <= 7L -> DateBucket.PREVIOUS_7_DAYS
            days <= 30L -> DateBucket.PREVIOUS_30_DAYS
            else -> DateBucket.OLDER
        }
    }

    fun groupByBucket(
        timestamps: List<Pair<Long, String>>,
        today: LocalDate = LocalDate.now(),
    ): List<Pair<DateBucket, List<String>>> {
        val grouped = linkedMapOf<DateBucket, MutableList<String>>()
        timestamps.forEach { (time, label) ->
            grouped.getOrPut(bucketFor(time, today)) { mutableListOf() }.add(label)
        }
        return DateBucket.entries.mapNotNull { bucket ->
            grouped[bucket]?.let { bucket to it.toList() }
        }
    }

    fun shortDate(timestamp: Long): String =
        Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(dayFormatter)

    fun dateTime(timestamp: Long): String =
        Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(dateTimeFormatter)

    fun humanSize(bytes: Long): String {
        if (bytes <= 0) return "—"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }
}
