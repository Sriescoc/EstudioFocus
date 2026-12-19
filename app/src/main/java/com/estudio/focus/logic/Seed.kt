package com.estudio.focus.logic

import com.estudio.focus.data.Migration
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Catalog
import com.estudio.focus.model.Course
import java.util.Calendar

/**
 * Datos de ejemplo para las capturas del build. Solo se activan con un intent explicito
 * ("--es seed atrasado|aldia|adelantado"); en uso normal no se ejecutan nunca.
 */
object Seed {

    fun apply(state: AppState, kind: String, now: Long = System.currentTimeMillis()) {
        if (kind == "limpio") {
            // Solo saca el bloqueo de prueba: deja el avance real como esta.
            state.testLockUntil = 0L
            return
        }
        state.testLockUntil = 0L
        // Los estados sembrados son de un telefono que ya paso el onboarding: si no, el
        // onboarding taparia todas las capturas.
        state.onboardingDone = true
        state.marksByDay.clear()
        // Cada escenario tiene su propio plan: la cuota se congela de nuevo para el.
        state.quotaFrozen = false
        state.quotaWeekday = 0
        state.quotaSaturday = 0
        for (c in state.courses) {
            c.doneClases.clear()
            c.doneAyudantias.clear()
        }
        if (kind == "instalado") {
            // Lo que deja el onboarding al terminar: los ocho ramos del catalogo con sus minutos
            // por clase y su semilla, el horario por defecto, el plan configurado y el onboarding
            // hecho. Una instalacion limpia ya no siembra el catalogo, asi que sin este estado
            // las capturas de los demas escenarios saldrian con cero ramos.
            state.courses.clear()
            val tomados = HashSet<String>()
            var semilla = 0
            for (c in Catalog.courses()) {
                // El id se genera con el nombre, igual que en el cierre del onboarding: un ramo
                // armado a mano no trae el id del catalogo.
                val id = Course.idFor(c.name, tomados)
                tomados.add(id)
                state.courses.add(
                    Course.custom(
                        id = id,
                        name = c.name,
                        clases = c.totalClases,
                        ayudantias = c.totalAyudantias,
                        minutesPerItem = 30,
                        // El paso 1 numera las semillas de color 1, 2, 3... en el orden en que se
                        // agregan los ramos. No usa el hash del id.
                        colorSeed = semilla + 1
                    )
                )
                semilla++
            }
            // Los ids son generados, no los del catalogo.
            state.coursesFromCatalog = false
            state.availability = Migration.defaultAvailability()
            state.planConfigured = true
            state.onboardingDone = true
            state.planStartMillis = AppState.startOfDay(now)
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        if (kind == "nuevo") {
            // Un ramo que no esta en el catalogo, como los que arma el onboarding: el id sale
            // del nombre y no hay marca dibujada para el. Sirve para ver que muestra la ficha.
            state.courses.clear()
            val tomados = HashSet<String>()
            var semilla = 0
            for (nombre in listOf("Calculo I", "Electivo de Mate")) {
                val id = Course.idFor(nombre, tomados)
                tomados.add(id)
                semilla++
                state.courses.add(
                    Course.custom(
                        id = id,
                        name = nombre,
                        clases = 16,
                        ayudantias = 4,
                        minutesPerItem = 30,
                        colorSeed = semilla
                    )
                )
            }
            state.coursesFromCatalog = false
            state.availability = Migration.defaultAvailability()
            state.planConfigured = true
            state.onboardingDone = true
            state.planStartMillis = AppState.startOfDay(now)
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        if (kind == "catalogo") {
            // Los ocho ramos con su id del catalogo, como los deja la migracion de un telefono que
            // ya tenia plan, mas un ramo armado a mano. Sirve para ver en la misma lista las ocho
            // marcas dibujadas y las iniciales de un ramo que no esta en el catalogo.
            state.courses.clear()
            for (c in Catalog.courses()) {
                state.courses.add(
                    Course.custom(
                        id = c.id,
                        name = c.name,
                        clases = c.totalClases,
                        ayudantias = c.totalAyudantias,
                        minutesPerItem = 30,
                        colorSeed = 1
                    )
                )
            }
            state.courses.add(
                Course.custom(
                    id = Course.idFor("Electivo de Mate", state.courses.map { it.id }.toSet()),
                    name = "Electivo de Mate",
                    clases = 12,
                    ayudantias = 2,
                    minutesPerItem = 30,
                    colorSeed = 2
                )
            )
            state.coursesFromCatalog = true
            state.availability = Migration.defaultAvailability()
            state.planConfigured = true
            state.onboardingDone = true
            state.planStartMillis = AppState.startOfDay(now)
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        if (kind == "sinplan") {
            // Ya paso el onboarding y despues se quedo sin ramos: tiene que ver la hoja de
            // configurar plan, no el onboarding otra vez.
            state.courses.clear()
            state.planConfigured = false
            state.onboardingDone = true
            state.planStartMillis = 0L
            state.activeCourseId = null
            return
        }
        if (kind == "dia1") {
            // El caso que reporto: dia 1 del plan con 10 items marcados, dos de ellos sin fecha
            // (venian de una version anterior), que es lo que hacia que "hoy" dijera 8 y el total 10.
            state.planStartMillis = now
            marcar(state, "corp_fin", 4, 0)
            marcar(state, "global_bus_env", 6, 0)
            val viejo = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.DAY_OF_YEAR, -5)
            }.timeInMillis
            state.marksByDay[state.dayKey(now)] = 8
            state.marksByDay[state.dayKey(viejo)] = 2
            state.reconcileMarks(now)
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        if (kind == "cero") {
            // Plan configurado y nada marcado: sirve para ver Avance con todos los ceros.
            state.planStartMillis = now
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        if (kind == "hoy") {
            // Un dia normal en curso, para el video: cinco items marcados hoy con la meta del
            // dia por delante, asi la linea de asomo nunca se lee como un error ("Hoy 5 de 7").
            state.planStartMillis = now
            marcar(state, "corp_fin", 5, 0)
            state.marksByDay[state.dayKey(now)] = 5
            state.reconcileMarks(now)
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        if (kind == "sabado") {
            // Sabado 19 de diciembre: cinco dias de estudio hechos y 35 items marcados, justo en
            // el promedio del plan. Sirve para ver la meta del sabado (200 minutos) al lado de la
            // de un dia de semana (280).
            state.planStartMillis = atras(now, 5)
            marcar(state, "corp_fin", 17, 10)
            marcar(state, "fin_analysis", 8, 0)
            repartir(state, listOf(7, 7, 7, 7, 7), now)
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        if (kind == "semanas") {
            // Plan que empezo hace doce dias de estudio, con marcas repartidas en todos: sirve
            // para ver la tarjeta "Semana por semana" con dos semanas cerradas y la que corre.
            // La suma del reparto tiene que dar los items marcados, o reconcileMarks lo mueve.
            state.planStartMillis = atras(now, 12)
            marcar(state, "corp_fin", 20, 12)
            marcar(state, "fin_analysis", 12, 4)
            repartir(state, listOf(5, 4, 5, 4, 0, 5, 4, 4, 5, 4, 4, 4), now)
            state.activeCourseId = state.courses.firstOrNull()?.id
            state.freezeQuota(now)
            return
        }
        // Plan que empezo hace seis dias de estudio.
        state.planStartMillis = atras(now, 6)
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
        state.freezeQuota(now)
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
