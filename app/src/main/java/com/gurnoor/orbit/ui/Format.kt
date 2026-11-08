package com.gurnoor.orbit.ui

import android.content.Context
import com.gurnoor.orbit.R
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Small formatting helpers so screens read like the Figma copy. */
object Format {
    private val hm = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val kicker = DateTimeFormatter.ofPattern("EEE · d MMM", Locale.UK)
    private val longDate = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.UK)
    private val dayName = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.UK)
    private val shortDay = DateTimeFormatter.ofPattern("EEE", Locale.UK)

    fun time(t: LocalTime): String = t.format(hm)
    fun time(t: LocalDateTime): String = t.format(hm)
    fun minutes(m: Int): String = time(LocalTime.of((m / 60) % 24, m % 60))

    /** "SUN · 8 NOV" */
    fun kickerDate(d: LocalDate): String = d.format(kicker).uppercase(Locale.UK)

    /** "Sunday, 1 Nov" */
    fun longDate(d: LocalDate): String = d.format(longDate)
    fun dayName(d: LocalDate): String = d.format(dayName)
    fun weekday(d: LocalDate): String = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.UK)
    fun monthName(d: LocalDate): String = d.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.UK)
    fun weekdayLetter(d: LocalDate): String = d.format(shortDay).take(1)

    fun number(n: Int): String = NumberFormat.getIntegerInstance(Locale.UK).format(n)

    /** Gentle relative age for dump items and notes: "14:02", "Yesterday", "3 days ago". */
    fun relative(context: Context, at: LocalDateTime, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(at.toLocalDate(), today)
        return when {
            days <= 0 -> time(at)
            days == 1L -> context.getString(R.string.time_yesterday)
            else -> context.getString(R.string.time_days_ago, days.toInt())
        }
    }

    /** Lower-case variant used inside note meta: "today", "2 days ago", "last week", "Thu". */
    fun noteAge(context: Context, at: LocalDateTime, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(at.toLocalDate(), today)
        return when {
            days <= 0 -> context.getString(R.string.meta_today)
            days == 1L -> context.getString(R.string.meta_yesterday)
            days < 4 -> context.getString(R.string.time_days_ago, days.toInt())
            days < 7 -> at.format(shortDay)
            days < 14 -> context.getString(R.string.meta_last_week)
            else -> at.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
        }
    }

    /** Dump age for plan candidates: "Dump · today / yesterday / N days old". */
    fun dumpAge(context: Context, at: LocalDateTime, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(at.toLocalDate(), today)
        return when {
            days <= 0 -> context.getString(R.string.candidate_meta_dump_today)
            days == 1L -> context.getString(R.string.candidate_meta_dump_yesterday)
            else -> context.getString(R.string.candidate_meta_dump_days, days.toInt())
        }
    }
}
