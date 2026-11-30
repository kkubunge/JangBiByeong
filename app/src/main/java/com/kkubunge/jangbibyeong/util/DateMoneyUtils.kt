package com.kkubunge.jangbibyeong.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateMoneyUtils {
    private val kstZone: TimeZone = TimeZone.getTimeZone("Asia/Seoul")

    fun todayString(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = kstZone
        return sdf.format(Date())
    }

    fun formatTimestamp(epochMillis: Long): String {
        if (epochMillis <= 0L) return "-"
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        sdf.timeZone = kstZone
        return sdf.format(Date(epochMillis))
    }

    /**
     * YYYY-MM-DD 형식 문자열을 율리우스 일수(Epoch Day)로 변환한다.
     * 유효하지 않은 날짜면 null을 반환한다.
     */
    fun parseEpochDay(dateStr: String): Long? {
        val trimmed = dateStr.trim()
        if (trimmed.length != 10 || trimmed[4] != '-' || trimmed[7] != '-') return null
        val y = trimmed.substring(0, 4).toIntOrNull() ?: return null
        val m = trimmed.substring(5, 7).toIntOrNull() ?: return null
        val d = trimmed.substring(8, 10).toIntOrNull() ?: return null
        if (y !in 1900..2200 || m !in 1..12 || d !in 1..31) return null

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(y, m - 1, d, 0, 0, 0)
        }
        return try {
            cal.timeInMillis / 86_400_000L
        } catch (_: Exception) {
            null
        }
    }

    fun epochMillisToDateString(epochMillis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMillis))
    }

    /**
     * 시작일(포함)부터 종료일(포함)까지의 보유 일수를 반환한다 (최소 1일).
     */
    fun daysBetweenInclusive(startDate: String, endDate: String): Int? {
        val start = parseEpochDay(startDate) ?: return null
        val end = parseEpochDay(endDate) ?: return null
        val diff = (end - start).toInt()
        return if (diff >= 0) diff + 1 else 1
    }

    /**
     * 기준일로부터 목표일까지 남은 일수를 반환한다 (음수면 만료 경과).
     */
    fun daysUntil(fromDate: String, targetDate: String): Int? {
        val from = parseEpochDay(fromDate) ?: return null
        val target = parseEpochDay(targetDate) ?: return null
        return (target - from).toInt()
    }

    fun formatDurationLabel(days: Int): String {
        if (days <= 0) return "0일"
        val years = days / 365
        val months = (days % 365) / 30
        val remDays = days % 30
        return when {
            years > 0 && months > 0 -> "${years}년 ${months}개월"
            years > 0 -> "${years}년"
            months > 0 && remDays > 0 -> "${months}개월 ${remDays}일"
            months > 0 -> "${months}개월"
            else -> "${days}일"
        }
    }

    fun formatWon(amount: Long): String {
        val formatted = NumberFormat.getNumberInstance(Locale.KOREA).format(kotlin.math.abs(amount))
        return if (amount < 0) "-₩$formatted" else "₩$formatted"
    }

    fun formatCompactWon(amount: Long): String {
        val absVal = kotlin.math.abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 100_000_000L -> {
                val eok = absVal / 100_000_000.0
                "${sign}${String.format(Locale.US, "%.1f", eok)}억원"
            }
            absVal >= 10_000L -> {
                val man = absVal / 10_000L
                val cheon = (absVal % 10_000L) / 1_000L
                if (cheon > 0 && man < 100L) {
                    "${sign}${NumberFormat.getNumberInstance(Locale.KOREA).format(man)}.${cheon}만원"
                } else {
                    "${sign}${NumberFormat.getNumberInstance(Locale.KOREA).format(man)}만원"
                }
            }
            else -> formatWon(amount)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes / 1024.0
            String.format(Locale.US, "%.0f KB", kb)
        }
    }
}
