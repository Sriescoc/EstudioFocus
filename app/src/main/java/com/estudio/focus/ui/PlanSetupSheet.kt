package com.estudio.focus.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.estudio.focus.data.Store
import com.estudio.focus.logic.StudyCalendar
import com.estudio.focus.model.AppState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Hoja de configuracion del plan (seccion 2 de "Los seis estados vacios").
 *
 * 80% de alto, una sola pantalla, tres filas y un boton al pie. Es la hoja que abre el boton
 * "Configurar mi plan" del estado recien instalada, y la arma el constructor 1 desde su pantalla.
 *
 * Esta hoja NO aplica la fecha: la elige, la muestra, recalcula los dias de estudio y la entrega
 * en [onConfirm]. Quien llama decide que hacer con ella. Para eso esta tambien [applyPlan], que
 * hace los cuatro pasos del documento (dia de hoy, configurado, cuota congelada, guardado) por si
 * el llamador prefiere no escribirlos a mano.
 */
object PlanSetupSheet {

    private val fechaLarga: SimpleDateFormat =
        SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CL"))

    /** Abre la hoja. [onConfirm] recibe la fecha elegida, en millis, con la hora 09:00. */
    fun show(activity: Activity, state: AppState, onConfirm: (Long) -> Unit) {
        var cerrar: (() -> Unit)? = null
        val content = build(activity, state, onConfirm) { cerrar?.invoke() }
        cerrar = SheetHost.show(activity, content)
    }

    /**
     * Los cuatro pasos del documento al confirmar: el plan arranca hoy, queda marcado como
     * configurado, la cuota se congela con la fecha elegida y se guarda.
     * La cuota no se vuelve a repartir: si ya estaba congelada, `freezeQuota()` no hace nada.
     */
    fun applyPlan(ctx: Context, state: AppState, examMillis: Long) {
        aplicar(state, examMillis)
        Store.save(ctx, state)
    }

    /** Los cuatro pasos del cierre, sin guardar: la prueba del onboarding lo compara con la semilla. */
    fun aplicar(state: AppState, examMillis: Long, now: Long = System.currentTimeMillis()) {
        state.examMillis = examMillis
        state.planStartMillis = AppState.startOfDay(now)
        state.planConfigured = true
        state.freezeQuota(now)
    }

    private fun build(
        activity: Activity,
        state: AppState,
        onConfirm: (Long) -> Unit,
        dismiss: () -> Unit
    ): View {
        val ctx = activity
        // 80% del alto de la pantalla, medido una vez: la hoja no cambia de tamano con la fecha.
        val alto = (activity.resources.displayMetrics.heightPixels * 0.80f).toInt()
        var elegida = state.examMillis

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.l),
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.xxl)
            )
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, alto)
        }

        // ---- Encabezado: titulo y X de 44 dp ------------------------------------------------
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            ctx.title("Configurar el plan", Theme.T.h1, Theme.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val close = FrameLayout(ctx).apply {
            isClickable = true
            setOnClickListener { dismiss() }
            pressFeedback(0.92f)
        }
        close.addView(AppIcon(ctx, AppIcon.CLOSE).apply {
            tint = Theme.textDim
            layoutParams = FrameLayout.LayoutParams(ctx.dp(20), ctx.dp(20)).apply {
                gravity = Gravity.CENTER
            }
        })
        head.addView(close, LinearLayout.LayoutParams(ctx.dp(44), ctx.dp(44)))
        col.addView(head)

        // ---- Fila 1: fecha del examen, con el calendario del sistema ------------------------
        val fechaValor = ctx.label(
            fechaLarga.format(Date(elegida)), Theme.Type.body, Theme.Color.textMid
        ).apply { setPadding(0, ctx.dp(Theme.Sp.xxs), 0, 0) }

        val diasValor = ctx.label("", Theme.Type.bodyStrong, Theme.Color.textHi, true).apply {
            gravity = Gravity.END
        }

        fun diasDeEstudio(millis: Long): Int =
            StudyCalendar.countLeft(System.currentTimeMillis(), millis).studyDays

        val fechaRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            minimumHeight = ctx.dp(44)
            setPadding(0, ctx.dp(Theme.Sp.m), 0, ctx.dp(Theme.Sp.m))
        }
        val fechaTexts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fechaTexts.addView(
            ctx.label("Fecha del examen", Theme.Type.bodyStrong, Theme.Color.textHi, true)
        )
        fechaTexts.addView(fechaValor)
        fechaRow.addView(
            fechaTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = ctx.dp(Theme.Sp.m) }
        )
        fechaRow.addView(AppIcon(ctx, AppIcon.CHEVRON).apply {
            tint = Theme.Color.textLo
            sizeDp = 20
        })
        fechaRow.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = elegida }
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
                elegida = nuevo.timeInMillis
                fechaValor.text = fechaLarga.format(Date(elegida))
                // Los dias de estudio se recalculan con la fecha nueva, en la misma fila.
                diasValor.text = diasDeEstudio(elegida).toString()
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }
        col.addView(fechaRow)
        col.addView(ctx.hairline(0, 0))

        // ---- Fila 2: dias de estudio, de solo lectura --------------------------------------
        diasValor.text = diasDeEstudio(elegida).toString()
        col.addView(
            filaLectura(ctx, "Días de estudio", diasValor)
        )
        col.addView(ctx.hairline(0, 0))

        // ---- Fila 3: items del plan, de solo lectura ---------------------------------------
        col.addView(
            filaLectura(
                ctx, "Ítems del plan",
                ctx.label("${state.totalItems}", Theme.Type.bodyStrong, Theme.Color.textHi, true)
                    .apply { gravity = Gravity.END }
            )
        )

        // Empuja el boton al pie de la hoja.
        col.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        })

        val empezar = ctx.buttonPrimary("Empezar el plan") {
            dismiss()
            onConfirm(elegida)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(56)
            )
        }
        col.addView(empezar)

        col.addView(
            ctx.label(
                "La cuota diaria se fija al empezar y no cambia.",
                Theme.Type.caption, Theme.Color.textLo
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, ctx.dp(Theme.Sp.m), 0, 0)
            }
        )

        return col
    }

    /** Una fila de solo lectura: la etiqueta a la izquierda y el numero a la derecha. */
    private fun filaLectura(ctx: Activity, etiqueta: String, valor: TextView): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.dp(44)
            setPadding(0, ctx.dp(Theme.Sp.m), 0, ctx.dp(Theme.Sp.m))
        }
        row.addView(
            ctx.label(etiqueta, Theme.Type.bodyStrong, Theme.Color.textHi, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(valor)
        return row
    }
}
