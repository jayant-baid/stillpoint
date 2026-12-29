package com.stillpoint.app.core

import java.time.LocalDate
import java.time.LocalDateTime

object ResetClock {
    /**
     * The usage day that [now] belongs to. With a 6:00 AM reset, 1:00 AM on the 7th still belongs
     * to the 6th, so time used on the 6th keeps counting until 6:00 AM.
     */
    fun dayKey(now: LocalDateTime, resetMinute: Int): String =
        now.minusMinutes(resetMinute.toLong()).toLocalDate().toString()

    /**
     * The usage day to go by when the clock says [day] and time was last counted on [counted]. It never
     * goes back to the day before, so moving to another time zone and back doesn't clear what was used.
     */
    fun notBefore(day: String, counted: String): String =
        if (counted == LocalDate.parse(day).plusDays(1).toString()) counted else day

    /** When the usage day [dayKey] began: its date at the reset time. */
    fun dayStart(dayKey: String, resetMinute: Int): LocalDateTime =
        LocalDate.parse(dayKey).atStartOfDay().plusMinutes(resetMinute.toLong())
}
