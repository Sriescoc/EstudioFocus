package com.estudio.focus.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.estudio.focus.model.AppState
import java.util.Calendar

/**
 * Paso 4 del onboarding: el resumen con los tres numeros y "Empezar el plan".
 *
 * Los numeros no se explican: se muestran. Salen todos de [OnboardingMath], que es la misma
 * cuenta que usa el paso 3, para que los dos pasos no puedan decir cosas distintas.
 */
object OnboardingSummary {

    fun step(ctx: Context, draft: OnboardingDraft): OnboardingStep {
        val r = OnboardingMath.resultado(draft)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ctx.title("Así queda tu plan", Theme.T.h1, Theme.text))

        col.addView(
            fila(ctx, "${r.totalItems}", if (r.totalItems == 1) "ítem" else "ítems"),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = ctx.dp(Theme.Sp.xl) }
        )
        col.addView(
            fila(ctx, "${r.diasDeEstudio}", if (r.diasDeEstudio == 1) "día de estudio" else "días de estudio"),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = ctx.dp(Theme.Sp.l) }
        )
        col.addView(
            fila(ctx, "${r.itemsPorDia}", if (r.itemsPorDia == 1) "ítem por día" else "ítems por día"),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = ctx.dp(Theme.Sp.l) }
        )

        col.addView(
            ctx.label(
                "La cuota se fija al empezar y no cambia.",
                Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, ctx.dp(Theme.Sp.xl), 0, 0) }
        )

        // Los casos raros se dicen aca, en una linea cada uno, sin formulas.
        for (aviso in r.avisos) {
            col.addView(
                ctx.label(aviso, Theme.Type.caption, Theme.Color.textMid).apply {
                    setPadding(0, ctx.dp(Theme.Sp.s), 0, 0)
                }
            )
        }

        return OnboardingStep(col) { r.totalItems > 0 && r.diasDeEstudio > 0 }
    }

    /** Un numero y su etiqueta, uno por fila. */
    private fun fila(ctx: Context, valor: String, etiqueta: String): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(ctx.number(valor, Theme.Type.numeralL, Theme.Color.textHi))
        row.addView(
            ctx.label(etiqueta, Theme.Type.body, Theme.Color.textMid).apply {
                setPadding(ctx.dp(Theme.Sp.m), 0, 0, 0)
            }
        )
        return row
    }

    /** Los numeros del plan a partir del borrador. Es lo que recibe quien confirma. */
    fun resultado(draft: OnboardingDraft): OnboardingResult = OnboardingMath.resultado(draft)
}

/**
 * La cuenta de la seccion 4, en un solo lugar: dias de estudio, minutos por dia e items por dia.
 *
 * 1. Minutos totales del plan: cada item por lo que lleva su ramo.
 * 2. Minutos por dia: el total repartido en los dias de estudio, hacia arriba al multiplo de 5.
 * 3. Items por dia: los minutos del dia divididos lo que lleva un item, hacia arriba. Cuando los
 *    ramos tienen largos distintos se usa el promedio ponderado por items, para que la cuenta no
 *    dependa de cual ramo se mire.
 */
internal object OnboardingMath {

    fun minutosDelDia(millis: Long): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    fun esFechaFutura(millis: Long, now: Long = System.currentTimeMillis()): Boolean =
        AppState.startOfDay(millis) > AppState.startOfDay(now)

    /**
     * Dias con tramos desde hoy hasta la vispera del examen. Hoy cuenta solo si todavia le queda
     * algun tramo por delante; si ya paso el ultimo, hoy no suma.
     */
    fun diasDeEstudio(draft: OnboardingDraft, now: Long = System.currentTimeMillis()): Int {
        val hoy = AppState.startOfDay(now)
        val examen = AppState.startOfDay(draft.examMillis)
        if (examen <= hoy) return 0
        val minutoAhora = minutosDelDia(now)
        var dias = 0
        val c = Calendar.getInstance()
        c.timeInMillis = hoy
        while (c.timeInMillis < examen) {
            val clave = c.get(Calendar.DAY_OF_WEEK) - 1 // 0 = domingo, como en availability
            val tramos = draft.availability[clave]
            if (!tramos.isNullOrEmpty()) {
                val esHoy = c.timeInMillis == hoy
                val queda = if (esHoy) tramos.any { it.hastaMin > minutoAhora } else true
                if (queda) dias++
            }
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return dias
    }

    fun totalItems(draft: OnboardingDraft): Int = draft.courses.sumOf { it.items }

    fun minutosTotales(draft: OnboardingDraft): Int = draft.courses.sumOf { it.minutos }

    fun minutosPorDia(draft: OnboardingDraft, dias: Int): Int {
        if (dias <= 0) return 0
        val crudo = Math.ceil(minutosTotales(draft).toDouble() / dias.toDouble()).toInt()
        return ((crudo + 4) / 5) * 5
    }

    fun promedioMinutosPorItem(draft: OnboardingDraft): Double {
        val items = totalItems(draft)
        if (items <= 0) return 30.0
        return minutosTotales(draft).toDouble() / items.toDouble()
    }

    fun itemsPorDia(draft: OnboardingDraft, minutosDia: Int): Int {
        if (minutosDia <= 0) return 0
        val promedio = promedioMinutosPorItem(draft)
        if (promedio <= 0.0) return 0
        return Math.ceil(minutosDia / promedio).toInt()
    }

    /**
     * Los dos casos raros que el resumen tiene que decir:
     * un dia cuyos tramos no alcanzan para un bloque, y dos dias de estudio con la cuota alta.
     * Con un solo dia de estudio no se avisa nada: lo dice el numero.
     */
    fun avisos(draft: OnboardingDraft, dias: Int): List<String> {
        val out = ArrayList<String>()
        for (d in 0..6) {
            val tramos = draft.availability[d]
            if (tramos.isNullOrEmpty()) continue
            if (tramos.all { it.minutos < 40 }) {
                out.add(nombreDia(d) + " no alcanza para un bloque.")
            }
        }
        if (dias == 2) out.add("Con 2 días de estudio la cuota diaria es alta.")
        return out
    }

    fun nombreDia(dia: Int): String = when (dia) {
        0 -> "Los domingos"
        1 -> "Los lunes"
        2 -> "Los martes"
        3 -> "Los miércoles"
        4 -> "Los jueves"
        5 -> "Los viernes"
        else -> "Los sábados"
    }

    fun resultado(draft: OnboardingDraft, now: Long = System.currentTimeMillis()): OnboardingResult {
        val dias = diasDeEstudio(draft, now)
        val minutos = minutosPorDia(draft, dias)
        return OnboardingResult(
            courses = draft.courses.toList(),
            availability = draft.availability.mapValues { it.value.toList() },
            examMillis = draft.examMillis,
            diasDeEstudio = dias,
            totalItems = totalItems(draft),
            minutosPorDia = minutos,
            itemsPorDia = itemsPorDia(draft, minutos),
            avisos = avisos(draft, dias)
        )
    }
}
