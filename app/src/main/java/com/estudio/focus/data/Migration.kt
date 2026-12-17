package com.estudio.focus.data

import com.estudio.focus.model.AppState
import com.estudio.focus.model.Availability
import com.estudio.focus.model.Catalog
import com.estudio.focus.model.Course
import org.json.JSONArray
import org.json.JSONObject

/**
 * La migracion de esquema 0 -> 1 del salto grande.
 *
 * Que hace y que no hace, porque es lo mas delicado del cambio:
 *  - agrega campos nuevos con su valor por defecto (nunca renombra ni borra);
 *  - llena los campos nuevos de cada ramo (nombre, minutos por item, semilla de color);
 *  - guarda el horario disponible de su instalacion, que es el horario fijo de la app;
 *  - decide, con una sola condicion, si la app ya tiene plan o si es una instalacion nueva.
 *
 * NO toca marcas, racha, cuota congelada, fecha de examen ni los id del catalogo. Por eso,
 * despues de migrar, su instalacion abre con los mismos numeros que antes.
 */
object Migration {

    /** 0 es la app de antes del salto; 1 es esta. */
    const val SCHEMA = 1

    /**
     * Corre una vez por carga. Devuelve true si cambio algo que haya que guardar.
     * Es idempotente: con el esquema ya al dia no toca nada.
     */
    fun migrate(state: AppState, now: Long = System.currentTimeMillis()): Boolean {
        if (state.schemaVersion >= SCHEMA) return false
        var cambio = false

        // La condicion unica de la seccion 1 del spec: no se le pregunta nada a nadie.
        if (!state.planConfigured && isConfigured(state, now)) {
            state.planConfigured = true
            cambio = true
        }
        if (state.planConfigured && !state.onboardingDone) {
            // Quien ya tenia plan no ve el onboarding nunca.
            state.onboardingDone = true
            cambio = true
        }

        // Los ramos: nombre, minutos por item y semilla de color. Los totales y las marcas no se
        // tocan; los totales ya vienen del catalogo o del JSON.
        val delCatalogo = catalogIds()
        var todosDelCatalogo = state.courses.isNotEmpty()
        for (c in state.courses) {
            if (c.id !in delCatalogo) todosDelCatalogo = false
            if (c.name.isBlank()) {
                c.name = c.id
                cambio = true
            }
            if (c.minutesPerItem <= 0) {
                c.minutesPerItem = 30
                cambio = true
            }
            if (c.colorSeed == 0) {
                c.colorSeed = Course.seedOf(c.id)
                cambio = true
            }
        }
        if (state.courses.isNotEmpty() && state.coursesFromCatalog != todosDelCatalogo) {
            state.coursesFromCatalog = todosDelCatalogo
            cambio = true
        }

        // El horario disponible: en su instalacion es el horario fijo de la app. Se guarda una
        // vez para que la cuota y los bloques tengan de donde salir sin preguntarle nada.
        if (state.planConfigured && Availability.isEmpty(state.availability)) {
            state.availability = defaultAvailability()
            cambio = true
        }

        // El esquema sube de 0 a 1 en esta corrida, asi que siempre hay algo que guardar.
        state.schemaVersion = SCHEMA
        return true
    }

    /**
     * La condicion que distingue una instalacion con plan de una nueva, tal cual el spec:
     * planConfigured, o un plan empezado, o marcas guardadas.
     */
    fun isConfigured(state: AppState, now: Long = System.currentTimeMillis()): Boolean =
        state.planConfigured || state.planStartMillis > 0L || state.marksByDay.values.any { it > 0 }

    /**
     * El horario fijo de la app como horario disponible, en el formato guardado.
     * Son las sesiones, no los descansos: 10:30 a 13:20 y 16:00 a 18:30 de lunes a viernes,
     * 12:00 a 13:50 y 16:00 a 17:50 el sabado, domingo libre. Total 280 y 200 minutos.
     *
     * Esta copiado aca a proposito: `Schedule` no expone sus tramos y no era mio tocarlo.
     * Si algun dia cambia el horario fijo, hay que cambiar tambien estas dos listas.
     */
    fun defaultAvailability(): String {
        val semana = listOf(
            intArrayOf(10 * 60 + 30, 11 * 60 + 20),
            intArrayOf(11 * 60 + 30, 12 * 60 + 20),
            intArrayOf(12 * 60 + 30, 13 * 60 + 20),
            intArrayOf(16 * 60, 16 * 60 + 50),
            intArrayOf(17 * 60, 17 * 60 + 50),
            intArrayOf(18 * 60, 18 * 60 + 30)
        )
        val sabado = listOf(
            intArrayOf(12 * 60, 12 * 60 + 50),
            intArrayOf(13 * 60, 13 * 60 + 50),
            intArrayOf(16 * 60, 16 * 60 + 50),
            intArrayOf(17 * 60, 17 * 60 + 50)
        )
        val tramos = LinkedHashMap<Int, List<IntArray>>()
        for (d in 0..6) {
            tramos[d] = when (d) {
                0 -> emptyList()      // domingo: no es dia de estudio
                6 -> sabado
                else -> semana
            }
        }
        return Availability.encode(tramos)
    }

    private fun catalogIds(): Set<String> = Catalog.courses().map { it.id }.toSet()

    /**
     * El respaldo de su horario para el repo (res/raw/horario_santiago.json).
     *
     * Lleva ramos, items, horario y fecha de examen. No lleva marcas ni racha: es un plano del
     * plan, no una copia de su avance. La cuota tampoco va: se vuelve a congelar al empezar, y
     * con este horario da el mismo 7 y 5 (lo prueba MigrationTest).
     */
    fun export(state: AppState, now: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA)
        root.put("exportedAt", now)
        root.put("note", "Plano del plan para restaurar en una instalacion limpia. No lleva avance.")
        root.put("examMillis", state.examMillis)
        root.put("planStart", state.planStartMillis)
        root.put("blockMinutes", state.blockMinutes)
        root.put("breakMinutes", state.breakMinutes)
        root.put("availability", JSONObject(state.availability))
        val courses = JSONArray()
        var clases = 0
        var ayudantias = 0
        for (c in state.courses) {
            val o = JSONObject()
            o.put("id", c.id)
            o.put("name", c.name)
            o.put("shortName", c.shortName)
            o.put("clasesTotal", c.totalClases)
            o.put("ayudantiasTotal", c.totalAyudantias)
            o.put("minutesPerItem", c.minutesPerItem)
            o.put("colorSeed", c.colorSeed)
            courses.put(o)
            clases += c.totalClases
            ayudantias += c.totalAyudantias
        }
        root.put("courses", courses)
        val totales = JSONObject()
        totales.put("courses", state.courses.size)
        totales.put("clases", clases)
        totales.put("ayudantias", ayudantias)
        totales.put("items", clases + ayudantias)
        root.put("totals", totales)
        return root.toString(2)
    }
}
