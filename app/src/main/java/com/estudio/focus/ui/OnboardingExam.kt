package com.estudio.focus.ui

import android.app.DatePickerDialog
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Paso 3 del onboarding: la fecha del examen.
 *
 * Es el mismo selector de Ajustes (la fila con la fecha debajo y el chevron, que abre el
 * calendario del sistema), con el 15 de enero de 2027 como valor inicial, que es el que trae
 * [OnboardingDraft] desde `Catalog.defaultExamMillis()`.
 *
 * Debajo va la cuenta en vivo. Si la fecha es hoy o ya paso, el texto cambia y la accion
 * primaria del host se apaga.
 */
object OnboardingExam {

    private val fechaLarga: SimpleDateFormat =
        SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CL"))

    fun step(ctx: Context, draft: OnboardingDraft): OnboardingStep {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ctx.title("¿Cuándo es el examen?", Theme.T.h1, Theme.text))

        val valor = ctx.label(
            fechaLarga.format(Date(draft.examMillis)), Theme.Type.body, Theme.Color.textMid
        ).apply { setPadding(0, ctx.dp(Theme.Sp.xxs), 0, 0) }

        val cuenta = ctx.label("", Theme.Type.body, Theme.Color.textMid).apply {
            setPadding(0, ctx.dp(Theme.Sp.l), 0, 0)
        }

        val fila = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            minimumHeight = ctx.dp(44)
            setPadding(0, ctx.dp(Theme.Sp.l), 0, ctx.dp(Theme.Sp.l))
        }
        val textos = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        textos.addView(
            ctx.label("Fecha del examen", Theme.Type.bodyStrong, Theme.Color.textHi, true)
        )
        textos.addView(valor)
        fila.addView(
            textos,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = ctx.dp(Theme.Sp.m) }
        )
        fila.addView(AppIcon(ctx, AppIcon.CHEVRON).apply {
            tint = Theme.Color.textLo
            sizeDp = 20
        })

        // El paso se declara antes de pintar para que la cuenta pueda avisarle al host.
        var paso: OnboardingStep? = null

        fun pintar() {
            valor.text = fechaLarga.format(Date(draft.examMillis))
            val dias = OnboardingMath.diasDeEstudio(draft)
            cuenta.text = when {
                !OnboardingMath.esFechaFutura(draft.examMillis) -> "Elige una fecha futura."
                dias == 1 -> "1 día de estudio hasta el examen."
                else -> "$dias días de estudio hasta el examen."
            }
            paso?.onChange?.invoke()
        }

        fila.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = draft.examMillis }
            DatePickerDialog(ctx, { _, year, month, day ->
                val nuevo = Calendar.getInstance().apply {
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, day)
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                draft.examMillis = nuevo.timeInMillis
                pintar()
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        col.addView(fila)
        col.addView(cuenta)

        val nuevo = OnboardingStep(col) {
            OnboardingMath.esFechaFutura(draft.examMillis) &&
                OnboardingMath.diasDeEstudio(draft) > 0
        }
        paso = nuevo
        pintar()
        return nuevo
    }
}
