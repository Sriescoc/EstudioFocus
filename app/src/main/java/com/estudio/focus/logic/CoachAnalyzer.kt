package com.estudio.focus.logic

import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course
import com.estudio.focus.model.Difficulty
import com.estudio.focus.model.MacroBlockType
import java.util.concurrent.TimeUnit

object CoachAnalyzer {

    fun buildAdvice(state: AppState, currentBlock: MacroBlockType?): String {
        val courses = state.courses
        val totalBlocks = state.logs.size
        val avgProgress = courses.map { it.computedEstimatedPercent() }.average().toInt()
        val daysPlanned = state.totalStudyDaysPlanned.coerceAtLeast(1)
        val daysElapsed = TimeUnit.MILLISECONDS.toDays(
            (System.currentTimeMillis() - state.startEpochMillis).coerceAtLeast(0L)
        ).toInt() + 1
        val daysLeft = (daysPlanned - daysElapsed + 1).coerceAtLeast(1)

        val insights = mutableListOf<String>()

        // 1. Pace vs time available
        val expectedPct = ((daysElapsed.toDouble() / daysPlanned.toDouble()) * 100.0).toInt().coerceIn(5, 100)
        val paceSummary = when {
            totalBlocks == 0 -> "Inicio de plan: tienes $daysPlanned días programados (${daysPlanned * 2} macro-bloques disponibles)."
            avgProgress >= expectedPct + 8 -> "Vas muy bien: llevas $avgProgress% global frente al $expectedPct% esperado al día $daysElapsed/$daysPlanned."
            avgProgress >= expectedPct - 8 -> "Ritmo al día: $avgProgress% avanzado global (quedan $daysLeft días / ${daysLeft * 2} macro-bloques)."
            else -> "Atención al ritmo: vas en $avgProgress% global (esperado ~$expectedPct%). Aprovecha los bloques de mañana en los ramos más atrasados."
        }
        insights.add(paceSummary)

        // 2. Saturation check (last 5 blocks)
        val recentLogs = state.logs.take(5)
        if (recentLogs.size >= 3) {
            val topRecent = recentLogs.groupingBy { it.courseId }.eachCount().maxByOrNull { it.value }
            if (topRecent != null && topRecent.value >= 3) {
                val cName = courses.find { it.id == topRecent.key }?.name ?: ""
                val leastStudied = courses.minByOrNull { it.computedEstimatedPercent() }
                insights.add(
                    "Has dedicado ${topRecent.value} de tus últimos ${recentLogs.size} bloques a $cName. Para equilibrar, alterna con ${leastStudied?.name ?: "otro ramo"} (${leastStudied?.computedEstimatedPercent() ?: 0}%)."
                )
            }
        }

        // 3. Theory vs Practice imbalance
        val theoryHeavy = courses.firstOrNull { c ->
            val classPct = if (c.totalClasses > 0) c.completedClasses.toDouble() / c.totalClasses else 0.0
            val practiceTotal = c.totalAyudantias + c.totalEjercicios
            val practiceDone = c.completedAyudantias + c.completedEjercicios
            val practicePct = if (practiceTotal > 0) practiceDone.toDouble() / practiceTotal else 1.0
            classPct >= 0.4 && (classPct - practicePct) >= 0.30
        }
        if (theoryHeavy != null) {
            insights.add(
                "En ${theoryHeavy.name} llevas bastante teoría/clases vistas pero poca práctica (${theoryHeavy.completedAyudantias + theoryHeavy.completedEjercicios}/${theoryHeavy.totalAyudantias + theoryHeavy.totalEjercicios}). Prioriza ayudantías o ejercicios en su próximo bloque."
            )
        }

        // 4. Block-specific recommendation (Mañana vs Tarde)
        val targetPool: List<Course> = when (currentBlock) {
            MacroBlockType.MANANA -> courses.filter { it.difficulty == Difficulty.ALTA }
            MacroBlockType.TARDE -> {
                val morningWasHeavy = state.logs.firstOrNull()?.let { log ->
                    log.dateKey == ScheduleManager.todayKey() &&
                        courses.find { it.id == log.courseId }?.difficulty == Difficulty.ALTA
                } ?: false
                if (morningWasHeavy) {
                    courses.filter { it.difficulty == Difficulty.MEDIA || it.difficulty == Difficulty.BAJA }
                } else {
                    courses
                }
            }
            null -> courses
        }

        val recommended = targetPool.minWithOrNull(
            compareBy<Course> { it.computedEstimatedPercent() }.thenBy { it.lastStudiedEpochMillis }
        )
        if (recommended != null) {
            val slotHint = when (currentBlock) {
                MacroBlockType.MANANA -> "Sugerencia Mañana (Pesada)"
                MacroBlockType.TARDE -> "Sugerencia Tarde"
                null -> "Próximo foco recomendado"
            }
            insights.add("$slotHint: ${recommended.name} (${recommended.difficulty.label} · ${recommended.computedEstimatedPercent()}%).")
        }

        return insights.joinToString("\n• ", prefix = "• ")
    }
}
