package dev.catone.old_keep.services

/**
 * Enum representing recurrence frequency units. Used to replace magic strings "day", "week",
 * "month" in reminder scheduling.
 */
enum class RecurrenceUnit {
    DAY,
    WEEK,
    MONTH;

    companion object {
        /**
         * Converts a string value to a RecurrenceUnit. Supports both short forms ("day", "week",
         * "month") and long forms ("daily", "weekly", "monthly"). Returns null for invalid or null
         * input.
         */
        fun fromString(value: String?): RecurrenceUnit? =
            when (value?.lowercase()) {
                "day",
                "daily" -> DAY
                "week",
                "weekly" -> WEEK
                "month",
                "monthly" -> MONTH
                else -> null
            }

        /**
         * Converts a RecurrenceUnit to its string representation for storage. Returns the short
         * form ("day", "week", "month").
         */
        fun toString(unit: RecurrenceUnit): String =
            when (unit) {
                DAY -> "day"
                WEEK -> "week"
                MONTH -> "month"
            }
    }
}
