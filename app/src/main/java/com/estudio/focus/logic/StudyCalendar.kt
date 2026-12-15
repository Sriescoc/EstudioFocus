package com.estudio.focus.logic

import java.util.Calendar
import java.util.Locale

/**
 * Calendario de estudio. No todos los dias cuentan: los domingos son libres y hay feriados
 * en que tampoco se estudia. El conteo para el examen y el ritmo por dia se calculan sobre
 * los dias que de verdad se estudian.
 */
object StudyCalendar {

    /** Feriados que no son dia de estudio, ademas de los domingos. Formato MM-dd. */
    private val holidays: Set<String> = setOf("12-25", "01-01")

    private fun key(cal: Calendar): String = String.format(
        Locale.US, "%02d-%02d",
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )

    fun isHoliday(millis: Long): Boolean {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return key(c) in holidays
    }

    fun isSunday(millis: Long): Boolean {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
    }

    fun isStudyDay(millis: Long): Boolean = !isSunday(millis) && !isHoliday(millis)

    private fun midnight(millis: Long): Calendar = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    /** Cuantos dias quedan, separando los corridos de los que si son de estudio. */
    class Count(
        val studyDays: Int,
        val calendarDays: Int,
        val sundays: Int,
        val holidays: Int,
        /** 1 si el dia del examen cayo dentro del rango: nunca cuenta como dia de estudio. */
        val examDay: Int
    )

    /** Los dias de estudio entre dos fechas, contando las dos puntas, como medianoches. */
    fun studyDaysFrom(fromMillis: Long, toMillis: Long): List<Long> {
        val end = midnight(toMillis)
        val c = midnight(fromMillis)
        val out = ArrayList<Long>()
        if (c.after(end)) return out
        while (!c.after(end)) {
            if (isStudyDay(c.timeInMillis)) out.add(c.timeInMillis)
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out
    }

    /** Dias de estudio entre dos fechas, contando las dos puntas. */
    fun studyDaysBetween(fromMillis: Long, toMillis: Long): Int {
        val end = midnight(toMillis)
        val c = midnight(fromMillis)
        if (c.after(end)) return 0
        var n = 0
        while (!c.after(end)) {
            if (isStudyDay(c.timeInMillis)) n++
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return n
    }

    /**
     * Cuenta desde manana hasta el dia del examen incluido.
     * Un domingo cuenta como domingo libre; un feriado que cae domingo se cuenta como domingo.
     */
    fun countLeft(now: Long, examMillis: Long): Count {
        // Desde hoy (incluido) hasta el dia anterior al examen: el 15 no es dia de estudio.
        val end = midnight(examMillis)
        val c = midnight(now)
        var study = 0
        var calendar = 0
        var sundays = 0
        var holidays = 0
        var examDay = 0
        while (c.before(end)) {
            calendar++
            if (isSunday(c.timeInMillis)) sundays++
            else if (isHoliday(c.timeInMillis)) holidays++
            else study++
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return Count(study, calendar, sundays, holidays, examDay)
    }

    /** True si ese dia es el dia del examen: no es dia de estudio ni hay bloqueo. */
    fun isExamDay(millis: Long, examMillis: Long): Boolean =
        midnight(millis).timeInMillis == midnight(examMillis).timeInMillis
}
