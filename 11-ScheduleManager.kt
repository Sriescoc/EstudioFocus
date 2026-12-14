package com.estudio.focus.logic

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class WindowMode {
    FOCUS_LOCKED,
    MINI_BREAK_UNLOCKED,
    REVIEW_CIERRE,
    FREE_UNLOCKED,
    SUNDAY_OFF
}

data class ScheduleStatus(
    val mode: WindowMode,
    val title: String,
    val subtitle: String,
    val minutesRemaining: Int,
    val currentMacroBlock: com.estudio.focus.model.MacroBlockType?,
    val isTestLockActive: Boolean = false
)

object ScheduleManager {

    fun todayKey(nowMillis: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        return sdf.format(Date(nowMillis))
    }

    fun getStatus(
        nowMillis: Long = System.currentTimeMillis(),
        lockEnabled: Boolean = true,
        testLockUntilMillis: Long = 0L
    ): ScheduleStatus {
        if (testLockUntilMillis > nowMillis) {
            val secsLeft = ((testLockUntilMillis - nowMillis) / 1000L).toInt().coerceAtLeast(1)
            return ScheduleStatus(
                mode = WindowMode.FOCUS_LOCKED,
                title = "MODO PRUEBA BLOQUEADO",
                subtitle = "Bloqueo de prueba activo (${secsLeft}s restantes). Prueba abrir otra app.",
                minutesRemaining = 1,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA,
                isTestLockActive = true
            )
        }

        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        if (dayOfWeek == Calendar.SUNDAY) {
            return ScheduleStatus(
                mode = WindowMode.SUNDAY_OFF,
                title = "DOMINGO LIBRE · DESCANSO",
                subtitle = "Día libre oficial. No se aplica bloqueo ni afecta tu racha.",
                minutesRemaining = 0,
                currentMacroBlock = null
            )
        }

        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val totalMin = hour * 60 + minute

        // Windows in minutes from 00:00
        // 10:00 = 600, 10:30 = 630, 11:20 = 680, 11:30 = 690, 12:20 = 740, 12:30 = 750, 13:20 = 800, 13:30 = 810
        // 16:00 = 960, 16:50 = 1010, 17:00 = 1020, 17:50 = 1070, 18:00 = 1080, 18:30 = 1110
        return when {
            totalMin in 600 until 630 -> ScheduleStatus(
                mode = WindowMode.FREE_UNLOCKED,
                title = "DESPERTAR Y PREPARACIÓN (10:00–10:30)",
                subtitle = "Elige tu materia pesada para el Macro-Bloque Mañana.",
                minutesRemaining = 630 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA
            )
            totalMin in 630 until 680 -> ScheduleStatus(
                mode = if (lockEnabled) WindowMode.FOCUS_LOCKED else WindowMode.FREE_UNLOCKED,
                title = "MAÑANA · SESIÓN 1 DE 3 (10:30–11:20)",
                subtitle = "Enfoque activo · Faltan ${680 - totalMin} min para Mini-Break 1.",
                minutesRemaining = 680 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA
            )
            totalMin in 680 until 690 -> ScheduleStatus(
                mode = WindowMode.MINI_BREAK_UNLOCKED,
                title = "MINI-BREAK 1 · DESBLOQUEADO (11:20–11:30)",
                subtitle = "Descanso libre de 10 min · Vuelves a bloquear en ${690 - totalMin} min.",
                minutesRemaining = 690 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA
            )
            totalMin in 690 until 740 -> ScheduleStatus(
                mode = if (lockEnabled) WindowMode.FOCUS_LOCKED else WindowMode.FREE_UNLOCKED,
                title = "MAÑANA · SESIÓN 2 DE 3 (11:30–12:20)",
                subtitle = "Misma materia · Faltan ${740 - totalMin} min para Mini-Break 2.",
                minutesRemaining = 740 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA
            )
            totalMin in 740 until 750 -> ScheduleStatus(
                mode = WindowMode.MINI_BREAK_UNLOCKED,
                title = "MINI-BREAK 2 · DESBLOQUEADO (12:20–12:30)",
                subtitle = "Descanso libre de 10 min · Última sesión de mañana en ${750 - totalMin} min.",
                minutesRemaining = 750 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA
            )
            totalMin in 750 until 800 -> ScheduleStatus(
                mode = if (lockEnabled) WindowMode.FOCUS_LOCKED else WindowMode.FREE_UNLOCKED,
                title = "MAÑANA · SESIÓN 3 DE 3 (12:30–13:20)",
                subtitle = "Cierre de mañana · Faltan ${800 - totalMin} min para terminar bloque.",
                minutesRemaining = 800 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA
            )
            totalMin in 800 until 810 -> ScheduleStatus(
                mode = WindowMode.MINI_BREAK_UNLOCKED,
                title = "PAUSA TRANSICIÓN (13:20–13:30)",
                subtitle = "Registra cómo te cundió el Macro-Bloque Mañana antes de almorzar.",
                minutesRemaining = 810 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.MANANA
            )
            totalMin in 810 until 960 -> ScheduleStatus(
                mode = WindowMode.FREE_UNLOCKED,
                title = "ALMUERZO Y DESCANSO (13:30–16:00)",
                subtitle = "Teléfono libre · Macro-Bloque Tarde inicia a las 16:00.",
                minutesRemaining = 960 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.TARDE
            )
            totalMin in 960 until 1010 -> ScheduleStatus(
                mode = if (lockEnabled) WindowMode.FOCUS_LOCKED else WindowMode.FREE_UNLOCKED,
                title = "TARDE · SESIÓN 1 DE 2 (16:00–16:50)",
                subtitle = "Enfoque activo · Faltan ${1010 - totalMin} min para Mini-Break 3.",
                minutesRemaining = 1010 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.TARDE
            )
            totalMin in 1010 until 1020 -> ScheduleStatus(
                mode = WindowMode.MINI_BREAK_UNLOCKED,
                title = "MINI-BREAK 3 · DESBLOQUEADO (16:50–17:00)",
                subtitle = "Descanso libre de 10 min · Sesión final inicia en ${1020 - totalMin} min.",
                minutesRemaining = 1020 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.TARDE
            )
            totalMin in 1020 until 1070 -> ScheduleStatus(
                mode = if (lockEnabled) WindowMode.FOCUS_LOCKED else WindowMode.FREE_UNLOCKED,
                title = "TARDE · SESIÓN 2 DE 2 (17:00–17:50)",
                subtitle = "Misma materia · Faltan ${1070 - totalMin} min para cerrar la tarde.",
                minutesRemaining = 1070 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.TARDE
            )
            totalMin in 1070 until 1080 -> ScheduleStatus(
                mode = WindowMode.MINI_BREAK_UNLOCKED,
                title = "PAUSA PRE-CIERRE (17:50–18:00)",
                subtitle = "Registra el avance del Macro-Bloque Tarde.",
                minutesRemaining = 1080 - totalMin,
                currentMacroBlock = com.estudio.focus.model.MacroBlockType.TARDE
            )
            totalMin in 1080 until 1110 -> ScheduleStatus(
                mode = WindowMode.REVIEW_CIERRE,
                title = "CIERRE DEL DÍA (18:00–18:30)",
                subtitle = "Revisa tu porcentaje global, dudas pendientes y plan de mañana.",
                minutesRemaining = 1110 - totalMin,
                currentMacroBlock = null
            )
            else -> ScheduleStatus(
                mode = WindowMode.FREE_UNLOCKED,
                title = "HORARIO LIBRE (18:30–10:00)",
                subtitle = "Jornada completada · Puedes registrar avances o revisar métricas.",
                minutesRemaining = 0,
                currentMacroBlock = null
            )
        }
    }
}
