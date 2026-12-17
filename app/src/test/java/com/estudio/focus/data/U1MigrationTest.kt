package com.estudio.focus.data

import android.content.Context
import android.content.SharedPreferences
import com.estudio.focus.data.Migration
import com.estudio.focus.data.Store
import com.estudio.focus.logic.PaceCalculator
import com.estudio.focus.logic.StudyCalendar
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Availability
import com.estudio.focus.model.Catalog
import com.estudio.focus.model.Course
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar

/**
 * Prueba de la fila U1 y del resto de lo que toca el modelo.
 *
 * Corre en la JVM, sin telefono: compila Models.kt, Store.kt y Migration.kt contra un stub de
 * SharedPreferences y les pasa el JSON que la app de hoy escribe en su telefono. Lo que se mira
 * es lo que dice la aceptacion: 36 de 172, racha 3, plan del 14 de diciembre, examen el 15 de
 * enero y cuota 7 y 5, sin que la migracion mueva un numero.
 */

private var fallas = 0
private val lineas = ArrayList<String>()

private fun check(nombre: String, ok: Boolean, detalle: String) {
    if (!ok) fallas++
    lineas.add((if (ok) "OK   " else "FALLA") + "  " + nombre.padEnd(52) + detalle)
}

private fun cal(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long {
    val c = Calendar.getInstance()
    c.set(y, m - 1, d, h, min, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

private fun fecha(millis: Long): String {
    val c = Calendar.getInstance()
    c.timeInMillis = millis
    return String.format(
        "%02d/%02d/%04d %02d:%02d",
        c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR),
        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)
    )
}

/**
 * El JSON que la app de hoy (v21) escribe en su telefono: ocho ramos del catalogo, 36 items
 * marcados repartidos en tres dias de estudio, plan empezado el 14 de diciembre, examen el
 * 15 de enero y la cuota ya congelada en 7 y 5.
 */
private fun suEstadoV21(): String {
    val root = JSONObject()
    root.put("examMillis", cal(2027, 1, 15, 9, 0))
    root.put("activeCourseId", "corp_fin")
    root.put("lockEnabled", true)
    root.put("testLockUntil", 0L)
    root.put("sessionSkippedUntil", 0L)
    root.put("planStart", cal(2026, 12, 14))
    root.put("quotaWeekday", 7)
    root.put("quotaSaturday", 5)
    root.put("quotaFrozen", true)

    // 36 items: 17 clases + 10 ayudantias de Corporate (27) y 9 clases de Fin. Analysis (9).
    val cursos = JSONArray()
    for (c in Catalog.courses()) {
        val o = JSONObject()
        o.put("id", c.id)
        val clases = JSONArray()
        val ayudantias = JSONArray()
        if (c.id == "corp_fin") {
            for (n in 1..17) clases.put(n)
            for (n in 1..10) ayudantias.put(n)
        }
        if (c.id == "fin_analysis") {
            for (n in 1..9) clases.put(n)
        }
        o.put("clases", clases)
        o.put("ayudantias", ayudantias)
        o.put("lastStudied", 0L)
        cursos.put(o)
    }
    root.put("courses", cursos)

    val marcas = JSONObject()
    marcas.put("2026-12-14", 12)
    marcas.put("2026-12-15", 12)
    marcas.put("2026-12-16", 12)
    root.put("marksByDay", marcas)
    return root.toString()
}

fun correrU1(prefs: PrefsFake, ctx: Context, args: Array<String> = emptyArray()) {
    val ahora = cal(2026, 12, 17, 10, 0)

    // ------------------------------------------------------------------ U1: su instalacion
    prefs.map["state_v2"] = suEstadoV21()
    val st = Store.load(ctx, ahora)

    check("U1 total de items", st.totalItems == 172, "${st.totalItems} (esperado 172)")
    check("U1 items marcados", st.totalHechos == 36, "${st.totalHechos} (esperado 36)")
    check("U1 racha", st.streakDays(ahora) == 3, "${st.streakDays(ahora)} (esperado 3)")
    check(
        "U1 inicio del plan",
        st.planStart(ahora) == cal(2026, 12, 14),
        fecha(st.planStart(ahora)) + " (esperado 14/12/2026 00:00)"
    )
    check(
        "U1 fecha del examen",
        st.examMillis == cal(2027, 1, 15, 9, 0),
        fecha(st.examMillis) + " (esperado 15/01/2027 09:00)"
    )
    check("U1 cuota de semana", st.quotaWeekday == 7, "${st.quotaWeekday} (esperado 7)")
    check("U1 cuota del sabado", st.quotaSaturday == 5, "${st.quotaSaturday} (esperado 5)")
    check("U1 cuota congelada", st.quotaFrozen, "quotaFrozen=${st.quotaFrozen}")
    check("U1 no ve el onboarding", st.planConfigured && st.onboardingDone, "planConfigured=${st.planConfigured} onboardingDone=${st.onboardingDone}")
    check("U1 esquema al dia", st.schemaVersion == Migration.SCHEMA, "schemaVersion=${st.schemaVersion}")
    check("U1 ramos del catalogo", st.coursesFromCatalog && st.courses.size == 8, "${st.courses.size} ramos, coursesFromCatalog=${st.coursesFromCatalog}")
    check("U1 ids intactos", st.courses.map { it.id } == Catalog.courses().map { it.id }, st.courses.map { it.id }.toString())
    check("U1 marcas por dia intactas", st.marksByDay.toString() == "{2026-12-14=12, 2026-12-15=12, 2026-12-16=12}", st.marksByDay.toString())

    // Campos nuevos de los ramos
    var ramosOk = true
    val semillas = HashSet<Int>()
    for (c in st.courses) {
        if (c.name.isBlank() || c.minutesPerItem != 30 || c.colorSeed == 0) ramosOk = false
        semillas.add(c.colorSeed)
    }
    check("U1 ramos con nombre, 30 min y color", ramosOk, "todos con nombre y minutesPerItem=30")
    check("U1 semillas de color distintas", semillas.size == st.courses.size, "${semillas.size} semillas distintas de ${st.courses.size}")

    // Horario disponible guardado
    check(
        "U1 horario de semana",
        Availability.minutesOf(st.availability, Calendar.MONDAY) == 280,
        "${Availability.minutesOf(st.availability, Calendar.MONDAY)} min (esperado 280)"
    )
    check(
        "U1 horario del sabado",
        Availability.minutesOf(st.availability, Calendar.SATURDAY) == 200,
        "${Availability.minutesOf(st.availability, Calendar.SATURDAY)} min (esperado 200)"
    )
    check(
        "U1 domingo libre",
        Availability.minutesOf(st.availability, Calendar.SUNDAY) == 0,
        "${Availability.minutesOf(st.availability, Calendar.SUNDAY)} min (esperado 0)"
    )

    // ------------------------------------------------------------------ idempotencia
    val json1 = Store.toJson(st)
    Store.save(ctx, st)
    val st2 = Store.load(ctx, ahora)
    val json2 = Store.toJson(st2)
    check("Segunda carga no cambia nada", json1 == json2, if (json1 == json2) "JSON identico" else "el JSON cambio")
    check(
        "Segunda carga conserva los numeros",
        st2.totalHechos == 36 && st2.totalItems == 172 && st2.quotaWeekday == 7 && st2.quotaSaturday == 5,
        "${st2.totalHechos} de ${st2.totalItems}, cuota ${st2.quotaWeekday}/${st2.quotaSaturday}"
    )

    // ------------------------------------------------------------------ U7: la cuota sale del horario
    val paraCongelar = Store.load(ctx, ahora)
    paraCongelar.quotaFrozen = false
    paraCongelar.quotaWeekday = 0
    paraCongelar.quotaSaturday = 0
    paraCongelar.freezeQuota(ahora)
    check(
        "U7 recalculada desde el horario da 7 y 5",
        paraCongelar.quotaWeekday == 7 && paraCongelar.quotaSaturday == 5,
        "cuota ${paraCongelar.quotaWeekday}/${paraCongelar.quotaSaturday} (esperado 7/5)"
    )
    val otroExamen = Store.load(ctx, ahora)
    otroExamen.examMillis = cal(2027, 1, 8, 9, 0)
    otroExamen.reconcileMarks(ahora)
    otroExamen.freezeQuota(ahora)
    check(
        "U7 mover el examen no cambia la cuota congelada",
        otroExamen.quotaWeekday == 7 && otroExamen.quotaSaturday == 5,
        "cuota ${otroExamen.quotaWeekday}/${otroExamen.quotaSaturday} con el examen el 08/01"
    )

    // ------------------------------------------------------------------ U2: instalacion limpia
    val prefsLimpio = SharedPreferences()
    val ctxLimpio = Context(prefsLimpio)
    val nuevo = Store.load(ctxLimpio, ahora)
    check("U2 instalacion limpia sin ramos", nuevo.courses.isEmpty(), "${nuevo.courses.size} ramos (esperado 0)")
    check("U2 instalacion limpia sin plan", !nuevo.planConfigured && !nuevo.onboardingDone, "planConfigured=${nuevo.planConfigured}")
    check("U2 instalacion limpia sin cuota", !nuevo.quotaFrozen && nuevo.quotaWeekday == 0, "cuotaFrozen=${nuevo.quotaFrozen}")
    check("U2 instalacion limpia sin marcas", nuevo.marksByDay.isEmpty(), "${nuevo.marksByDay.size} dias con marcas")
    check("U2 el plan empieza vacio", nuevo.planStartMillis == 0L, "planStart=${nuevo.planStartMillis}")

    // ------------------------------------------------------------------ U6: la cuenta del onboarding
    // 20 clases de 30 min, lunes a jueves de 09:00 a 13:00, examen el viernes.
    val tramos = LinkedHashMap<Int, List<IntArray>>()
    for (d in 0..6) tramos[d] = emptyList()
    for (d in 1..4) tramos[d] = listOf(intArrayOf(9 * 60, 13 * 60))
    val horario = Availability.encode(tramos)
    val ramo = Course.custom("calculo", "Cálculo I", 20, 0, 30)
    val u6 = AppState(mutableListOf(ramo), cal(2026, 12, 18, 9, 0))
    u6.availability = horario
    u6.planStartMillis = cal(2026, 12, 14)
    u6.planConfigured = true
    u6.schemaVersion = Migration.SCHEMA
    u6.freezeQuota(ahora)
    val diasU6 = StudyCalendar.studyDaysFrom(u6.planStart(ahora), u6.examMillis - 86_400_000L)
    val minutosPlan = 20 * 30
    val minutosDia = Math.ceil(minutosPlan.toDouble() / diasU6.size).toInt()
    check(
        "U6 dias de estudio",
        diasU6.size == 4,
        "${diasU6.size} dias (lunes a jueves)"
    )
    check(
        "U6 cuota del horario propio",
        u6.quotaWeekday == 5,
        "cuota ${u6.quotaWeekday} (esperado 5: ${minutosPlan} min / ${diasU6.size} dias = ${minutosDia} min, / 30 = 5)"
    )
    check("U6 sin sabado en el horario, sin cuota del sabado", u6.quotaSaturday == 0, "${u6.quotaSaturday}")

    // ------------------------------------------------------------------ ids del onboarding
    check(
        "Ids de ramo nuevos",
        Course.idFor("Cálculo I", emptySet()) == "calculo_i",
        Course.idFor("Cálculo I", emptySet()) + " (esperado calculo_i)"
    )
    check(
        "Id repetido lleva sufijo",
        Course.idFor("Cálculo I", setOf("calculo_i")) == "calculo_i_2",
        Course.idFor("Cálculo I", setOf("calculo_i"))
    )
    check(
        "Ramo nuevo con nombre, clases y minutos",
        Course.custom("calculo_i", "Cálculo I", 20, 0, 45).let {
            it.name == "Cálculo I" && it.totalItems == 20 && it.minutesPerItem == 45 && it.colorSeed != 0
        },
        "20 clases, 45 min, con semilla de color"
    )

    // ------------------------------------------------------------------ U8: el export
    val export = Migration.export(st, ahora)
    val root = JSONObject(export)
    check("U8 el export tiene sus 8 ramos", root.getJSONArray("courses").length() == 8, "${root.getJSONArray("courses").length()} ramos")
    check("U8 el export tiene 172 items", root.getJSONObject("totals").getInt("items") == 172, "${root.getJSONObject("totals").getInt("items")} items")
    check("U8 el export tiene horario", root.has("availability") && !Availability.isEmpty(root.get("availability").toString()), "availability presente")
    check("U8 el export tiene la fecha del examen", root.getLong("examMillis") == cal(2027, 1, 15, 9, 0), fecha(root.getLong("examMillis")))
    val claves = ArrayList<String>()
    val it = root.keys()
    while (it.hasNext()) claves.add(it.next().lowercase())
    val prohibidas = claves.filter { it.contains("mark") || it.contains("streak") || it.contains("racha") || it.contains("day") }
    check(
        "U8 el export no trae marcas ni racha",
        prohibidas.isEmpty(),
        if (prohibidas.isEmpty()) "claves: " + claves.toString() else "sobran: " + prohibidas.toString()
    )
    if (args.isNotEmpty()) {
        File(args[0]).writeText(export + "\n")
        println("export escrito en " + args[0])
    }

    // ------------------------------------------------------------------ salida
    println()
    println("ESTUDIOFOCUS · MIGRACION 0 -> 1 · " + fecha(ahora))
    println("=".repeat(96))
    for (l in lineas) println(l)
    println("=".repeat(96))
    val dias = StudyCalendar.countLeft(ahora, st.examMillis)
    println("Su plan, como lo ve la app despues de migrar:")
    println("  " + st.totalHechos + " de " + st.totalItems + " items · racha " + st.streakDays(ahora) + " dias · nivel " + st.level + " de 6")
    println("  plan desde " + fecha(st.planStart(ahora)) + " · examen " + fecha(st.examMillis))
    println("  cuota congelada: " + st.quotaWeekday + " de lunes a viernes, " + st.quotaSaturday + " el sabado")
    println("  dias de estudio hasta el examen: " + dias.studyDays + " (sin " + dias.sundays + " domingos y " + dias.holidays + " feriados)")
    val pace = PaceCalculator.compute(st, ahora)
    println("  hoy pide " + pace.todayTarget + " items y faltan " + pace.faltaHoy + " (" + pace.mensaje + ")")
    println()
    if (fallas == 0) {
        println("TODO OK: " + lineas.size + " comprobaciones.")
    } else {
        println("FALLARON " + fallas + " de " + lineas.size + " comprobaciones.")
        throw AssertionError("U1: fallaron " + fallas + " de " + lineas.size + " comprobaciones")
    }
}
