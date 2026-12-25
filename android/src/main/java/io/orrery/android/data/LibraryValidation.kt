package io.orrery.android.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal object LibraryValidation {
    private val supportedAccents = setOf("crimson", "teal", "cyan", "amber", "rose")

    fun isSupportedAccent(value: String): Boolean = value in supportedAccents

    fun requiredStudentPlacement(value: String, label: String): String {
        val clean = value.trim()
        require(clean.isNotEmpty()) { "$label is required for student registration" }
        require(clean.length <= 40) { "$label must be 40 characters or fewer" }
        return clean
    }

    fun requiredText(value: String, label: String, maxLength: Int): String {
        val clean = value.trim()
        require(clean.isNotEmpty()) { "$label is required" }
        require(clean.length <= maxLength) { "$label must be $maxLength characters or fewer" }
        return clean
    }

    fun optionalText(value: String, label: String, maxLength: Int): String {
        val clean = value.trim()
        require(clean.length <= maxLength) { "$label must be $maxLength characters or fewer" }
        return clean
    }

    fun normalizedIsbn(value: String): String = value.filterNot(Char::isWhitespace).replace("-", "").uppercase()

    fun isValidIsbn(value: String): Boolean {
        val isbn = normalizedIsbn(value)
        return when (isbn.length) {
            10 -> {
                if (!isbn.take(9).all(Char::isDigit) || !(isbn.last().isDigit() || isbn.last() == 'X')) return false
                val sum = isbn.take(9).mapIndexed { index, char -> (10 - index) * char.digitToInt() }.sum() +
                    if (isbn.last() == 'X') 10 else isbn.last().digitToInt()
                sum % 11 == 0
            }
            13 -> {
                if (!isbn.all(Char::isDigit)) return false
                isbn.mapIndexed { index, char -> char.digitToInt() * if (index % 2 == 0) 1 else 3 }.sum() % 10 == 0
            }
            else -> false
        }
    }

    fun finePaise(dueOn: LocalDate, returnedOn: LocalDate, dailyFinePaise: Long): Long {
        require(dailyFinePaise >= 0) { "Daily fine cannot be negative" }
        val overdueDays = maxOf(0L, ChronoUnit.DAYS.between(dueOn, returnedOn))
        return Math.multiplyExact(overdueDays, dailyFinePaise)
    }
}
