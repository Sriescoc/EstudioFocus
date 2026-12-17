package com.estudio.focus.data

import android.content.Context
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Catalog
import com.estudio.focus.model.Course
import org.json.JSONArray
import org.json.JSONObject

/** Persistencia simple en SharedPreferences con JSON del framework (sin dependencias externas). */
object Store {

    private const val PREFS = "estudio_focus_prefs"
    private const val KEY_V2 = "state_v2"
    private const val KEY_V1 = "app_state_json"

    fun load(ctx: Context): AppState {
        val prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        val v2 = prefs.getString(KEY_V2, null)
        if (!v2.isNullOrBlank()) {
            parseV2(v2)?.let {
                // Se cuadra en cada arranque de la app y en cada pantalla que carga el estado.
                // Es idempotente: solo ajusta la diferencia entre el total y el libro por dia,
                // asi que una actualizacion futura no puede volver a dejar los numeros distintos.
                it.reconcileMarks()
                // La cuota se congela una vez y queda guardada: nunca se vuelve a repartir.
                // Pero solo cuando el plan ya esta configurado: en una instalacion nueva se
                // espera a que elija la fecha. Si se congelara antes, cambiarla no la moveria.
                if (it.isPlanConfigured() && it.freezeQuota()) save(ctx, it)
                return it
            }
        }

        val migrated = migrateV1(prefs.getString(KEY_V1, null))
        if (migrated != null) {
            migrated.reconcileMarks()
            if (migrated.isPlanConfigured()) migrated.freezeQuota()
            save(ctx, migrated)
            return migrated
        }

        // Instalacion nueva: no se congela nada hasta que configure el plan. La fecha que se
        // muestra es la de por defecto, pero la cuota todavia no esta tomada.
        val fresh = AppState(Catalog.courses(), Catalog.defaultExamMillis())
        save(ctx, fresh)
        return fresh
    }

    fun save(ctx: Context, state: AppState) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_V2, toJson(state)).apply()
    }

    private fun toJson(state: AppState): String {
        val root = JSONObject()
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
        root.put("soundOn", state.soundOn)
        val arr = JSONArray()
        for (c in state.courses) {
            val o = JSONObject()
            o.put("id", c.id)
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
            val courses = Catalog.courses()
            val arr = root.optJSONArray("courses")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val c = courses.firstOrNull { it.id == o.optString("id") } ?: continue
                    c.doneClases.clear()
                    val cl = o.optJSONArray("clases")
                    if (cl != null) for (k in 0 until cl.length()) c.doneClases.add(cl.getInt(k))
                    c.doneAyudantias.clear()
                    val ay = o.optJSONArray("ayudantias")
                    if (ay != null) for (k in 0 until ay.length()) c.doneAyudantias.add(ay.getInt(k))
                    c.lastStudied = o.optLong("lastStudied", 0L)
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
                quotaFrozen = root.optBoolean("quotaFrozen", false),
                planConfigured = root.optBoolean("planConfigured", false),
                soundOn = root.optBoolean("soundOn", false)
            )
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
