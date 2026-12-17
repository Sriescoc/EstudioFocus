package com.estudio.focus.model

import com.estudio.focus.logic.Pace
import com.estudio.focus.logic.PaceCalculator
import com.estudio.focus.logic.Schedule
import com.estudio.focus.logic.StudyCalendar
import java.util.Calendar

/** Las seis etapas de la mascota y lo que significa cada una, en palabras simples. */
object Levels {
    const val COUNT = 6
    val names = arrayOf("Huevo", "Eclosión", "Cría", "Joven", "Adulto", "Héroe")
    val meaning = arrayOf(
        "el plan recién empieza",
        "ya arrancaste",
        "le agarraste el ritmo",
        "vas por la mitad",
        "casi llegas al examen",
        "llegaste al examen con todo marcado"
    )
}

/** Un ramo del semestre. El avance se marca clase por clase y ayudantia por ayudantia. */
class Course(
    val id: String,
    var name: String,
    var shortName: String,
    var totalClases: Int,
    var totalAyudantias: Int,
    val accent: Int,
    val doneClases: MutableSet<Int> = LinkedHashSet(),
    val doneAyudantias: MutableSet<Int> = LinkedHashSet(),
    var lastStudied: Long = 0L,
    /** Cuanto le lleva estudiar un item de este ramo: lo que se elige en el onboarding. */
    var minutesPerItem: Int = 30,
    /** De donde sale el degradado del monograma, para que dos ramos no salgan iguales. */
    var colorSeed: Int = 0
) {
    val clasesHechas: Int get() = doneClases.size
    val ayudantiasHechas: Int get() = doneAyudantias.size
    val totalItems: Int get() = totalClases + totalAyudantias
    val hechos: Int get() = clasesHechas + ayudantiasHechas
    val faltan: Int get() = (totalItems - hechos).coerceAtLeast(0)
    val pct: Int get() = if (totalItems <= 0) 0 else (hechos * 100 / totalItems)

    /** Devuelve true si el item quedo marcado (y false si se desmarco). */
    fun toggleClase(n: Int): Boolean {
        val marcado = if (doneClases.contains(n)) {
            doneClases.remove(n)
            false
        } else {
            doneClases.add(n)
            true
        }
        if (marcado) lastStudied = System.currentTimeMillis()
        return marcado
    }

    fun toggleAyudantia(n: Int): Boolean {
        val marcado = if (doneAyudantias.contains(n)) {
            doneAyudantias.remove(n)
            false
        } else {
            doneAyudantias.add(n)
            true
        }
        if (marcado) lastStudied = System.currentTimeMillis()
        return marcado
    }

    companion object {
        /**
         * Ramo de una instalacion nueva: no viene del catalogo, asi que el nombre y el total de
         * items son los que escribio el usuario. El id se genera con el nombre porque es la
         * clave de las marcas guardadas.
         */
        fun custom(
            id: String,
            name: String,
            clases: Int,
            ayudantias: Int = 0,
            minutesPerItem: Int = 30,
            colorSeed: Int = 0
        ): Course = Course(
            id = id,
            name = name,
            shortName = shortNameOf(name),
            totalClases = clases.coerceAtLeast(0),
            totalAyudantias = ayudantias.coerceAtLeast(0),
            accent = Catalog.accentFor(id),
            minutesPerItem = if (minutesPerItem <= 0) 30 else minutesPerItem,
            colorSeed = if (colorSeed == 0) seedOf(id) else colorSeed
        )

        /** Id estable a partir del nombre: minusculas, sin acentos, con guion bajo. */
        fun idFor(name: String, taken: Set<String>): String {
            val plano = StringBuilder()
            for (ch in name.lowercase()) {
                plano.append(
                    when (ch) {
                        'á', 'à', 'ä', 'â' -> 'a'
                        'é', 'è', 'ë', 'ê' -> 'e'
                        'í', 'ì', 'ï', 'î' -> 'i'
                        'ó', 'ò', 'ö', 'ô' -> 'o'
                        'ú', 'ù', 'ü', 'û' -> 'u'
                        'ñ' -> 'n'
                        else -> ch
                    }
                )
            }
            val base = plano.toString()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "ramo" }
            if (base !in taken) return base
            var n = 2
            while (base + "_" + n in taken) n++
            return base + "_" + n
        }

        /** Nombre corto para las fichas: dos palabras como mucho, recortadas. */
        fun shortNameOf(name: String): String {
            val palabras = name.trim().split(Regex("[ ]+")).filter { it.isNotBlank() }
            if (palabras.isEmpty()) return ""
            if (palabras.size == 1) return palabras[0].take(14)
            return (palabras[0].take(10) + " " + palabras[1].take(9)).trim()
        }

        /** Semilla de color estable por id: el mismo ramo siempre del mismo tono. */
        fun seedOf(id: String): Int = id.hashCode() and 0x7FFFFFFF
    }
}

class AppState(
    val courses: MutableList<Course>,
    var examMillis: Long,
    var activeCourseId: String? = null,
    var lockEnabled: Boolean = true,
    var testLockUntil: Long = 0L,
    var sessionSkippedUntil: Long = 0L,
    /** Items marcados por dia, con la fecha como clave (aaaa-mm-dd). */
    val marksByDay: MutableMap<String, Int> = LinkedHashMap(),
    /** Primer dia del plan (cuando empezo a contar el avance). 0 = se deduce. */
    var planStartMillis: Long = 0L,
    /**
     * Cuota diaria original del plan, congelada el primer dia: la de un dia de semana y la de
     * un sabado. 0 = todavia no se congelo (se calcula una vez y no se vuelve a tocar).
     * No se recalcula nunca: si se recalculara, cada dia que pasa pediria mas.
     */
    var quotaWeekday: Int = 0,
    var quotaSaturday: Int = 0,
    /** Ya se congelo la cuota: no se vuelve a calcular nunca. */
    var quotaFrozen: Boolean = false,
    /** 0 es la app de antes del salto; 1 es esta. Solo sube. */
    var schemaVersion: Int = 0,
    /** La app ya tiene plan y no muestra el onboarding. Ver Migration.isConfigured. */
    var planConfigured: Boolean = false,
    /** El onboarding de cuatro pasos ya se hizo una vez. */
    var onboardingDone: Boolean = false,
    /** Horario disponible serializado. De aca salen los bloques y la cuota. */
    var availability: String = "",
    /** Largo objetivo de un bloque, en minutos. */
    var blockMinutes: Int = 85,
    /** Descanso entre bloques, en minutos. */
    var breakMinutes: Int = 10,
    /** True en su instalacion: los ramos vienen del catalogo y no se editan como los nuevos. */
    var coursesFromCatalog: Boolean = true,
    /** Interruptor unico de los sonidos de la app. Apagado por defecto. */
    var soundOn: Boolean = false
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

    /** Dias de estudio que quedan: sin domingos ni feriados. */
    fun studyDaysToExam(now: Long = System.currentTimeMillis()): Int =
        StudyCalendar.countLeft(now, examMillis).studyDays

    fun countdown(now: Long = System.currentTimeMillis()): StudyCalendar.Count =
        StudyCalendar.countLeft(now, examMillis)

    fun dayKey(millis: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return String.format(
            java.util.Locale.US, "%04d-%02d-%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun marksOn(key: String): Int = marksByDay[key] ?: 0

    /**
     * Cuadra el libro de marcas por dia con el total de items marcados: toda marca cuenta en
     * algun dia. Las marcas anteriores al inicio del plan (o sin fecha, de versiones viejas)
     * se cuentan en el primer dia del plan, para que "hoy" y "en total" nunca se contradigan.
     */
    fun reconcileMarks(now: Long = System.currentTimeMillis()) {
        val inicio = planStart(now)
        val keyInicio = dayKey(inicio)
        val viejas = marksByDay.keys.filter { it < keyInicio }
        if (viejas.isNotEmpty()) {
            var suma = 0
            for (k in viejas) {
                suma += marksOn(k)
                marksByDay.remove(k)
            }
            marksByDay[keyInicio] = marksOn(keyInicio) + suma
        }
        var diff = totalHechos - marksByDay.values.fold(0) { a, b -> a + b }
        if (diff != 0) {
            marksByDay[keyInicio] = (marksOn(keyInicio) + diff).coerceAtLeast(0)
        }
        diff = totalHechos - marksByDay.values.fold(0) { a, b -> a + b }
        if (diff < 0) {
            // Sobran marcas: se descuentan desde el dia mas nuevo hacia atras.
            for (k in marksByDay.keys.sortedDescending()) {
                if (diff == 0) break
                val v = marksOn(k)
                val quitar = minOf(v, -diff)
                if (quitar > 0) {
                    marksByDay[k] = v - quitar
                    diff += quitar
                }
            }
        }
    }

    fun marksToday(now: Long = System.currentTimeMillis()): Int = marksOn(dayKey(now))

    fun addMark(delta: Int, now: Long = System.currentTimeMillis()) {
        val k = dayKey(now)
        marksByDay[k] = (marksOn(k) + delta).coerceAtLeast(0)
    }

    /**
     * Racha: dias seguidos con al menos un item marcado, contando hacia atras desde hoy.
     * Si hoy todavia no marco nada, la racha sigue viva desde ayer.
     */
    fun streakDays(now: Long = System.currentTimeMillis()): Int {
        var dia = startOfDay(now)
        if (marksOn(dayKey(dia)) <= 0) dia -= 86_400_000L
        var racha = 0
        while (racha < 400 && marksOn(dayKey(dia)) > 0) {
            racha++
            dia -= 86_400_000L
        }
        return racha
    }

    /** Puntos del juego: 10 por cada item marcado. Los 172 items del plan son 1720 XP. */
    val xp: Int get() = totalHechos * 10
    val xpTotal: Int get() = totalItems * 10

    /** Primer item del nivel: los seis niveles se reparten parejo sobre los items del plan. */
    fun levelStartItem(level: Int): Int {
        val k = (level - 1).coerceIn(0, Levels.COUNT - 1)
        return Math.ceil(k.toDouble() * totalItems.toDouble() / Levels.COUNT).toInt()
    }

    /** Nivel de la mascota, de 1 a 6. Sale de los items marcados. */
    val level: Int
        get() {
            var lv = 1
            for (k in 2..Levels.COUNT) if (totalHechos >= levelStartItem(k)) lv = k
            return lv
        }

    val levelName: String get() = Levels.names[level - 1]
    val levelMeaning: String get() = Levels.meaning[level - 1]

    /** XP dentro del nivel actual. */
    val xpInLevel: Int get() = (totalHechos - levelStartItem(level)) * 10

    /** XP que pide el nivel actual completo, para la barra. */
    val levelXpSpan: Int
        get() {
            val fin = if (level >= Levels.COUNT) totalItems + 1 else levelStartItem(level + 1)
            return ((fin - levelStartItem(level)) * 10).coerceAtLeast(10)
        }

    /** Items que pide un nivel completo, para decirlo en palabras. */
    val levelItems: Int get() = levelXpSpan / 10

    /** XP que falta para el nivel siguiente. Cero en el ultimo nivel. */
    val xpToNext: Int
        get() = if (level >= Levels.COUNT) 0
        else (levelStartItem(level + 1) * 10 - xp).coerceAtLeast(0)

    /** Ultimos siete dias (el de hoy al final), con la inicial del dia de la semana. */
    fun lastWeek(now: Long = System.currentTimeMillis()): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>(7)
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.add(Calendar.DAY_OF_YEAR, -6)
        val initials = arrayOf("D", "L", "M", "M", "J", "V", "S")
        for (i in 0 until 7) {
            val key = dayKey(c.timeInMillis)
            out.add(initials[c.get(Calendar.DAY_OF_WEEK) - 1] to marksOn(key))
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out
    }

    /**
     * Congela la cuota diaria una sola vez: los items que faltaban cuando arranco el plan,
     * repartidos por los minutos de estudio que hay desde ese dia hasta la víspera del examen.
     * Devuelve true si hubo algo que guardar.
     */
    fun freezeQuota(now: Long = System.currentTimeMillis()): Boolean {
        if (quotaFrozen) return false
        val inicio = planStart(now)
        val dias = StudyCalendar.studyDaysFrom(inicio, examMillis - 86_400_000L)
        // Los minutos de cada dia salen del horario disponible del usuario. Si todavia no hay
        // horario guardado, de los minutos del horario fijo de la app (su instalacion es asi).
        val capacidad = dias.sumOf { Availability.minutesOf(availability, dayOfWeek(it)) }
        if (capacidad <= 0) return false
        // Lo que faltaba el primer dia del plan: esa es la cuota que el vio entonces y la que
        // se mantiene. Si se calculara con lo que falta hoy, la cuota bajaria sola al avanzar.
        val hechosAlEmpezar = marksOn(dayKey(inicio))
        val restantes = (totalItems - hechosAlEmpezar).coerceAtLeast(0)
        val minutosSemana = Availability.minutesOf(availability, Calendar.MONDAY)
        val minutosSabado = Availability.minutesOf(availability, Calendar.SATURDAY)
        val semana = if (restantes == 0 || minutosSemana <= 0) 0
        else Math.ceil(restantes.toDouble() * minutosSemana.toDouble() / capacidad).toInt()
        val sabado = if (restantes == 0 || minutosSabado <= 0) 0
        else Math.ceil(restantes.toDouble() * minutosSabado.toDouble() / capacidad).toInt()
        planStartMillis = inicio
        quotaWeekday = semana
        quotaSaturday = sabado
        quotaFrozen = true
        return true
    }

    /** Primer dia del plan: el guardado, o el dia de la primera marca, o hoy. */
    fun planStart(now: Long = System.currentTimeMillis()): Long {
        if (planStartMillis > 0L) return planStartMillis
        val primera = marksByDay.keys.minOrNull()
        if (primera != null) {
            try {
                val partes = primera.split("-")
                val c = Calendar.getInstance()
                c.set(partes[0].toInt(), partes[1].toInt() - 1, partes[2].toInt(), 0, 0, 0)
                c.set(Calendar.MILLISECOND, 0)
                return c.timeInMillis
            } catch (e: Exception) {
            }
        }
        return now
    }

    /** Como va el ritmo: atrasado, al dia o adelantado, y la meta para mañana. */
    fun pace(now: Long = System.currentTimeMillis()): Pace = PaceCalculator.compute(this, now)

    /** Cuantos items hay que marcar por dia de estudio para llegar al examen. */
    fun dailyTarget(now: Long = System.currentTimeMillis()): Int {
        val faltan = (totalItems - totalHechos).coerceAtLeast(0)
        val dias = studyDaysToExam(now)
        if (faltan == 0) return 0
        if (dias <= 0) return faltan
        return Math.ceil(faltan.toDouble() / dias.toDouble()).toInt()
    }

    /** El ramo que mas conviene tocar ahora: el que tiene mas items pendientes. */
    fun nextCourse(): Course? = courses
        .filter { it.totalItems > 0 }
        .maxByOrNull { it.faltan }

    fun streak(now: Long = System.currentTimeMillis()): Int {
        var dias = 0
        val c = Calendar.getInstance()
        c.timeInMillis = now
        var guard = 0
        while (guard < 60) {
            val key = dayKey(c.timeInMillis)
            val cuenta = marksOn(key)
            if (cuenta > 0) {
                dias++
            } else if (dias > 0 || guard > 0) {
                break
            }
            c.add(Calendar.DAY_OF_YEAR, -1)
            guard++
        }
        return dias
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

/** Dia de la semana de una fecha, con la convencion de Calendar (1 domingo, 7 sabado). */
fun dayOfWeek(millis: Long): Int {
    val c = Calendar.getInstance()
    c.timeInMillis = millis
    return c.get(Calendar.DAY_OF_WEEK)
}

/**
 * El horario disponible: siete dias, cada uno con los tramos que tenga.
 * Formato guardado, con 0 = domingo:
 * {"1":[["09:00","13:20"],["15:00","18:30"]],"6":[["10:30","13:00"]],"0":[]}
 *
 * De aca salen los bloques sugeridos y la cuota. Un dia sin tramos no es dia de estudio.
 * Si el horario esta vacio (su instalacion antes de migrar), se usan los minutos del horario
 * fijo de la app, para que nada cambie de numero.
 */
object Availability {

    /** Minutos de estudio de ese dia. 0 si no hay tramos. */
    fun minutesOf(raw: String, dayOfWeek: Int): Int {
        val tramos = tramos(raw)
        if (tramos.isEmpty()) return fallbackMinutes(dayOfWeek)
        return tramos[dayIndex(dayOfWeek)]?.sumOf { it[1] - it[0] } ?: 0
    }

    /** Tramos de un dia, como pares de minutos desde medianoche. */
    fun tramosOf(raw: String, dayOfWeek: Int): List<IntArray> =
        tramos(raw)[dayIndex(dayOfWeek)] ?: emptyList()

    fun isEmpty(raw: String): Boolean = tramos(raw).values.all { it.isEmpty() }

    /** Dia de Calendar (1 domingo) al indice guardado (0 domingo). */
    fun dayIndex(dayOfWeek: Int): Int = dayOfWeek - 1

    /** Lee el JSON guardado. Un texto roto devuelve vacio: nunca rompe la app. */
    fun tramos(raw: String): Map<Int, List<IntArray>> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<Int, List<IntArray>>()
        try {
            val root = org.json.JSONObject(raw)
            val claves = root.keys()
            while (claves.hasNext()) {
                val k = claves.next()
                val dia = k.toIntOrNull() ?: continue
                if (dia < 0 || dia > 6) continue
                val arr = root.optJSONArray(k) ?: continue
                val lista = ArrayList<IntArray>()
                for (i in 0 until arr.length()) {
                    val par = arr.optJSONArray(i) ?: continue
                    if (par.length() < 2) continue
                    val desde = minuteOf(par.optString(0))
                    val hasta = minuteOf(par.optString(1))
                    if (hasta > desde) lista.add(intArrayOf(desde, hasta))
                }
                if (lista.isNotEmpty()) out[dia] = lista
            }
        } catch (e: Exception) {
            return emptyMap()
        }
        return out
    }

    /** "09:00" a minutos desde medianoche. -1 si no se entiende. */
    fun minuteOf(hhmm: String): Int {
        val partes = hhmm.trim().split(":")
        if (partes.size != 2) return -1
        val h = partes[0].toIntOrNull() ?: return -1
        val m = partes[1].toIntOrNull() ?: return -1
        if (h < 0 || h > 23 || m < 0 || m > 59) return -1
        return h * 60 + m
    }

    /** Minutos a "09:00". */
    fun hhmm(minutes: Int): String =
        String.format(java.util.Locale.US, "%02d:%02d", minutes / 60, minutes % 60)

    /** Guarda el horario: siempre las siete claves, para que un dia vacio se lea como vacio. */
    fun encode(tramos: Map<Int, List<IntArray>>): String {
        val root = org.json.JSONObject()
        for (d in 0..6) {
            val arr = org.json.JSONArray()
            for (t in tramos[d] ?: emptyList()) {
                val par = org.json.JSONArray()
                par.put(hhmm(t[0]))
                par.put(hhmm(t[1]))
                arr.put(par)
            }
            root.put(d.toString(), arr)
        }
        return root.toString()
    }

    /** Sin horario guardado: los minutos del horario fijo de la app. */
    private fun fallbackMinutes(dayOfWeek: Int): Int = when (dayOfWeek) {
        Calendar.SUNDAY -> 0
        Calendar.SATURDAY -> Schedule.SATURDAY_MINUTES
        else -> Schedule.WEEKDAY_MINUTES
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
        Course("corp_fin", "Corporate Finance", "Corporate", 17, 10, 0xFF43E0C8.toInt()),
        Course("fin_analysis", "Financial Analysis", "Fin. Analysis", 20, 5, 0xFF43E0C8.toInt()),
        Course("intl_fin", "International Finance", "Intl Finance", 25, 0, 0xFF43E0C8.toInt()),
        Course("supply_chain", "Supply Chain Management", "Supply Chain", 20, 0, 0xFF43E0C8.toInt()),
        Course("intl_trade", "International Trade", "Intl Trade", 22, 5, 0xFF43E0C8.toInt()),
        Course("dyn_global", "Dynamic Global Forces", "Dyn. Global", 15, 0, 0xFF43E0C8.toInt()),
        Course("global_bus_env", "Global Business Environments", "Global Env.", 22, 0, 0xFF43E0C8.toInt()),
        Course("marketing_1", "Marketing I", "Marketing", 11, 0, 0xFF43E0C8.toInt())
    )

    fun accentFor(id: String): Int = courses().firstOrNull { it.id == id }?.accent ?: 0xFF7C6CFF.toInt()
}
