package com.estudio.focus.model

enum class Difficulty(val label: String, val weight: Double) {
    ALTA("Pesada · Alta", 1.35),
    MEDIA("Media", 1.0),
    BAJA("Liviana · Baja", 0.75);

    fun next(): Difficulty = when (this) {
        ALTA -> MEDIA
        MEDIA -> BAJA
        BAJA -> ALTA
    }
}

enum class MacroBlockType(val label: String, val pomodoros: Int) {
    MANANA("Macro-Bloque Mañana (10:30–13:20)", 3),
    TARDE("Macro-Bloque Tarde (16:00–17:50)", 2)
}

enum class YieldLevel(val code: Int, val label: String, val multiplier: Double) {
    MUY_POCO(1, "Muy poco · Trabado (0.4x)", 0.4),
    POCO(2, "Poco · Lento (0.7x)", 0.7),
    NORMAL(3, "Normal · Estándar (1.0x)", 1.0),
    MUCHO(4, "Mucho · Rindió harto (1.3x)", 1.3),
    EXCELENTE(5, "Excelente · Volé (1.6x)", 1.6)
}

data class Course(
    val id: String,
    val name: String,
    var difficulty: Difficulty,
    val totalClasses: Int,
    val totalAyudantias: Int,
    val totalEjercicios: Int,
    val canvasDetail: String,
    var completedClasses: Int = 0,
    var completedAyudantias: Int = 0,
    var completedEjercicios: Int = 0,
    var effectiveBlocksWeighted: Double = 0.0,
    var rawBlocksCount: Int = 0,
    var lastStudiedEpochMillis: Long = 0L,
    var manualOverridePercent: Int? = null
) {
    val totalItems: Int
        get() = (totalClasses + totalAyudantias + totalEjercicios).coerceAtLeast(1)

    val completedItems: Int
        get() = (completedClasses + completedAyudantias + completedEjercicios).coerceAtMost(totalItems)

    fun computedEstimatedPercent(): Int {
        manualOverridePercent?.let { return it.coerceIn(0, 100) }
        val itemRatio = completedItems.toDouble() / totalItems.toDouble()
        // Target reference: ~1 weighted macro-block per ~6 academic items adjusted by difficulty
        val targetWeightedBlocks = (totalItems / 5.5) * difficulty.weight
        val effortRatio = if (targetWeightedBlocks > 0) {
            (effectiveBlocksWeighted / targetWeightedBlocks).coerceIn(0.0, 1.0)
        } else 0.0

        val blended = if (completedItems > 0) {
            (itemRatio * 0.65) + (effortRatio * 0.35)
        } else {
            effortRatio * 0.85
        }
        return (blended * 100.0).toInt().coerceIn(0, 100)
    }
}

data class StudySessionLog(
    val id: Long,
    val timestampMillis: Long,
    val dateKey: String,
    val macroBlock: MacroBlockType,
    val courseId: String,
    val courseName: String,
    val studiedClasses: Boolean,
    val studiedAyudantias: Boolean,
    val studiedEjercicios: Boolean,
    val classesDelta: Int,
    val ayudantiasDelta: Int,
    val ejerciciosDelta: Int,
    val yieldLevel: YieldLevel,
    val note: String
)

data class AppState(
    val courses: MutableList<Course>,
    val logs: MutableList<StudySessionLog> = mutableListOf(),
    var activeCourseId: String? = null,
    var activeBlockDateKey: String? = null,
    var activeBlockType: MacroBlockType? = null,
    var selClasses: Boolean = true,
    var selAyudantias: Boolean = false,
    var selEjercicios: Boolean = true,
    var totalStudyDaysPlanned: Int = 24,
    var startEpochMillis: Long = System.currentTimeMillis(),
    var lockEnabled: Boolean = true,
    var testLockUntilMillis: Long = 0L
)
