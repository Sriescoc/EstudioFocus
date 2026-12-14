package com.estudio.focus.model

import java.util.Calendar

/** Un ramo del semestre. El avance se marca clase por clase y ayudantia por ayudantia. */
class Course(
    val id: String,
    val name: String,
    val shortName: String,
    val totalClases: Int,
    val totalAyudantias: Int,
    val accent: Int,
    val doneClases: MutableSet<Int> = LinkedHashSet(),
    val doneAyudantias: MutableSet<Int> = LinkedHashSet(),
    var lastStudied: Long = 0L
) {
    val clasesHechas: Int get() = doneClases.size
    val ayudantiasHechas: Int get() = doneAyudantias.size
    val totalItems: Int get() = totalClases + totalAyudantias
    val hechos: Int get() = clasesHechas + ayudantiasHechas
    val faltan: Int get() = (totalItems - hechos).coerceAtLeast(0)
    val pct: Int get() = if (totalItems <= 0) 0 else (hechos * 100 / totalItems)

    fun toggleClase(n: Int) {
        if (!doneClases.remove(n)) doneClases.add(n)
    }

    fun toggleAyudantia(n: Int) {
        if (!doneAyudantias.remove(n)) doneAyudantias.add(n)
    }
}

class AppState(
    val courses: MutableList<Course>,
    var examMillis: Long,
    var activeCourseId: String? = null,
    var lockEnabled: Boolean = true,
    var testLockUntil: Long = 0L,
    var sessionSkippedUntil: Long = 0L
) {
    val totalHechos: Int get() = courses.fold(0) { acc, c -> acc + c.hechos }
    val totalItems: Int get() = courses.fold(0) { acc, c -> acc + c.totalItems }
    val pctGlobal: Int get() = if (totalItems <= 0) 0 else (totalHechos * 100 / totalItems)

    fun course(id: String?): Course? = courses.firstOrNull { it.id == id }

    fun activeCourse(): Course? = course(activeCourseId) ?: courses.firstOrNull()

    fun daysToExam(now: Long = System.currentTimeMillis()): Int {
        val a = startOfDay(now)
        val b = startOfDay(examMillis)
        return Math.round((b - a).toDouble() / 86_400_000.0).toInt()
    }

    companion object {
        fun startOfDay(millis: Long): Long {
            val c = Calendar.getInstance()
            c.timeInMillis = millis
            c.set(Calendar.HOUR_OF_DAY, 0)
            c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
    }
}

object Catalog {

    fun defaultExamMillis(): Long {
        val c = Calendar.getInstance()
        c.set(2027, Calendar.JANUARY, 15, 9, 0, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun courses(): MutableList<Course> = mutableListOf(
        Course("corp_fin", "Corporate Finance", "Corporate", 17, 10, 0xFF7C6CFF.toInt()),
        Course("fin_analysis", "Financial Analysis", "Fin. Analysis", 20, 5, 0xFF2ED3B7.toInt()),
        Course("intl_fin", "International Finance", "Intl Finance", 25, 0, 0xFFFF8A5C.toInt()),
        Course("supply_chain", "Supply Chain Management", "Supply Chain", 20, 0, 0xFF4FA8FF.toInt()),
        Course("intl_trade", "International Trade", "Intl Trade", 22, 5, 0xFFFFC94D.toInt()),
        Course("dyn_global", "Dynamic Global Forces", "Dyn. Global", 15, 0, 0xFFFF6B9A.toInt()),
        Course("global_bus_env", "Global Business Environments", "Global Env.", 22, 0, 0xFF9BE15D.toInt()),
        Course("marketing_1", "Marketing I", "Marketing", 11, 0, 0xFFB388FF.toInt())
    )

    fun accentFor(id: String): Int = courses().firstOrNull { it.id == id }?.accent ?: 0xFF7C6CFF.toInt()
}
