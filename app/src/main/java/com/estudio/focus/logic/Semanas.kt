package com.estudio.focus.logic

import com.estudio.focus.model.AppState
import java.util.Calendar

/**
 * EL HISTORICO POR SEMANA, sacado del libro de marcas por dia que la app ya guarda.
 *
 * Lo que hay guardado es una cosa sola: cuantos items se marcaron cada dia, con la fecha como
 * clave (`marksByDay`). No hay detalle por ramo ni por item, y esta vista no inventa nada: suma
 * los dias que existen y no toca el libro. `reconcileMarks` sigue corriendo como siempre.
 *
 * LA SEMANA ES LA DEL CALENDARIO, de lunes a domingo, recortada al plan: la primera empieza el
 * dia en que arranco el plan y la ultima termina hoy. Santiago pide "cada semana", y una semana
 * para cualquiera es la del almanaque, no un bloque de siete dias desde el dia uno.
 *
 * EL PROMEDIO SE CALCULA SOBRE DIAS DE ESTUDIO TRANSCURRIDOS, y no sobre los siete dias ni sobre
 * los dias con actividad. Es el mismo criterio que usa la app para la cuenta al examen, para la
 * cuota y para el ritmo: los domingos y feriados son libres por diseno, asi que meterlos en el
 * divisor castiga un dia que no habia que estudiar. Y dividir solo por los dias con actividad
 * hace que dos dias buenos en una semana de dos den un promedio altisimo: un numero que miente.
 *
 * SI NO HAY NINGUN DIA DE ESTUDIO TRANSCURRIDO NO HAY PROMEDIO: [Semana.promedio] devuelve null y
 * la vista muestra un guion. Un cero ahi seria mentira, porque no es que se hizo cero, es que
 * todavia no habia dias que contar.
 */
object Semanas {

    /** Un dia de la semana: los items que se marcaron, si era de estudio y la meta que pedia. */
    class Dia(val millis: Long, val items: Int, val esEstudio: Boolean, val meta: Int)

    /**
     * Una semana del plan. [items] suma todos los dias, tambien los que no son de estudio (si
     * marco un domingo, esos items existen). [diasDeEstudio] cuenta solo los de estudio que ya
     * pasaron, que es el divisor del promedio.
     */
    class Semana(
        val numero: Int,
        val desde: Long,
        val hasta: Long,
        val items: Int,
        val diasDeEstudio: Int,
        val diasConActividad: Int,
        val enCurso: Boolean,
        val dias: List<Dia>
    ) {
        /** Items por dia de estudio transcurrido, o null si todavia no transcurrio ninguno. */
        val promedio: Float? get() = if (diasDeEstudio <= 0) null else items.toFloat() / diasDeEstudio

        /** La meta diaria que pide el plan en esa semana: la de un dia de semana o la del sabado. */
        val meta: Int get() = dias.firstOrNull { it.esEstudio && it.meta > 0 }?.meta ?: 0
    }

    private fun dia0(millis: Long): Calendar = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    /** El lunes de la semana de esa fecha, a las cero. */
    private fun lunesDe(millis: Long): Calendar {
        val c = dia0(millis)
        val dia = c.get(Calendar.DAY_OF_WEEK)
        val atras = if (dia == Calendar.SUNDAY) 6 else dia - Calendar.MONDAY
        c.add(Calendar.DAY_OF_MONTH, -atras)
        return c
    }

    /** Las semanas del plan, de la primera a la que esta corriendo. */
    fun de(state: AppState, now: Long = System.currentTimeMillis()): List<Semana> {
        val hoy = dia0(now)
        val inicio = dia0(state.planStart(now))
        val lunes = lunesDe(inicio.timeInMillis)
        val ultimoLunes = lunesDe(hoy.timeInMillis)
        val semanas = ArrayList<Semana>()
        var numero = 1
        while (lunes.timeInMillis <= ultimoLunes.timeInMillis) {
            val enCurso = lunes.timeInMillis == ultimoLunes.timeInMillis
            val dias = ArrayList<Dia>()
            var items = 0
            var estudio = 0
            var conActividad = 0
            val c = lunes.clone() as Calendar
            for (i in 0..6) {
                val dentroDelPlan = c.timeInMillis >= inicio.timeInMillis
                val yaPaso = c.timeInMillis <= hoy.timeInMillis
                if (dentroDelPlan && yaPaso) {
                    val n = state.marksOn(state.dayKey(c.timeInMillis))
                    val deEstudio = StudyCalendar.isStudyDay(c.timeInMillis)
                    val meta = when {
                        !deEstudio -> 0
                        c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY -> state.quotaSaturday
                        else -> state.quotaWeekday
                    }
                    dias.add(Dia(c.timeInMillis, n, deEstudio, meta))
                    items += n
                    if (deEstudio) {
                        estudio++
                        if (n > 0) conActividad++
                    }
                }
                c.add(Calendar.DAY_OF_MONTH, 1)
            }
            val desde = maxOf(lunes.timeInMillis, inicio.timeInMillis)
            val fin = lunes.clone() as Calendar
            fin.add(Calendar.DAY_OF_MONTH, 6)
            val hasta = minOf(fin.timeInMillis, hoy.timeInMillis)
            semanas.add(Semana(numero, desde, hasta, items, estudio, conActividad, enCurso, dias))
            lunes.add(Calendar.DAY_OF_MONTH, 7)
            numero++
        }
        return semanas
    }
}
