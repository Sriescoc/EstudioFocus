package com.estudio.focus.ui

import com.estudio.focus.model.AppState
import com.estudio.focus.model.Availability
import com.estudio.focus.model.Catalog
import com.estudio.focus.model.Course

/**
 * Escribe en el estado lo que el usuario armo en el onboarding.
 *
 * Va aparte del host y de MainActivity por una razon concreta: la prueba del cierre tiene que
 * correr la misma funcion que corre la app al confirmar el paso 4, y comparar el resultado con
 * la semilla "instalado" de las capturas. Si viviera dentro de MainActivity no se podria llamar
 * sin una actividad.
 */
internal fun aplicarOnboarding(state: AppState, r: OnboardingResult) {
    val tomados = HashSet<String>()
    state.courses.clear()
    for (c in r.courses) {
        if (c.name.isBlank() || c.items <= 0) continue
        val id = Course.idFor(c.name, tomados)
        tomados.add(id)
        state.courses.add(
            Course.custom(
                id = id,
                name = c.name,
                clases = c.clases,
                ayudantias = c.ayudantias,
                minutesPerItem = c.minutesPerItem,
                colorSeed = if (c.colorSeed != 0) c.colorSeed else Course.seedOf(id)
            )
        )
    }
    val tramos = r.availability.mapValues { (_, spans) ->
        spans.map { intArrayOf(it.desdeMin, it.hastaMin) }
    }
    state.availability = Availability.encode(tramos)
    state.coursesFromCatalog = state.courses.isNotEmpty() &&
        state.courses.all { c -> Catalog.courses().any { it.id == c.id } }
    state.activeCourseId = state.courses.firstOrNull()?.id
}
