package com.talhacloud.core.common

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Formats an epoch-millis timestamp for display in the user's locale. */
fun formatTimestamp(millis: Long, locale: Locale = Locale.getDefault()): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

/** Formats a byte count as e.g. "1.5 GB". Used once real Drive quota data exists (Part 3). */
fun formatBytes(bytes: Long, locale: Locale = Locale.getDefault()): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return String.format(locale, "%.1f %s", value, units[index])
}
