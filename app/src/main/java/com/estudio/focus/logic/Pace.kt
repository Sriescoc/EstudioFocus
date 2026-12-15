package com.estudio.focus.logic

import com.estudio.focus.model.AppState
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Como va el avance contra lo que deberia llevar a esta altura del plan. */
enum class PaceState(val label: String) {
    DIA_UNO("DÍA 1"),
    MUY_ATRASADO("MUY ATRASADO"),
    ATRASADO("ATRASADO"),
    AL_DIA("AL DÍA"),
    ADELANTADO("ADELANTADO"),
    MUY_ADELANTADO("MUY ADELANTADO")
}

/**
 * Foto del ritmo: lo que deberia llevar hecho, lo que lleva, y cuantos items tiene que marcar
 * mañana para volver al promedio con los dias de estudio que quedan.
 */
class Pace(
    val state: PaceState,
    val expected: Int,
    val done: Int,
    val diff: Int,
    val dayNumber: Int,
    val daysTotal: Int,
    val daysLeft: Int,
    val planPerDay: Double,
    val todayTarget: Int,
    val tomorrowTarget: Int,
    val totalItems: Int
) {
    /** El primer dia del plan no se compara con nada: solo importa lo de hoy. */
    val firstDay: Boolean get() = state == PaceState.DIA_UNO

    val mensaje: String
        get() = when {
            firstDay -> "Hoy te toca ${items(todayTarget)}."
            diff == 0 -> "Vas justo en el promedio del plan."
            diff < 0 -> "Vas ${items(-diff)} bajo el promedio del plan."
            else -> "Vas ${items(diff)} sobre el promedio del plan."
        }

    /** Solo se muestra cuando el plan ya lleva dias: el primer dia no tiene comparacion. */
    val detalle: String
        get() = if (firstDay) {
            "El plan es ${num(planPerDay)} ítems por día · quedan $daysLeft días de estudio después de hoy."
        } else {
            "Deberías llevar $expected a esta altura · día $dayNumber de $daysTotal de estudio."
        }

    companion object {
        fun num(v: Double): String =
            String.format(Locale.US, "%.1f", v).replace('.', ',')

        /** "1 ítem" / "3 ítems", sin el feo "(s)". */
        fun items(n: Int): String = "$n " + (if (n == 1) "ítem" else "ítems")

        /** "1 día" / "5 días". */
        fun days(n: Int): String = "$n " + (if (n == 1) "día" else "días")
    }
}

object PaceCalculator {

    /**
     * El plan arranca el dia en que la app vio el primer avance (o el primer dia con marcas).
     * Los dias se cuentan de estudio: sin domingos ni feriados.
     */
    fun compute(state: AppState, now: Long = System.currentTimeMillis()): Pace {
        val total = state.totalItems
        val done = state.totalHechos
        val start = state.planStart(now)
        val hoy = AppState.startOfDay(now)
        val examen = AppState.startOfDay(state.examMillis)

        // Dias de estudio ya pasados (sin contar hoy) y dias de estudio que quedan (sin hoy).
        val ayer = Calendar.getInstance().apply {
            timeInMillis = hoy
            add(Calendar.DAY_OF_YEAR, -1)
        }.timeInMillis
        val pasados = if (start > ayer) 0 else StudyCalendar.studyDaysBetween(start, ayer)
        // Dias de estudio que quedan contando hoy (el dia del examen no entra).
        val quedanConHoy = StudyCalendar.countLeft(hoy, examen).studyDays
        val quedan = (quedanConHoy - 1).coerceAtLeast(0)

        val diasTotales = pasados + quedanConHoy
        val planPorDia = if (diasTotales > 0) total.toDouble() / diasTotales.toDouble() else 0.0

        // Lo que deberia llevar hecho al empezar hoy.
        val esperado = if (diasTotales > 0) {
            (total.toDouble() * pasados.toDouble() / diasTotales.toDouble()).roundToInt()
        } else 0

        val faltan = (total - done).coerceAtLeast(0)
        val metaHoy = when {
            faltan == 0 -> 0
            quedanConHoy <= 0 -> faltan
            else -> ceil(faltan.toDouble() / quedanConHoy.toDouble()).toInt()
        }
        val metaManana = when {
            faltan == 0 -> 0
            quedan <= 0 -> faltan
            else -> ceil(faltan.toDouble() / quedan.toDouble()).toInt()
        }

        val ratio = if (esperado <= 0) 1.0 else done.toDouble() / esperado.toDouble()
        val estado = when {
            pasados <= 0 -> PaceState.DIA_UNO
            ratio < 0.40 -> PaceState.MUY_ATRASADO
            ratio < 0.75 -> PaceState.ATRASADO
            ratio <= 1.25 -> PaceState.AL_DIA
            ratio <= 1.80 -> PaceState.ADELANTADO
            else -> PaceState.MUY_ADELANTADO
        }

        return Pace(
            state = estado,
            expected = esperado,
            done = done,
            diff = done - esperado,
            dayNumber = (pasados + 1).coerceAtMost(diasTotales.coerceAtLeast(1)),
            daysTotal = diasTotales,
            daysLeft = quedan,
            planPerDay = planPorDia,
            todayTarget = metaHoy,
            tomorrowTarget = metaManana,
            totalItems = total
        )
    }
}
