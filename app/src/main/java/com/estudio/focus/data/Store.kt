package com.estudio.focus.data

import android.content.Context
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Catalog
import com.estudio.focus.model.Course
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistencia simple en SharedPreferences con JSON del framework (sin dependencias externas).
 *
 * Reglas que no se tocan (spec 7.1): el archivo, la clave y los campos viejos no se renombran;
 * lo nuevo es aditivo y con defecto; `reconcileMarks()` y `freezeQuota()` siguen corriendo con
 * la semantica de hoy.
 */
object Store {

    private const val PREFS = "estudio_focus_prefs"
    private const val KEY_V2 = "state_v2"
    private const val KEY_V1 = "app_state_json"

    fun load(ctx: Context, now: Long = System.currentTimeMillis()): AppState {
        val prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        val v2 = prefs.getString(KEY_V2, null)
        if (!v2.isNullOrBlank()) {
            parseV2(v2)?.let {
                // La migracion de esquema corre antes que nada: agrega campos con su defecto y
                // no toca marcas, racha, cuota ni fecha de examen.
                val migro = Migration.migrate(it, now)
                // Un plan sin ramos no es un plan: si se quedo sin ninguno, la app vuelve a
                // pedir que lo configure en vez de mostrar un Hoy vacio para siempre.
                var sinRamos = false
                if (it.courses.isEmpty() && it.planConfigured) {
                    it.planConfigured = false
                    sinRamos = true
                }
                if (it.planConfigured) {
                    // Se cuadra en cada arranque. Es idempotente: solo ajusta la diferencia entre
                    // el total y el libro por dia, asi que una actualizacion no deja numeros
                    // distintos.
                    it.reconcileMarks(now)
                    // La cuota se congela una vez y queda guardada: nunca se vuelve a repartir.
                    val congelo = it.freezeQuota(now)
                    if (migro || congelo) save(ctx, it)
                } else if (migro || sinRamos) {
                    save(ctx, it)
                }
                return it
            }
        }

        val migrated = migrateV1(prefs.getString(KEY_V1, null))
        if (migrated != null) {
            Migration.migrate(migrated, now)
            migrated.reconcileMarks(now)
            migrated.freezeQuota(now)
            save(ctx, migrated)
            return migrated
        }

        // Instalacion nueva: sin ramos y sin plan. No se siembra el catalogo: la app arranca en
        // la pantalla sin plan y el onboarding arma los ramos con el usuario.
        val fresh = AppState(mutableListOf(), Catalog.defaultExamMillis())
        fresh.schemaVersion = Migration.SCHEMA
        save(ctx, fresh)
        return fresh
    }

    fun save(ctx: Context, state: AppState) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_V2, toJson(state)).apply()
    }

    fun toJson(state: AppState): String {
        val root = JSONObject()
        root.put("schemaVersion", state.schemaVersion)
        root.put("examMillis", state.examMillis)
        root.put("activeCourseId", state.activeCourseId ?: "")
        root.put("lockEnabled", state.lockEnabled)
        root.put("testLockUntil", state.testLockUntil)
        root.put("sessionSkippedUntil", state.sessionSkippedUntil)
        root.put("planStart", state.planStartMillis)
        root.put("quotaWeekday", state.quotaWeekday)
        root.put("quotaSaturday", state.quotaSaturday)
        root.put("quotaFrozen", state.quotaFrozen)
        root.put("planConfigured", state.planConfigured)
        root.put("onboardingDone", state.onboardingDone)
        root.put("availability", state.availability)
        root.put("blockMinutes", state.blockMinutes)
        root.put("breakMinutes", state.breakMinutes)
        root.put("coursesFromCatalog", state.coursesFromCatalog)
        root.put("soundOn", state.soundOn)
        val arr = JSONArray()
        for (c in state.courses) {
            val o = JSONObject()
            o.put("id", c.id)
            o.put("name", c.name)
            o.put("shortName", c.shortName)
            o.put("clasesTotal", c.totalClases)
            o.put("ayudantiasTotal", c.totalAyudantias)
            o.put("minutesPerItem", c.minutesPerItem)
            o.put("colorSeed", c.colorSeed)
            o.put("clases", JSONArray(c.doneClases.sorted()))
            o.put("ayudantias", JSONArray(c.doneAyudantias.sorted()))
            o.put("lastStudied", c.lastStudied)
            arr.put(o)
        }
        root.put("courses", arr)
        val marks = JSONObject()
        for ((k, v) in state.marksByDay) marks.put(k, v)
        root.put("marksByDay", marks)
        return root.toString()
    }

    private fun parseV2(raw: String): AppState? {
        return try {
            val root = JSONObject(raw)
            val catalogo = Catalog.courses()
            val porId = HashMap<String, Course>()
            for (c in catalogo) porId[c.id] = c

            // Los ramos se leen del JSON, en su orden: es la unica fuente de verdad. Si un id no
            // esta en el catalogo es un ramo del onboarding y se arma con lo que dice el JSON.
            val courses = ArrayList<Course>()
            val arr = root.optJSONArray("courses")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    val base = porId[id]
                    val clasesTotal = o.optInt("clasesTotal", base?.totalClases ?: 0)
                    val ayudantiasTotal = o.optInt("ayudantiasTotal", base?.totalAyudantias ?: 0)
                    val minutos = o.optInt("minutesPerItem", base?.minutesPerItem ?: 30)
                    val semilla = o.optInt("colorSeed", base?.colorSeed ?: 0)
                    val nombre = o.optString("name").ifBlank { base?.name ?: id }
                    val c: Course = if (base != null) {
                        base.totalClases = clasesTotal
                        base.totalAyudantias = ayudantiasTotal
                        base.name = nombre
                        base.shortName = o.optString("shortName").ifBlank { base.shortName }
                        base.minutesPerItem = minutos
                        base.colorSeed = semilla
                        base
                    } else {
                        Course.custom(id, nombre, clasesTotal, ayudantiasTotal, minutos, semilla).apply {
                            shortName = o.optString("shortName").ifBlank { shortName }
                        }
                    }
                    c.doneClases.clear()
                    val cl = o.optJSONArray("clases")
                    if (cl != null) for (k in 0 until cl.length()) c.doneClases.add(cl.getInt(k))
                    c.doneAyudantias.clear()
                    val ay = o.optJSONArray("ayudantias")
                    if (ay != null) for (k in 0 until ay.length()) c.doneAyudantias.add(ay.getInt(k))
                    c.lastStudied = o.optLong("lastStudied", 0L)
                    courses.add(c)
                }
            }

            val exam = root.optLong("examMillis", 0L)
            val st = AppState(
                courses = courses,
                examMillis = if (exam > 0L) exam else Catalog.defaultExamMillis(),
                activeCourseId = root.optString("activeCourseId").ifBlank { null },
                lockEnabled = root.optBoolean("lockEnabled", true),
                testLockUntil = root.optLong("testLockUntil", 0L),
                sessionSkippedUntil = root.optLong("sessionSkippedUntil", 0L),
                planStartMillis = root.optLong("planStart", 0L),
                quotaWeekday = root.optInt("quotaWeekday", 0),
                quotaSaturday = root.optInt("quotaSaturday", 0),
                quotaFrozen = root.optBoolean("quotaFrozen", false)
            )
            st.schemaVersion = root.optInt("schemaVersion", 0)
            st.planConfigured = root.optBoolean("planConfigured", false)
            st.onboardingDone = root.optBoolean("onboardingDone", false)
            st.availability = root.optString("availability", "")
            st.blockMinutes = root.optInt("blockMinutes", 85)
            st.breakMinutes = root.optInt("breakMinutes", 10)
            st.coursesFromCatalog = root.optBoolean("coursesFromCatalog", true)
            st.soundOn = root.optBoolean("soundOn", false)
            val marks = root.optJSONObject("marksByDay")
            if (marks != null) {
                val it = marks.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    st.marksByDay[k] = marks.optInt(k, 0)
                }
            }
            st
        } catch (e: Exception) {
            null
        }
    }

    /** La version 1 guardaba contadores (completedClasses / completedAyudantias); se convierten en marcas. */
    private fun migrateV1(raw: String?): AppState? {
        if (raw.isNullOrBlank()) return null
        return try {
            val root = JSONObject(raw)
            val courses = Catalog.courses()
            val arr = root.optJSONArray("courses")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val c: Course = courses.firstOrNull { it.id == o.optString("id") } ?: continue
                    val hechas = o.optInt("completedClasses", 0)
                    for (n in 1..hechas.coerceAtMost(c.totalClases)) c.doneClases.add(n)
                    val ay = o.optInt("completedAyudantias", 0)
                    for (n in 1..ay.coerceAtMost(c.totalAyudantias)) c.doneAyudantias.add(n)
                }
            }
            AppState(courses, Catalog.defaultExamMillis(), root.optString("activeCourseId").ifBlank { null })
        } catch (e: Exception) {
            null
        }
    }
}
