package com.estudio.focus.logic

import com.estudio.focus.model.AppState
import java.util.Calendar

enum class Phase { SESION, PAUSA, LIBRE, DOMINGO, FERIADO, EXAMEN, PRUEBA }

class Status(
    val phase: Phase,
    val locked: Boolean,
    val title: String,
    val subtitle: String,
    val secondsLeft: Long,
    val fraction: Float,
    val skipped: Boolean = false,
    /** Duracion del tramo en segundos, para dibujar el anillo. */
    val totalSeconds: Long = 0L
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

    // Horario que la app ya tenia: dos bloques (manana y tarde) de 50 minutos con descansos de 10.
    // La reparticion nueva queda pendiente de lo que elija Santiago.
    private val windows = listOf(
        Window(0, 600, Phase.LIBRE, "Libre", "El teléfono es tuyo hasta las 10:00."),
        Window(600, 630, Phase.LIBRE, "Libre", "El primer bloque parte a las 10:30."),
        Window(630, 680, Phase.SESION, "Sesión 1 de 3", "Hasta las 11:20 · después, descanso."),
        Window(680, 690, Phase.PAUSA, "Descanso 1", "10 minutos."),
        Window(690, 740, Phase.SESION, "Sesión 2 de 3", "Hasta las 12:20 · después, descanso."),
        Window(740, 750, Phase.PAUSA, "Descanso 2", "10 minutos."),
        Window(750, 800, Phase.SESION, "Sesión 3 de 3", "Hasta las 13:20."),
        Window(800, 810, Phase.PAUSA, "Descanso 3", "10 minutos."),
        Window(810, 960, Phase.LIBRE, "Libre", "El bloque de la tarde parte a las 16:00."),
        Window(960, 1010, Phase.SESION, "Sesión 1 de 2", "Hasta las 16:50 · después, descanso."),
        Window(1010, 1020, Phase.PAUSA, "Descanso 1", "10 minutos."),
        Window(1020, 1070, Phase.SESION, "Sesión 2 de 2", "Hasta las 17:50."),
        Window(1070, 1080, Phase.PAUSA, "Descanso 2", "10 minutos."),
        Window(1080, 1440, Phase.LIBRE, "Día terminado", "Mañana el primer bloque es a las 10:30.")
    )

    fun hhmm(minuteOfDay: Int): String =
        String.format(java.util.Locale.US, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

    fun minuteOfDay(now: Long = System.currentTimeMillis()): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    private val primeraSesion: Int by lazy { windows.first { it.phase == Phase.SESION }.start }

    private fun siguienteSesion(despuesDe: Int): Int? =
        windows.filter { it.phase == Phase.SESION && it.start > despuesDe }.minOfOrNull { it.start }

    /** Un tramo del dia tal como se le muestra a la persona. */
    class PlanRow(val startMinute: Int, val endMinute: Int, val estudio: Boolean, val finDelDia: Boolean)

    /** El dia agrupado: estudio (con sus descansos adentro) y ratos libres, con horarios. */
    fun dayPlan(): List<PlanRow> {
        val out = ArrayList<PlanRow>()
        var i = 0
        while (i < windows.size) {
            val w = windows[i]
            val esEstudio = w.phase == Phase.SESION || w.phase == Phase.PAUSA
            var j = i
            while (j + 1 < windows.size) {
                val n = windows[j + 1]
                val nEstudio = n.phase == Phase.SESION || n.phase == Phase.PAUSA
                if (nEstudio == esEstudio && n.start == windows[j].end) j++ else break
            }
            val ultimo = !esEstudio && j == windows.size - 1
            out.add(PlanRow(w.start, windows[j].end, esEstudio, ultimo))
            i = j + 1
        }
        return out
    }

    fun status(state: AppState, now: Long = System.currentTimeMillis()): Status {
        if (state.testLockUntil > now) {
            val left = (state.testLockUntil - now) / 1000L
            return Status(
                Phase.PRUEBA, true, "Prueba de bloqueo",
                "Esto es una prueba: se suelta solo cuando termine la cuenta.", left, 1f
            )
        }

        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
            return Status(
                Phase.DOMINGO, false, "Domingo libre",
                "Hoy no hay bloqueo. Mañana el primer bloque es a las ${hhmm(primeraSesion)}.", 0L, 0f
            )
        }
        if (StudyCalendar.isExamDay(now, state.examMillis)) {
            return Status(
                Phase.EXAMEN, false, "Día del examen",
                "Hoy no hay bloqueo ni cuenta como día de estudio.", 0L, 0f
            )
        }
        if (StudyCalendar.isHoliday(now)) {
            return Status(
                Phase.FERIADO, false, "Feriado libre",
                "Hoy no hay bloqueo. Mañana el primer bloque es a las ${hhmm(primeraSesion)}.", 0L, 0f
            )
        }

        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val w = windows.firstOrNull { minutes >= it.start && minutes < it.end }
            ?: return Status(
                Phase.LIBRE, false, "Día terminado",
                "No queda nada por bloquear hoy. Mañana el primer bloque es a las ${hhmm(primeraSesion)}.", 0L, 0f
            )

        if (w.phase == Phase.LIBRE) {
            val proximo = siguienteSesion(minutes)
            return if (proximo != null) {
                Status(
                    Phase.LIBRE, false, "Libre hasta las ${hhmm(proximo)}",
                    "El próximo bloque de estudio empieza a las ${hhmm(proximo)}.", 0L, 0f
                )
            } else {
                Status(
                    Phase.LIBRE, false, "Día terminado",
                    "No queda nada por bloquear hoy. Mañana el primer bloque es a las ${hhmm(primeraSesion)}.", 0L, 0f
                )
            }
        }

        val endMillis = atMinuteOfDay(now, w.end)
        val startMillis = atMinuteOfDay(now, w.start)
        val total = (endMillis - startMillis).coerceAtLeast(1L).toFloat()
        val fraction = ((now - startMillis).toFloat() / total).coerceIn(0f, 1f)
        val secondsLeft = (endMillis - now) / 1000L

        val skipped = state.sessionSkippedUntil >= endMillis
        val locked = w.phase == Phase.SESION && state.lockEnabled && !skipped

        val titulo = w.title
        val proximo = siguienteSesion(minutes)
        val subtitle = when {
            skipped -> "Terminaste la sesión antes. El bloqueo vuelve en el próximo bloque."
            w.phase == Phase.SESION && !state.lockEnabled -> "El bloqueo está desactivado en la pestaña Bloqueo."
            w.phase == Phase.PAUSA && proximo != null -> "Vuelve el bloqueo a las ${hhmm(proximo)}."
            w.phase == Phase.PAUSA -> "A las ${hhmm(w.end)} se termina el día."
            proximo != null && proximo == w.end -> "Hasta las ${hhmm(w.end)} · después, descanso."
            w.phase == Phase.SESION -> "Hasta las ${hhmm(w.end)}."
            else -> "Vuelve el bloqueo a las ${hhmm(proximo ?: w.end)}."
        }

        return Status(
            w.phase, locked, titulo, subtitle, secondsLeft, fraction, skipped,
            (w.end - w.start) * 60L
        )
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
