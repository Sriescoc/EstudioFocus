package com.estudio.focus.ui

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.estudio.focus.R

/**
 * Paso 2 del onboarding: el horario disponible.
 *
 * Firma la que espera [OnboardingHost]: `(Context, OnboardingDraft) -> OnboardingStep`. Todo lo
 * que el usuario elige va al borrador, en `draft.availability` (dia 0 = domingo), y se avisa con
 * `onChange` para que el host encienda su accion primaria. Nada se aplica al plan hasta que se
 * confirma el paso 4.
 *
 * Lo que trae: siete filas de lunes a domingo con los tramos como fichas de tiempo, tres atajos
 * que llenan los dias de semana, y una hoja por dia con "Desde" y "Hasta".
 */
object OnboardingSchedule {

    /** El minimo de un tramo: por debajo de esto no hay bloque posible. */
    const val MINIMO_TRAMO = 30

    fun step(ctx: Context, draft: OnboardingDraft): OnboardingStep {
        var paso: OnboardingStep? = null
        val vista = Vista(ctx, draft) { paso?.onChange?.invoke() }
        paso = OnboardingStep(vista) { draft.hayTramos() }
        return paso
    }

    private class Vista(
        ctx: Context,
        private val draft: OnboardingDraft,
        private val onCambio: () -> Unit
    ) : FrameLayout(ctx) {

        private val activity: Activity? = ctx as? Activity
        private val filas: LinearLayout
        private val aviso: TextView

        /** Lunes a domingo: el orden en que se leen, aunque el domingo sea el dia 0 del modelo. */
        private val orden = intArrayOf(1, 2, 3, 4, 5, 6, 0)
        private val teclado = TecladoDeHojas(activity)

        init {
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { teclado.restaurar() }
            })
            setBackgroundColor(Theme.Color.ink0)
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

            // El host ya deja 20 dp de margen a los lados: aca no se repite.
            col.addView(context.label("¿Cuándo puedes estudiar?", Theme.Type.title, Theme.Color.textHi, true))
            col.addView(context.label(
                "Con esto la app arma los bloques sola.", Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, context.dp(Theme.Sp.xs), 0, 0) })

            col.addView(atajos(), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(Theme.Sp.l) })

            // Lo que hace el atajo, dicho antes de que lo toque (ruling 4).
            col.addView(context.label(
                "Se aplican de lunes a viernes y reemplazan lo que ya tengas. El domingo no se toca.",
                Theme.Type.caption, Theme.Color.textMid
            ).apply { setPadding(0, context.dp(Theme.Sp.s), 0, 0) })

            val scroll = ScrollView(ctx).apply {
                isVerticalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                ).apply { topMargin = context.dp(Theme.Sp.m) }
            }
            filas = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            scroll.addView(filas, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            col.addView(scroll)

            aviso = context.label("", Theme.Type.caption, Theme.Color.textMid).apply {
                gravity = Gravity.CENTER
                setPadding(0, context.dp(Theme.Sp.s), 0, 0)
            }
            col.addView(aviso)

            addView(col, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
            pintar()
        }

        /** Los tres atajos: llenan los dias de semana de una vez y despues se corrigen dia por dia. */
        private fun atajos(): View {
            val fila = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            val nombres = arrayOf("Mañana", "Tarde", "Noche")
            val inicios = intArrayOf(9 * 60, 15 * 60, 20 * 60)
            val fines = intArrayOf(13 * 60, 19 * 60, 23 * 60)
            for (i in nombres.indices) {
                val ficha = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = pressable(rounded(Theme.Color.ink3, Theme.R.inner))
                    isClickable = true
                    setPadding(context.dp(Theme.Sp.s), context.dp(10), context.dp(Theme.Sp.s), context.dp(10))
                    setOnClickListener { aplicarAtajo(inicios[i], fines[i]) }
                    pressFeedback(0.96f)
                }
                ficha.addView(context.label(nombres[i], Theme.Type.label, Theme.Color.textHi, true))
                ficha.addView(context.label(
                    "${horaTexto(inicios[i])} a ${horaTexto(fines[i])}",
                    Theme.Type.caption, Theme.Color.textMid
                ).apply { setPadding(0, context.dp(Theme.Sp.xxs), 0, 0) })
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (i > 0) lp.marginStart = context.dp(Theme.Sp.s)
                fila.addView(ficha, lp)
            }
            return fila
        }

        // -------------------------------------------------------------- pintado

        private fun pintar() {
            filas.removeAllViews()
            for (clave in orden) filas.addView(filaDia(clave))
            // Solo con dos dias: con uno el numero ya lo dice y no hay nada que avisar.
            val conTramos = orden.count { tramosDe(it, crear = false).isNotEmpty() }
            aviso.text = if (conTramos == 2) {
                "Con pocos días de estudio la cuota diaria es alta."
            } else ""
        }

        private fun filaDia(clave: Int): View {
            val host = FrameLayout(context)
            val fila = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(18), 0, context.dp(18))
                isClickable = true
                setOnClickListener { abrirDia(clave) }
                pressFeedback(0.99f)
            }
            fila.addView(context.label(nombreDia(clave), Theme.Type.headline, Theme.Color.textHi, true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val tramos = tramosDe(clave, crear = false)
            if (tramos.isEmpty()) {
                // Sin tramos el dia no es dia de estudio: se dice con la palabra, no con un hueco.
                fila.addView(context.label("Libre", Theme.Type.body, Theme.Color.textMid))
            } else {
                val fichas = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for ((i, t) in tramos.withIndex()) {
                    val ficha = context.label(
                        "${horaTexto(t.desdeMin)}–${horaTexto(t.hastaMin)}",
                        Theme.Type.label, Theme.Color.textHi, true
                    ).apply {
                        gravity = Gravity.CENTER
                        background = rounded(Theme.Color.ink3, Theme.R.chip)
                        setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
                    }
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    if (i > 0) lp.marginStart = context.dp(6)
                    fichas.addView(ficha, lp)
                }
                fila.addView(fichas)
            }
            host.addView(fila, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            host.addView(context.hairline(0, 0), FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 1
            ).apply { gravity = Gravity.BOTTOM })
            return host
        }

        // -------------------------------------------------------------- la hoja del dia

        private fun abrirDia(clave: Int) {
            val act = activity ?: return
            val host = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(Theme.Sp.xl), 0, context.dp(Theme.Sp.xl), context.dp(Theme.Sp.xl))
            }
            val tramos = tramosDe(clave, crear = true)
            var linea = ""
            var cerrar: (() -> Unit)? = null

            fun pintarHoja() {
                host.removeAllViews()
                host.addView(context.label(nombreDia(clave), Theme.Type.title, Theme.Color.textHi, true)
                    .apply { setPadding(0, context.dp(Theme.Sp.xs), 0, context.dp(Theme.Sp.m)) })

                for ((i, t) in tramos.withIndex()) {
                    val fila = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, 0, 0, context.dp(Theme.Sp.s))
                    }
                    fila.addView(reloj("Desde ${horaTexto(t.desdeMin)}") {
                        elegirHora(t.desdeMin) { nuevo ->
                            t.desdeMin = nuevo
                            linea = normalizarTramos(tramos).orEmpty()
                            pintar()
                            pintarHoja()
                        }
                    }, LinearLayout.LayoutParams(0, context.dp(52), 1f))
                    fila.addView(reloj("Hasta ${horaTexto(t.hastaMin)}") {
                        elegirHora(t.hastaMin) { nuevo ->
                            t.hastaMin = nuevo
                            linea = normalizarTramos(tramos).orEmpty()
                            pintar()
                            pintarHoja()
                        }
                    }, LinearLayout.LayoutParams(0, context.dp(52), 1f).apply {
                        marginStart = context.dp(Theme.Sp.s)
                    })
                    host.addView(fila)
                    if (i > 0) {
                        host.addView(accionTexto("Quitar este tramo") {
                            tramos.removeAt(i)
                            guardar()
                            pintar()
                            pintarHoja()
                        })
                    }
                }

                if (tramos.size < 2) {
                    host.addView(accionTexto("Agregar otro tramo") {
                        val inicio = if (tramos.isEmpty()) 9 * 60 else 15 * 60
                        tramos.add(DraftSpan(inicio, (inicio + 240).coerceAtMost(23 * 60 + 59)))
                        linea = normalizarTramos(tramos).orEmpty()
                        pintar()
                        pintarHoja()
                    })
                }
                if (tramos.isNotEmpty()) {
                    host.addView(accionTexto("Dejar el día libre") {
                        tramos.clear()
                        linea = ""
                        guardar()
                        pintar()
                        pintarHoja()
                    })
                }

                if (linea.isNotEmpty()) {
                    host.addView(context.label(linea, Theme.Type.caption, Theme.Color.textMid).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, context.dp(Theme.Sp.s), 0, 0)
                    })
                }

                host.addView(onboardingPrimary(context, "Listo") { cerrar?.invoke() },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, context.dp(56)
                    ).apply { topMargin = context.dp(Theme.Sp.l) })
            }

            pintarHoja()
            cerrar = teclado.abrir(host)
        }

        private fun elegirHora(actual: Int, alElegir: (Int) -> Unit) {
            val act = activity ?: return
            // El selector del sistema, con el tema de la app (N2).
            TimePickerDialog(
                act,
                R.style.Theme_EstudioFocus,
                { _, h, m -> alElegir(h * 60 + m) },
                actual / 60,
                actual % 60,
                DateFormat.is24HourFormat(act)
            ).show()
        }

        private fun reloj(texto: String, accion: () -> Unit): TextView =
            context.label(texto, Theme.Type.bodyStrong, Theme.Color.textHi, true).apply {
                gravity = Gravity.CENTER
                background = pressable(rounded(Theme.Color.ink3, Theme.R.inner))
                isClickable = true
                setOnClickListener { accion() }
                pressFeedback(0.97f)
            }

        private fun accionTexto(texto: String, accion: () -> Unit): TextView =
            context.label(texto, Theme.Type.bodyStrong, Theme.Color.textMid, true).apply {
                gravity = Gravity.CENTER
                isClickable = true
                setPadding(0, context.dp(Theme.Sp.m), 0, context.dp(Theme.Sp.m))
                setOnClickListener { accion() }
                pressFeedback(0.97f)
            }

        // -------------------------------------------------------------- estado

        private fun tramosDe(clave: Int, crear: Boolean): MutableList<DraftSpan> {
            val existente = draft.availability[clave]
            if (existente != null) return existente
            val nueva = mutableListOf<DraftSpan>()
            if (crear) draft.availability[clave] = nueva
            return nueva
        }

        /** Un atajo llena los cinco dias de semana con un tramo. Domingo no se toca. */
        private fun aplicarAtajo(inicio: Int, fin: Int) {
            for (clave in 1..5) {
                val tramos = tramosDe(clave, crear = true)
                tramos.clear()
                tramos.add(DraftSpan(inicio, fin))
            }
            guardar()
            pintar()
        }

        private fun guardar() {
            onCambio()
        }

        private fun nombreDia(clave: Int): String = when (clave) {
            1 -> "Lunes"
            2 -> "Martes"
            3 -> "Miércoles"
            4 -> "Jueves"
            5 -> "Viernes"
            6 -> "Sábado"
            else -> "Domingo"
        }
    }
}

/**
 * Deja el dia con tramos validos y sin superposiciones (ruling 5 de la revision del disenador):
 *  - si "Hasta" es menor o igual que "Desde", pasa a "Desde" + 1 h, con tope en 23:59;
 *  - los tramos se ordenan por hora de inicio;
 *  - con dos tramos, el "Hasta" del primero se recorta al "Desde" del segundo;
 *  - si al recortar el primero queda con menos de 30 minutos, se borra y se avisa.
 *
 * Devuelve el aviso que hay que mostrar, o null si no hubo nada que decir.
 * Es una funcion de archivo y no un metodo del paso para poder probarla fuera de Android.
 */
internal fun normalizarTramos(tramos: MutableList<DraftSpan>): String? {
    for (t in tramos) {
        if (t.hastaMin <= t.desdeMin) {
            t.hastaMin = (t.desdeMin + 60).coerceAtMost(23 * 60 + 59)
        }
    }
    tramos.sortBy { it.desdeMin }
    if (tramos.size == 2) {
        val primero = tramos[0]
        val segundo = tramos[1]
        if (segundo.desdeMin < primero.hastaMin) {
            primero.hastaMin = segundo.desdeMin
            if (primero.hastaMin - primero.desdeMin < OnboardingSchedule.MINIMO_TRAMO) {
                tramos.removeAt(0)
                return "El primer tramo no entraba."
            }
        }
    }
    return null
}

/** "09:00" a partir de los minutos desde medianoche. */
internal fun horaTexto(minutos: Int): String =
    String.format(java.util.Locale.US, "%02d:%02d", minutos / 60, minutos % 60)
