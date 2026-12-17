package com.estudio.focus.ui

import com.estudio.focus.data.Migration
import com.estudio.focus.data.Store
import com.estudio.focus.logic.Seed
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Availability
import com.estudio.focus.model.Catalog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * La semilla "instalado" de las capturas tiene que dejar el estado EXACTAMENTE igual que el
 * cierre del onboarding. Si no, las capturas estarian probando un estado que la app nunca
 * alcanza, y una pantalla podria verse bien y estar mal.
 *
 * Se comparan los dos JSON campo por campo, no a ojo.
 */
class OnboardingCierreTest {

    private fun ahora(): Long {
        val c = Calendar.getInstance()
        c.set(2026, 11, 17, 10, 0, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    /** El borrador que deja el paso 1 con los ocho ramos del catalogo y el paso 2 con el horario fijo. */
    private fun resultadoDeLosOcho(): OnboardingResult {
        // El paso 1 numera las semillas de color 1, 2, 3... en el orden en que se agregan.
        var semilla = 0
        val ramos = Catalog.courses().map { c ->
            semilla++
            DraftCourse(
                name = c.name,
                clases = c.totalClases,
                ayudantias = c.totalAyudantias,
                minutesPerItem = 30,
                colorSeed = semilla
            )
        }
        val horario = Availability.tramos(Migration.defaultAvailability()).mapValues { (_, lista) ->
            lista.map { DraftSpan(it[0], it[1]) }
        }
        return OnboardingResult(
            courses = ramos,
            availability = horario,
            examMillis = Catalog.defaultExamMillis(),
            diasDeEstudio = 0,
            totalItems = 0,
            minutosPorDia = 0,
            itemsPorDia = 0,
            avisos = emptyList()
        )
    }

    @Test
    fun laSemillaDejaLoMismoQueElCierre() {
        val ahora = ahora()

        // A: lo que escribe la app al confirmar el paso 4.
        val porCierre = AppState(mutableListOf(), Catalog.defaultExamMillis())
        aplicarOnboarding(porCierre, resultadoDeLosOcho())
        PlanSetupSheet.aplicar(porCierre, Catalog.defaultExamMillis(), ahora)
        // Es el ultimo paso de cerrarOnboarding, despues de applyPlan.
        porCierre.onboardingDone = true

        // B: lo que deja la semilla que usan las capturas.
        val porSemilla = AppState(mutableListOf(), Catalog.defaultExamMillis())
        Seed.apply(porSemilla, "instalado", ahora)

        assertEquals(Store.toJson(porSemilla), Store.toJson(porCierre))
    }
}
