package com.estudio.focus.data

import android.content.Context
import com.estudio.focus.logic.ScheduleManager
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course
import com.estudio.focus.model.Difficulty
import com.estudio.focus.model.MacroBlockType
import com.estudio.focus.model.StudySessionLog
import com.estudio.focus.model.YieldLevel
import com.google.gson.Gson
import com.google.gson.GsonBuilder

class StudyRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("estudio_focus_prefs", Context.MODE_PRIVATE)
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    fun loadState(): AppState {
        val raw = prefs.getString("app_state_json", null)
        if (!raw.isNullOrBlank()) {
            try {
                val parsed = gson.fromJson(raw, AppState::class.java)
                if (parsed != null && parsed.courses.isNotEmpty()) {
                    return parsed
                }
            } catch (_: Exception) {
            }
        }
        val initial = AppState(courses = defaultCourses())
        saveState(initial)
        return initial
    }

    fun saveState(state: AppState) {
        prefs.edit().putString("app_state_json", gson.toJson(state)).apply()
    }

    fun exportJson(state: AppState): String = gson.toJson(state)

    fun importJson(json: String): AppState? {
        return try {
            val parsed = gson.fromJson(json, AppState::class.java)
            if (parsed != null && parsed.courses.isNotEmpty()) {
                saveState(parsed)
                parsed
            } else null
        } catch (_: Exception) {
            null
        }
    }

    fun recordSession(
        state: AppState,
        courseId: String,
        macroBlock: MacroBlockType,
        studiedClasses: Boolean,
        studiedAyudantias: Boolean,
        studiedEjercicios: Boolean,
        classesDelta: Int,
        ayudantiasDelta: Int,
        ejerciciosDelta: Int,
        yieldLevel: YieldLevel,
        note: String
    ) {
        val course = state.courses.find { it.id == courseId } ?: return
        val now = System.currentTimeMillis()
        val pomodorosFactor = macroBlock.pomodoros / 2.5

        course.completedClasses = (course.completedClasses + classesDelta).coerceIn(0, course.totalClasses)
        course.completedAyudantias = (course.completedAyudantias + ayudantiasDelta).coerceIn(0, course.totalAyudantias)
        course.completedEjercicios = (course.completedEjercicios + ejerciciosDelta).coerceIn(0, course.totalEjercicios)
        course.rawBlocksCount += 1
        course.effectiveBlocksWeighted += (yieldLevel.multiplier * pomodorosFactor)
        course.lastStudiedEpochMillis = now

        state.logs.add(
            0,
            StudySessionLog(
                id = now,
                timestampMillis = now,
                dateKey = ScheduleManager.todayKey(now),
                macroBlock = macroBlock,
                courseId = course.id,
                courseName = course.name,
                studiedClasses = studiedClasses,
                studiedAyudantias = studiedAyudantias,
                studiedEjercicios = studiedEjercicios,
                classesDelta = classesDelta,
                ayudantiasDelta = ayudantiasDelta,
                ejerciciosDelta = ejerciciosDelta,
                yieldLevel = yieldLevel,
                note = note.trim()
            )
        )
        saveState(state)
    }

    companion object {
        fun defaultCourses(): MutableList<Course> = mutableListOf(
            Course(
                id = "corp_fin",
                name = "Corporate Finance",
                difficulty = Difficulty.ALTA,
                totalClasses = 17,
                totalAyudantias = 10,
                totalEjercicios = 14,
                canvasDetail = "13 tareas, 1 quiz y 10 ayudantías con solución"
            ),
            Course(
                id = "fin_analysis",
                name = "Financial Analysis",
                difficulty = Difficulty.ALTA,
                totalClasses = 20,
                totalAyudantias = 5,
                totalEjercicios = 22,
                canvasDetail = "15 tareas, 7 quizzes y 5 ayudantías"
            ),
            Course(
                id = "intl_fin",
                name = "International Finance",
                difficulty = Difficulty.ALTA,
                totalClasses = 25,
                totalAyudantias = 0,
                totalEjercicios = 14,
                canvasDetail = "7 tareas, 4 quizzes y 3 casos con pauta"
            ),
            Course(
                id = "supply_chain",
                name = "Supply Chain Management",
                difficulty = Difficulty.MEDIA,
                totalClasses = 20,
                totalAyudantias = 0,
                totalEjercicios = 33,
                canvasDetail = "27 ejercicios y 6 casos HBR"
            ),
            Course(
                id = "intl_trade",
                name = "International Trade",
                difficulty = Difficulty.MEDIA,
                totalClasses = 22,
                totalAyudantias = 5,
                totalEjercicios = 21,
                canvasDetail = "16 quizzes, 5 tareas con solución y 5 ayudantías"
            ),
            Course(
                id = "dyn_global",
                name = "Dynamic Global Forces",
                difficulty = Difficulty.MEDIA,
                totalClasses = 15,
                totalAyudantias = 0,
                totalEjercicios = 16,
                canvasDetail = "13 tareas y 3 quizzes"
            ),
            Course(
                id = "global_bus_env",
                name = "Global Business Environments",
                difficulty = Difficulty.BAJA,
                totalClasses = 22,
                totalAyudantias = 0,
                totalEjercicios = 9,
                canvasDetail = "2 certámenes con caso y 7 briefs"
            ),
            Course(
                id = "marketing_1",
                name = "Marketing I",
                difficulty = Difficulty.BAJA,
                totalClasses = 11,
                totalAyudantias = 0,
                totalEjercicios = 6,
                canvasDetail = "11 clases y 6 ítems de práctica"
            )
        )
    }
}
