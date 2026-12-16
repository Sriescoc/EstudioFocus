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
 * Foto del ritmo. Las metas por dia salen de lo que cabe en cada dia: un dia de semana tiene
 * 280 minutos de estudio y un sabado 200, asi que al sabado le tocan menos items. El plan se
 * reparte por capacidad, no por un promedio plano.
 */
class Pace(
    val state: PaceState,
    val expected: Int,
    val done: Int,
    val diff: Int,
    val dayNumber: Int,
    val daysTotal: Int,
    val daysLeft: Int,
    /** Items que tocan hoy, segun los minutos que caben hoy. */
    val todayTarget: Int,
    /** Items que tocan el proximo dia de estudio. */
    val tomorrowTarget: Int,
    /** "Mañana" o el nombre del dia, cuando el proximo dia de estudio no es mañana. */
    val tomorrowLabel: String,
    /** Items que pide un dia de semana cualquiera con lo que queda del plan. */
    val weekdayTarget: Int,
    /** Items que pide un sabado con lo que queda del plan. */
    val saturdayTarget: Int,
    val todayMinutes: Int,
    val totalItems: Int,
    /** Items que todavia te faltan para cumplir lo de hoy. */
    val faltaHoy: Int = 0
) {
    /** El primer dia del plan no se compara con nada: solo importa lo de hoy. */
    val firstDay: Boolean get() = state == PaceState.DIA_UNO

    val mensaje: String
        get() = when {
            firstDay -> "Hoy te toca ${items(todayTarget)}."
            faltaHoy > 0 -> "Te faltan ${items(faltaHoy)} para lo de hoy."
            diff == 0 -> "Vas justo en el promedio del plan."
            diff < 0 -> "Vas ${items(-diff)} bajo el promedio del plan."
            else -> "Vas ${items(diff)} sobre el promedio del plan."
        }

    /** Solo se muestra cuando el plan ya lleva dias: el primer dia no tiene comparacion. */
    val detalle: String
        get() = if (firstDay) {
            "Un día de semana pide ${items(weekdayTarget)} y un sábado ${items(saturdayTarget)} · " +
                "quedan ${days(daysLeft)} de estudio después de hoy."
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
        val ayer = Calendar.getInstance().apply {
            timeInMillis = hoy
            add(Calendar.DAY_OF_YEAR, -1)
        }.timeInMillis

        // Dias de estudio que quedan, para el conteo de dias y los minutos de hoy.
        val diasRestantes = StudyCalendar.studyDaysFrom(hoy, examen - 86_400_000L)
        val caps = diasRestantes.map { Schedule.capacityMinutes(it) }
        val capHoy = caps.firstOrNull() ?: 0
        val capManana = caps.getOrNull(1) ?: 0

        // La cuota diaria no se recalcula: se congelo el primer dia del plan y es la misma
        // todos los dias. Antes se repartia de nuevo en cada arranque y por eso subia sola.
        val cuotaSemana = state.quotaWeekday
        val cuotaSabado = state.quotaSaturday
        fun cuotaDe(millis: Long): Int = when {
            !StudyCalendar.isStudyDay(millis) -> 0
            esSabado(millis) -> cuotaSabado
            else -> cuotaSemana
        }

        // Dias de estudio ya pasados (sin contar hoy).
        val pasados = if (start > ayer) 0 else StudyCalendar.studyDaysBetween(start, ayer)
        val diasPasados = if (pasados <= 0) emptyList() else StudyCalendar.studyDaysFrom(start, ayer)

        // Lo que deberia llevar al empezar hoy: la cuota congelada de cada dia ya pasado.
        val esperado = diasPasados.sumOf { cuotaDe(it) }.coerceAtMost(total)

        val diasTotales = pasados + diasRestantes.size
        val quedan = (diasRestantes.size - 1).coerceAtLeast(0)

        // Lo que toca hoy: la cuota congelada del tipo de dia, o nada si ya no queda nada.
        val faltan = (total - done).coerceAtLeast(0)
        val metaHoy = if (faltan == 0) 0 else cuotaDe(hoy)
        val metaManana = if (faltan == 0 || capManana == 0) 0
        else diasRestantes.getOrNull(1)?.let { cuotaDe(it) } ?: 0

        val metaSemana = if (faltan == 0) 0 else cuotaSemana
        val metaSabado = if (faltan == 0) 0 else cuotaSabado

        val ratio = if (esperado <= 0) 1.0 else done.toDouble() / esperado.toDouble()
        // Regla unica: mientras te falte algo de hoy no podes figurar adelantado.
        val hoyHechos = state.marksToday(now)
        val faltaHoy = (metaHoy - hoyHechos).coerceAtLeast(0)
        val estado = when {
            pasados <= 0 -> PaceState.DIA_UNO
            ratio < 0.40 -> PaceState.MUY_ATRASADO
            ratio < 0.75 -> PaceState.ATRASADO
            ratio <= 1.25 -> PaceState.AL_DIA
            faltaHoy > 0 -> PaceState.AL_DIA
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
            todayTarget = metaHoy,
            tomorrowTarget = metaManana,
            tomorrowLabel = etiquetaProximoDia(hoy, diasRestantes),
            weekdayTarget = metaSemana,
            saturdayTarget = metaSabado,
            todayMinutes = capHoy,
            totalItems = total,
            faltaHoy = faltaHoy
        )
    }

    /** True si esa medianoche cae en sabado. */
    private fun esSabado(millis: Long): Boolean {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY
    }

    /** "Mañana" cuando el proximo dia de estudio es mañana; si no, el nombre del dia. */
    private fun etiquetaProximoDia(hoy: Long, diasRestantes: List<Long>): String {
        val proximo = diasRestantes.getOrNull(1) ?: return "El próximo día de estudio"
        if (proximo == hoy + 86_400_000L) return "Mañana"
        val c = Calendar.getInstance()
        c.timeInMillis = proximo
        return when (c.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "El lunes"
            Calendar.TUESDAY -> "El martes"
            Calendar.WEDNESDAY -> "El miércoles"
            Calendar.THURSDAY -> "El jueves"
            Calendar.FRIDAY -> "El viernes"
            Calendar.SATURDAY -> "El sábado"
            else -> "El domingo"
        }
    }
}
