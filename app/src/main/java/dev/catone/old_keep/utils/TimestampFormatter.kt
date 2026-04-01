package dev.catone.old_keep.utils

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimestampFormatter {
    private val format = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())

    fun format(timestamp: Long): String {
        return format.format(Date(timestamp))
    }
}
