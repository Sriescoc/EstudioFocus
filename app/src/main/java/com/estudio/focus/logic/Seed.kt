package com.estudio.focus.logic

import com.estudio.focus.model.AppState
import java.util.Calendar

/**
 * Datos de ejemplo para las capturas del build. Solo se activan con un intent explicito
 * ("--es seed atrasado|aldia|adelantado"); en uso normal no se ejecutan nunca.
 */
object Seed {

    fun apply(state: AppState, kind: String, now: Long = System.currentTimeMillis()) {
        // Plan que empezo hace seis dias de estudio.
        val inicio = atras(now, 6)
        state.planStartMillis = inicio
        state.marksByDay.clear()
        for (c in state.courses) {
            c.doneClases.clear()
            c.doneAyudantias.clear()
        }
        when (kind) {
            "atrasado" -> {
                // 8 items: el plan ya pedia 28 a esta altura.
                marcar(state, "corp_fin", 5, 3)
                repartir(state, listOf(1, 1, 3, 0, 0, 3), now)
            }
            "aldia" -> {
                marcar(state, "corp_fin", 12, 6)
                marcar(state, "fin_analysis", 10, 0)
                repartir(state, listOf(4, 5, 5, 5, 5, 4), now)
            }
            "adelantado" -> {
                marcar(state, "corp_fin", 17, 10)
                marcar(state, "fin_analysis", 20, 5)
                marcar(state, "intl_fin", 18, 0)
                repartir(state, listOf(10, 12, 12, 12, 12, 12), now)
            }
        }
        state.activeCourseId = state.courses.firstOrNull()?.id
    }

    private fun marcar(state: AppState, courseId: String, clases: Int, ayudantias: Int) {
        val c = state.courses.firstOrNull { it.id == courseId } ?: return
        for (n in 1..clases.coerceAtMost(c.totalClases)) c.doneClases.add(n)
        for (n in 1..ayudantias.coerceAtMost(c.totalAyudantias)) c.doneAyudantias.add(n)
    }

    /** Reparte las marcas en los ultimos dias de estudio, terminando hoy. */
    private fun repartir(state: AppState, porDia: List<Int>, now: Long) {
        var cursor = now
        for (i in porDia.indices.reversed()) {
            while (!StudyCalendar.isStudyDay(cursor)) {
                cursor = atras(cursor, 1)
            }
            state.marksByDay[state.dayKey(cursor)] = porDia[i]
            cursor = atras(cursor, 1)
        }
    }

    private fun atras(now: Long, dias: Int): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        var faltan = dias
        while (faltan > 0) {
            c.add(Calendar.DAY_OF_YEAR, -1)
            if (StudyCalendar.isStudyDay(c.timeInMillis)) faltan--
        }
        return c.timeInMillis
    }
}
