package com.jmdx.campus.core.time

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object WeekCalculator {

    fun currentWeek(semesterStart: LocalDate, today: LocalDate = LocalDate.now()): Int {
        if (today.isBefore(semesterStart)) return 1
        val weeks = ChronoUnit.WEEKS.between(semesterStart, today).toInt() + 1
        return weeks.coerceIn(1, 30)
    }

    fun todayDayOfWeek(today: LocalDate = LocalDate.now()): Int = today.dayOfWeek.value

    fun isWeekend(today: LocalDate = LocalDate.now()): Boolean =
        today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
}
