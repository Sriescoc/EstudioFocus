package com.estudio.focus.logic

import com.estudio.focus.model.AppState
import java.util.Calendar

enum class Phase { SESION, PAUSA, LIBRE, DOMINGO, FERIADO, PRUEBA }

class Status(
    val phase: Phase,
    val locked: Boolean,
    val title: String,
    val subtitle: String,
    val secondsLeft: Long,
    val fraction: Float,
    val skipped: Boolean = false
) {
    val countdown: String
        get() {
            val s = secondsLeft.coerceAtLeast(0L)
            val h = s / 3600
            val m = (s % 3600) / 60
            val sec = s % 60
            return if (h > 0) String.format("%d:%02d:%02d", h, m, sec)
            else String.format("%02d:%02d", m, sec)
        }
}

/** Horario fijo de estudio (mismo de la v1): bloques de 50 minutos con mini-breaks de 10. */
object Schedule {

    private class Window(
        val start: Int,
        val end: Int,
        val phase: Phase,
        val title: String,
        val subtitle: String
    )

    private val windows = listOf(
        Window(600, 630, Phase.LIBRE, "Preparación", "Elige el ramo del bloque de la mañana."),
        Window(630, 680, Phase.SESION, "Mañana · Sesión 1 de 3", "Enfoque activo. El bloqueo se suelta en el mini-break."),
        Window(680, 690, Phase.PAUSA, "Mini-break 1", "10 minutos libres. Después vuelve el bloqueo."),
        Window(690, 740, Phase.SESION, "Mañana · Sesión 2 de 3", "Mismo ramo, sigue donde quedaste."),
        Window(740, 750, Phase.PAUSA, "Mini-break 2", "10 minutos libres. Última sesión de la mañana después."),
        Window(750, 800, Phase.SESION, "Mañana · Sesión 3 de 3", "Cierre de la mañana."),
        Window(800, 810, Phase.PAUSA, "Pausa", "Marca lo que alcanzaste a ver antes de almorzar."),
        Window(810, 960, Phase.LIBRE, "Almuerzo", "Teléfono libre. El bloque de la tarde parte a las 16:00."),
        Window(960, 1010, Phase.SESION, "Tarde · Sesión 1 de 2", "Enfoque activo."),
        Window(1010, 1020, Phase.PAUSA, "Mini-break 3", "10 minutos libres."),
        Window(1020, 1070, Phase.SESION, "Tarde · Sesión 2 de 2", "Última sesión del día."),
        Window(1070, 1080, Phase.PAUSA, "Pre-cierre", "Marca el avance del bloque de la tarde."),
        Window(1080, 1110, Phase.LIBRE, "Cierre del día", "Revisa tu avance y el plan de mañana.")
    )

    fun status(state: AppState, now: Long = System.currentTimeMillis()): Status {
        if (state.testLockUntil > now) {
            val left = (state.testLockUntil - now) / 1000L
            return Status(Phase.PRUEBA, true, "Prueba de bloqueo", "Se suelta solo cuando termine la cuenta.", left, 1f)
        }

        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
            return Status(Phase.DOMINGO, false, "Domingo libre", "Hoy no hay bloqueo ni cuenta como día de estudio.", 0L, 0f)
        }
        if (StudyCalendar.isHoliday(now)) {
            return Status(
                Phase.FERIADO, false, "Feriado libre",
                "Hoy no hay bloqueo ni cuenta como día de estudio.", 0L, 0f
            )
        }

        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val w = windows.firstOrNull { minutes >= it.start && minutes < it.end }
            ?: return Status(Phase.LIBRE, false, "Fuera de horario", "Sin bloqueo. Puedes adelantar materia cuando quieras.", 0L, 0f)

        val endMillis = atMinuteOfDay(now, w.end)
        val startMillis = atMinuteOfDay(now, w.start)
        val total = (endMillis - startMillis).coerceAtLeast(1L).toFloat()
        val fraction = ((now - startMillis).toFloat() / total).coerceIn(0f, 1f)
        val secondsLeft = (endMillis - now) / 1000L

        val skipped = state.sessionSkippedUntil >= endMillis
        val locked = w.phase == Phase.SESION && state.lockEnabled && !skipped

        val subtitle = when {
            skipped -> "Sesión terminada antes. El bloqueo vuelve en el próximo tramo."
            w.phase == Phase.SESION && !state.lockEnabled -> "Bloqueo desactivado en Ajustes."
            else -> w.subtitle
        }

        return Status(w.phase, locked, w.title, subtitle, secondsLeft, fraction, skipped)
    }

    fun endOfCurrentWindow(state: AppState, now: Long = System.currentTimeMillis()): Long {
        if (state.testLockUntil > now) return state.testLockUntil
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val w = windows.firstOrNull { minutes >= it.start && minutes < it.end } ?: return now
        return atMinuteOfDay(now, w.end)
    }

    private fun atMinuteOfDay(reference: Long, minuteOfDay: Int): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = reference
        c.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        c.set(Calendar.MINUTE, minuteOfDay % 60)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}
