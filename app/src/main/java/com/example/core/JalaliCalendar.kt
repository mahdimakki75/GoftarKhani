package com.example.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PersianSeason(val code: Int, val labelFa: String, val sortOrder: Int) {
    SPRING(1, "بهار", 1),
    SUMMER(2, "تابستان", 2),
    AUTUMN(3, "پاییز", 3),
    WINTER(4, "زمستان", 4);

    companion object {
        fun fromMonth(month: Int): PersianSeason = when (month) {
            in 1..3 -> SPRING
            in 4..6 -> SUMMER
            in 7..9 -> AUTUMN
            in 10..12 -> WINTER
            else -> throw IllegalArgumentException("Invalid Jalali month: $month")
        }

        fun fromCode(code: Int): PersianSeason? = entries.firstOrNull { it.code == code }
    }
}

data class JalaliDate(
    val year: Int,
    val month: Int,
    val day: Int
) : Comparable<JalaliDate> {
    init {
        require(JalaliCalendar.isValid(year, month, day)) {
            "Invalid Jalali date: $year/$month/$day"
        }
    }

    val sortKey: Int get() = year * 10000 + month * 100 + day

    val season: PersianSeason get() = PersianSeason.fromMonth(month)

    /** Always YYYY/MM/DD with Persian digits for display inside an LTR container. */
    fun formatPersian(): String {
        val raw = String.format(Locale.US, "%04d/%02d/%02d", year, month, day)
        return PersianDigits.toPersian(raw)
    }

    fun folderTitle(): String = "${season.labelFa} ${PersianDigits.toPersian(year.toString())}"

    override fun compareTo(other: JalaliDate): Int = this.sortKey.compareTo(other.sortKey)
}

object PersianDigits {
    private val latinToPersianMap = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

    fun toLatin(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> sb.append((ch - '۰' + '0'.code).toChar())
                in '٠'..'٩' -> sb.append((ch - '٠' + '0'.code).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun toPersian(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '0'..'9' -> sb.append(latinToPersianMap[ch - '0'])
                in '٠'..'٩' -> sb.append(latinToPersianMap[ch - '٠'])
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun toPersian(value: Int): String = toPersian(value.toString())
}

object JalaliCalendar {
    private val numericDateRegex = Regex("""(\d{4})\s*[/\-\.]\s*(\d{1,2})\s*[/\-\.]\s*(\d{1,2})""")
    private val reversedNumericRegex = Regex("""(\d{1,2})\s*[/\-\.]\s*(\d{1,2})\s*[/\-\.]\s*(\d{4})""")

    private val monthNameMap = mapOf(
        "فروردین" to 1,
        "اردیبهشت" to 2,
        "خرداد" to 3,
        "تیر" to 4,
        "مرداد" to 5,
        "شهریور" to 6,
        "مهر" to 7,
        "آبان" to 8,
        "ابان" to 8,
        "آذر" to 9,
        "اذر" to 9,
        "دی" to 10,
        "بهمن" to 11,
        "اسفند" to 12
    )

    private val monthNamesPattern = monthNameMap.keys.sortedByDescending { it.length }.joinToString("|")
    private val textualDateRegex = Regex("""(\d{1,2})\s+($monthNamesPattern)\s+(\d{4})""")

    /**
     * Exact Iranian Solar Hijri leap year check based on the standard Jalaali algorithm
     * breaks table (covering years -61 to 3177 accurately, matching the official Iranian calendar).
     */
    private val breaks = intArrayOf(
        -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181,
        1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178
    )

    fun isLeapYear(jy: Int): Boolean {
        if (jy < breaks.first() || jy >= breaks.last()) {
            val rem = ((jy + 38) % 33 + 33) % 33
            return rem in setOf(1, 5, 9, 13, 17, 22, 26, 30)
        }
        var jp = breaks[0]
        var jump = 0
        for (i in 1 until breaks.size) {
            val jm = breaks[i]
            jump = jm - jp
            if (jy < jm) break
            jp = jm
        }
        var n = jy - jp
        if (jump - n < 6) {
            n = n - jump + ((jump + 4) / 33) * 33
        }
        var leap = (((n + 1) % 33) - 1) % 4
        if (leap == -1) leap = 4
        return leap == 0
    }

    fun daysInMonth(year: Int, month: Int): Int = when (month) {
        in 1..6 -> 31
        in 7..11 -> 30
        12 -> if (isLeapYear(year)) 30 else 29
        else -> 0
    }

    fun isValid(year: Int, month: Int, day: Int): Boolean {
        if (year !in 1200..1600) return false
        if (month !in 1..12) return false
        val maxDay = daysInMonth(year, month)
        return day in 1..maxDay
    }

    /**
     * Parses a Jalali date string containing Persian, Arabic, or Latin digits.
     * Supports YYYY/MM/DD (1- or 2-digit month/day), YYYY-MM-DD, DD/MM/YYYY, and "DD ماه YYYY".
     * Never converts from Gregorian when input is already Jalali.
     */
    fun parse(raw: String?): JalaliDate? {
        if (raw.isNullOrBlank()) return null
        val cleaned = PersianDigits.toLatin(raw)
            .replace('\u200c', ' ')
            .replace('\u200e', ' ')
            .replace('\u200f', ' ')
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .trim()

        // 1. YYYY/MM/DD or YYYY-MM-DD or YYYY.MM.DD
        numericDateRegex.find(cleaned)?.let { match ->
            val y = match.groupValues[1].toIntOrNull()
            val m = match.groupValues[2].toIntOrNull()
            val d = match.groupValues[3].toIntOrNull()
            if (y != null && m != null && d != null && isValid(y, m, d)) {
                return JalaliDate(y, m, d)
            }
        }

        // 2. DD/MM/YYYY
        reversedNumericRegex.find(cleaned)?.let { match ->
            val d = match.groupValues[1].toIntOrNull()
            val m = match.groupValues[2].toIntOrNull()
            val y = match.groupValues[3].toIntOrNull()
            if (y != null && m != null && d != null && isValid(y, m, d)) {
                return JalaliDate(y, m, d)
            }
        }

        // 3. Textual Persian date like "28 آذر 1405" or "۲۹ اسفند ۱۴۰۴"
        textualDateRegex.find(cleaned)?.let { match ->
            val d = match.groupValues[1].toIntOrNull()
            val mName = match.groupValues[2]
            val y = match.groupValues[3].toIntOrNull()
            val m = monthNameMap[mName]
            if (y != null && m != null && d != null && isValid(y, m, d)) {
                return JalaliDate(y, m, d)
            }
        }

        return null
    }

    /** Formats an epoch timestamp (for sync status logs ONLY, never for message publication date). */
    fun formatTimestampForDisplay(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = epochMs
        val gy = cal.get(java.util.Calendar.YEAR)
        val gm = cal.get(java.util.Calendar.MONTH) + 1
        val gd = cal.get(java.util.Calendar.DAY_OF_MONTH)
        val jalali = gregorianToJalali(gy, gm, gd)
        val timeStr = SimpleDateFormat("HH:mm", Locale.US).format(Date(epochMs))
        return "${jalali.formatPersian()} - ${PersianDigits.toPersian(timeStr)}"
    }

    /** Standard Gregorian -> Jalali conversion strictly for displaying current system sync timestamps. */
    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): JalaliDate {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) + ((gy2 + 399) / 400) + gd + gdm[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return JalaliDate(jy, jm, jd)
    }
}
