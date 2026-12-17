package com.estudio.focus.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.provider.CalendarContract
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

/**
 * Paso 1 del onboarding: los ramos.
 *
 * Firma la que espera [OnboardingHost]: `(Context, OnboardingDraft) -> OnboardingStep`. El paso
 * no conoce AppState ni Store: todo lo que el usuario hace va al borrador y se avisa con
 * `onChange` para que el host encienda su accion primaria. Nada se aplica al plan hasta que se
 * confirma el paso 4.
 *
 * Lo que trae: una fila por ramo con su resumen recalculado, la fila "Agregar ramo", la hoja con
 * nombre, cantidad de clases y minutos por clase, y la importacion desde el calendario como
 * accion secundaria de texto.
 */
object OnboardingCourses {

    fun step(ctx: Context, draft: OnboardingDraft): OnboardingStep {
        var paso: OnboardingStep? = null
        val vista = Vista(ctx, draft) { paso?.onChange?.invoke() }
        paso = OnboardingStep(vista) { draft.hayRamos() }
        // Si el host reenvia el resultado del permiso, la lista se abre sola al aceptar.
        // El host espera Boolean: true solo si este paso se hizo cargo del resultado.
        paso.onPermissionResult = { codigo, resultados ->
            if (codigo == CalendarImport.REQ) {
                vista.alVolverDelPermiso(codigo, resultados)
                true
            } else {
                false
            }
        }
        return paso
    }

    private class Vista(
        ctx: Context,
        private val draft: OnboardingDraft,
        private val onCambio: () -> Unit
    ) : FrameLayout(ctx) {

        private val activity: Activity? = ctx as? Activity
        private val lista: LinearLayout
        private val aviso: TextView
        private val slop: Int = ViewConfiguration.get(ctx).scaledTouchSlop
        private val teclado = TecladoDeHojas(activity)

        init {
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { teclado.restaurar() }
            })
            setBackgroundColor(Theme.Color.ink0)
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

            // El host ya deja 20 dp de margen a los lados: aca no se repite.
            col.addView(context.label("¿Qué ramos tienes?", Theme.Type.title, Theme.Color.textHi, true))
            col.addView(context.label(
                "Agrega cada ramo y cuántas clases tiene.", Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, context.dp(Theme.Sp.xs), 0, 0) })

            val scroll = ScrollView(ctx).apply {
                isVerticalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                ).apply { topMargin = context.dp(Theme.Sp.l) }
            }
            lista = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            scroll.addView(lista, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            col.addView(scroll)

            aviso = context.label("", Theme.Type.caption, Theme.Color.textMid).apply {
                gravity = Gravity.CENTER
                setPadding(0, context.dp(Theme.Sp.s), 0, 0)
            }
            col.addView(aviso)

            // Accion secundaria en texto: nunca un boton y nunca el camino por defecto.
            val importar = context.label(
                "Importar desde el calendario", Theme.Type.bodyStrong, Theme.Color.textMid, true
            ).apply {
                gravity = Gravity.CENTER
                isClickable = true
                setPadding(0, context.dp(Theme.Sp.m), 0, context.dp(Theme.Sp.s))
                setOnClickListener { importarDelCalendario() }
                pressFeedback(0.97f)
            }
            col.addView(importar)

            addView(col, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
            pintar()
        }

        // -------------------------------------------------------------- pintado

        private fun pintar() {
            lista.removeAllViews()
            for (c in draft.courses) lista.addView(filaRamo(c))
            lista.addView(filaAgregar())
            aviso.text = if (draft.courses.isEmpty()) "Agrega al menos un ramo para armar el plan." else ""
        }

        private fun filaRamo(c: DraftCourse): View {
            val host = FrameLayout(context)
            // El "Quitar" que aparece debajo mientras la fila se corre: el gesto se ve, no se
            // adivina. Va uno de cada lado porque la fila se puede correr para los dos lados.
            val quitarDer = etiquetaQuitar(Gravity.END)
            val quitarIzq = etiquetaQuitar(Gravity.START)
            host.addView(quitarDer, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
            host.addView(quitarIzq, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))

            val fila = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(14), 0, context.dp(14))
                // Opaca: al correrse deja ver el "Quitar" de atras y no el texto de encima.
                setBackgroundColor(Theme.Color.ink0)
                isClickable = true
                setOnClickListener { abrirHoja(c) }
            }
            val textos = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            textos.addView(context.label(c.name, Theme.Type.headline, Theme.Color.textHi, true))
            textos.addView(context.label(resumen(c), Theme.Type.body, Theme.Color.textMid).apply {
                setPadding(0, context.dp(Theme.Sp.xxs), 0, 0)
            })
            fila.addView(textos, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            host.addView(fila, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            host.addView(context.hairline(0, 0), FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 1
            ).apply { gravity = Gravity.BOTTOM })
            deslizarParaQuitar(fila, quitarDer, quitarIzq) {
                draft.courses.remove(c)
                pintar()
                onCambio()
            }
            return host
        }

        private fun etiquetaQuitar(lado: Int): TextView =
            context.label("Quitar", Theme.Type.bodyStrong, Theme.Color.danger, true).apply {
                gravity = Gravity.CENTER_VERTICAL or lado
                if (lado == Gravity.END) setPadding(0, 0, context.dp(Theme.Sp.l), 0)
                else setPadding(context.dp(Theme.Sp.l), 0, 0, 0)
                visibility = View.GONE
            }

        private fun filaAgregar(): View {
            val fila = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(18), 0, context.dp(18))
                isClickable = true
                setOnClickListener { abrirHoja(null) }
                pressFeedback(0.98f)
            }
            fila.addView(AppIcon(context, AppIcon.PLUS).apply {
                sizeDp = 24
                tint = Theme.Color.accent
            }, LinearLayout.LayoutParams(context.dp(24), context.dp(24)).apply { marginEnd = context.dp(Theme.Sp.m) })
            fila.addView(context.label("Agregar ramo", Theme.Type.headline, Theme.Color.accent, true))
            return fila
        }

        /** El resumen que se recalcula solo: "20 clases · 30 min cada una". */
        private fun resumen(c: DraftCourse): String =
            if (c.clases == 1) "1 clase · ${c.minutesPerItem} min"
            else "${c.clases} clases · ${c.minutesPerItem} min cada una"

        // -------------------------------------------------------------- la hoja del ramo

        private fun abrirHoja(base: DraftCourse?, nombreInicial: String = "", clasesInicial: Int = -1) {
            val act = activity ?: return
            var nombre = base?.name ?: nombreInicial
            var clases = base?.clases
                ?: (if (clasesInicial > 0) clasesInicial.coerceIn(1, 60) else 20)
            var minutos = base?.minutesPerItem ?: 30

            val host = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(Theme.Sp.xl), 0, context.dp(Theme.Sp.xl), context.dp(Theme.Sp.xl))
            }
            val cuenta = context.label("", Theme.Type.caption, Theme.Color.textMid)
            var cerrar: (() -> Unit)? = null
            val boton = onboardingPrimary(context, if (base == null) "Agregar" else "Guardar") {
                guardarRamo(base, nombre, clases, minutos)
                cerrar?.invoke()
                pintar()
                onCambio()
            }

            fun pintarHoja() {
                cuenta.text = "${clases} clases × ${minutos} min = ${horas(clases * minutos)}"
                onboardingPrimaryState(boton, nombre.trim().length >= 2)
            }

            host.addView(context.label(
                if (base == null) "Nuevo ramo" else "Editar ramo", Theme.Type.title, Theme.Color.textHi, true
            ).apply { setPadding(0, context.dp(Theme.Sp.xs), 0, context.dp(Theme.Sp.l)) })

            host.addView(context.label("Nombre del ramo", Theme.Type.bodyStrong, Theme.Color.textHi, true))
            val campo = EditText(context).apply {
                setText(nombre)
                setSelection(text.length)
                hint = "Ej. Corporate Finance"
                setHintTextColor(Theme.Color.textMid)
                setTextColor(Theme.Color.textHi)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.Type.headline)
                typeface = Fuente.de(context, 400)
                background = outlined(Theme.Color.ink3, Theme.R.inner, 1f, Theme.Color.ink4)
                setPadding(context.dp(14), context.dp(14), context.dp(14), context.dp(14))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                filters = arrayOf(InputFilter.LengthFilter(40))
                isSingleLine = true
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) {
                        nombre = s?.toString().orEmpty()
                        pintarHoja()
                    }
                })
            }
            host.addView(campo, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(Theme.Sp.s) })

            host.addView(context.label("¿Cuántas clases?", Theme.Type.bodyStrong, Theme.Color.textHi, true)
                .apply { setPadding(0, context.dp(Theme.Sp.xl), 0, 0) })
            val paso = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(Theme.Sp.s), 0, 0)
            }
            val numero = context.number(clases.toString(), Theme.Type.numeralM, Theme.Color.textHi)
            numero.gravity = Gravity.CENTER
            val menos = StepperButton(context, true) {
                if (clases > 1) {
                    clases--
                    numero.text = "$clases"
                    pintarHoja()
                }
            }
            val mas = StepperButton(context, false) {
                if (clases < 60) {
                    clases++
                    numero.text = "$clases"
                    pintarHoja()
                }
            }
            paso.addView(menos, LinearLayout.LayoutParams(context.dp(44), context.dp(44)))
            paso.addView(numero, LinearLayout.LayoutParams(0, context.dp(44), 1f))
            paso.addView(mas, LinearLayout.LayoutParams(context.dp(44), context.dp(44)))
            host.addView(paso)

            host.addView(context.label("¿Cuánto te lleva cada clase?", Theme.Type.bodyStrong, Theme.Color.textHi, true)
                .apply { setPadding(0, context.dp(Theme.Sp.xl), 0, 0) })
            val fichas = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, context.dp(Theme.Sp.s), 0, 0)
            }
            val botones = ArrayList<TextView>()
            val opciones = intArrayOf(15, 30, 45, 60)
            for ((i, m) in opciones.withIndex()) {
                val ficha = context.label("$m min", Theme.Type.bodyStrong, Theme.Color.textMid, true).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    setOnClickListener {
                        minutos = m
                        for ((j, b) in botones.withIndex()) pintarFicha(b, opciones[j] == minutos)
                        pintarHoja()
                    }
                }
                pintarFicha(ficha, m == minutos)
                botones.add(ficha)
                val lp = LinearLayout.LayoutParams(0, context.dp(44), 1f)
                if (i > 0) lp.marginStart = context.dp(Theme.Sp.s)
                fichas.addView(ficha, lp)
            }
            host.addView(fichas)

            host.addView(cuenta, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(Theme.Sp.l) })
            host.addView(boton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, context.dp(56)
            ).apply { topMargin = context.dp(Theme.Sp.m) })

            // El camino que se encuentra sin que nadie lo explique. En el onboarding el ramo
            // todavia no tiene marcas, asi que se quita directo y sin confirmacion.
            if (base != null) {
                host.addView(context.label("Quitar ramo", Theme.Type.bodyStrong, Theme.Color.danger, true).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    setPadding(0, context.dp(Theme.Sp.l), 0, 0)
                    setOnClickListener {
                        draft.courses.remove(base)
                        cerrar?.invoke()
                        pintar()
                        onCambio()
                    }
                    pressFeedback(0.97f)
                }, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ))
            }

            pintarHoja()
            cerrar = teclado.abrir(host)
        }

        private fun pintarFicha(f: TextView, elegida: Boolean) {
            f.background = if (elegida) pressable(rounded(Theme.Color.accent, Theme.R.chip))
            else pressable(rounded(Theme.Color.ink3, Theme.R.chip))
            f.setTextColor(if (elegida) Theme.Color.accentInk else Theme.Color.textMid)
        }

        private fun guardarRamo(base: DraftCourse?, nombre: String, clases: Int, minutos: Int) {
            val limpio = nombre.trim()
            if (limpio.length < 2) return
            if (base == null) {
                draft.courses.add(DraftCourse(
                    name = limpio,
                    clases = clases,
                    ayudantias = 0,
                    minutesPerItem = minutos,
                    colorSeed = (draft.courses.maxOfOrNull { it.colorSeed } ?: 0) + 1
                ))
            } else {
                // El ramo se edita en el lugar: el borrador no tiene ids que conservar.
                base.name = limpio
                base.clases = clases
                base.minutesPerItem = minutos
            }
        }

        // -------------------------------------------------------------- calendario

        /**
         * Vuelta del permiso del calendario: si lo concedio se abre la lista de una vez; si no,
         * se dice en una linea y se sigue escribiendo a mano.
         */
        fun alVolverDelPermiso(codigo: Int, resultados: IntArray) {
            if (codigo != CalendarImport.REQ) return
            if (resultados.isNotEmpty() && resultados[0] == PackageManager.PERMISSION_GRANTED) {
                importarDelCalendario()
            } else {
                aviso.text = "Sin permiso del calendario puedes seguir escribiendo los ramos a mano."
            }
        }

        private fun importarDelCalendario() {
            val act = activity ?: return
            if (!CalendarImport.has(act)) {
                CalendarImport.request(act)
                aviso.text = "Sin permiso del calendario puedes seguir escribiendo los ramos a mano."
                return
            }
            val grupos = CalendarImport.recent(act)
            if (grupos.isEmpty()) {
                aviso.text = "No hay eventos en las últimas cuatro semanas."
                return
            }
            aviso.text = ""

            val host = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(Theme.Sp.xl), 0, context.dp(Theme.Sp.xl), context.dp(Theme.Sp.xl))
            }
            host.addView(context.label("Desde el calendario", Theme.Type.title, Theme.Color.textHi, true)
                .apply { setPadding(0, context.dp(Theme.Sp.xs), 0, context.dp(Theme.Sp.xs)) })
            host.addView(context.label(
                "Toca uno para agregarlo con su nombre ya puesto.",
                Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, 0, 0, context.dp(Theme.Sp.m)) })

            val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
            scroll.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, context.dp(320)
            )
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            scroll.addView(col)
            host.addView(scroll)

            var cerrar: (() -> Unit)? = null
            for (g in grupos) {
                val fila = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, context.dp(12), 0, context.dp(12))
                    isClickable = true
                    setOnClickListener {
                        cerrar?.invoke()
                        abrirHoja(null, g.titulo, g.veces)
                    }
                    pressFeedback(0.98f)
                }
                val t = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                t.addView(context.label(g.titulo, Theme.Type.headline, Theme.Color.textHi, true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                t.addView(context.label(
                    if (g.veces == 1) "1 vez en el mes" else "${g.veces} veces en el mes",
                    Theme.Type.caption, Theme.Color.textMid
                ))
                fila.addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                fila.addView(AppIcon(context, AppIcon.PLUS).apply {
                    sizeDp = 24
                    tint = Theme.Color.textMid
                }, LinearLayout.LayoutParams(context.dp(24), context.dp(24)))
                col.addView(fila)
                col.addView(context.hairline(0, 0))
            }
            cerrar = teclado.abrir(host)
        }

        // -------------------------------------------------------------- gesto de quitar

        /**
         * Deslizar la fila hacia un lado la quita: es el atajo, no el camino principal (ese es
         * "Quitar ramo" en la hoja). En el onboarding no hay marcas en ninguna parte, asi que
         * quitar es directo y sin confirmacion. Umbral: el 35% del ancho de la fila.
         */
        private fun deslizarParaQuitar(fila: View, der: View, izq: View, quitar: () -> Unit) {
            var x0 = 0f
            var y0 = 0f
            var arrastrando = false
            fila.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        x0 = ev.rawX
                        y0 = ev.rawY
                        arrastrando = false
                        false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - x0
                        val dy = ev.rawY - y0
                        if (!arrastrando && abs(dx) > slop && abs(dx) > abs(dy)) {
                            arrastrando = true
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        if (arrastrando) {
                            v.translationX = dx
                            der.visibility = if (dx < 0) View.VISIBLE else View.GONE
                            izq.visibility = if (dx > 0) View.VISIBLE else View.GONE
                            true
                        } else false
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (!arrastrando) {
                            false
                        } else {
                            if (abs(v.translationX) > v.width * 0.35f) {
                                val fuera = if (v.translationX > 0) v.width.toFloat() else -v.width.toFloat()
                                v.animate().translationX(fuera).alpha(0f)
                                    .setDuration(Theme.Motion.dur(context, Theme.Motion.fast))
                                    .withEndAction { quitar() }.start()
                            } else {
                                v.animate().translationX(0f)
                                    .setDuration(Theme.Motion.dur(context, Theme.Motion.base))
                                    .setInterpolator(Theme.Motion.standard())
                                    .withEndAction {
                                        der.visibility = View.GONE
                                        izq.visibility = View.GONE
                                    }.start()
                            }
                            true
                        }
                    }
                    else -> false
                }
            }
        }

        /** "10 h" cuando son horas justas, "11 h 15 min" cuando no. */
        private fun horas(minutos: Int): String {
            val h = minutos / 60
            val m = minutos % 60
            return when {
                h == 0 -> "$m min"
                m == 0 -> "$h h"
                else -> "$h h $m min"
            }
        }
    }
}

// ====================================================================== piezas compartidas

/**
 * Accion primaria de las hojas del onboarding: 56 dp, radio de boton, acento cuando esta
 * disponible y ink-3 cuando falta el dato. La accion primaria de cada paso la dibuja el host.
 */
internal fun onboardingPrimary(context: Context, texto: String, accion: () -> Unit): TextView =
    context.label(texto, Theme.Type.headline, Theme.Color.accentInk, true).apply {
        gravity = Gravity.CENTER
        isClickable = true
        setOnClickListener { accion() }
        pressFeedback(0.97f)
        onboardingPrimaryState(this, true)
    }

internal fun onboardingPrimaryState(boton: TextView, disponible: Boolean) {
    boton.background = pressable(rounded(
        if (disponible) Theme.Color.accent else Theme.Color.ink3, Theme.R.button
    ))
    boton.setTextColor(if (disponible) Theme.Color.accentInk else Theme.Color.textMid)
    boton.isClickable = disponible
    boton.isEnabled = disponible
}

/** Menos y mas del contador de clases, dibujados con el mismo trazo del juego de iconos. */
internal class StepperButton(
    context: Context,
    private val menos: Boolean,
    accion: () -> Unit
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.fpx(1.75f)
        color = Theme.Color.textHi
    }

    init {
        background = pressable(rounded(Theme.Color.ink3, Theme.R.chip))
        isClickable = true
        setOnClickListener { accion() }
        pressFeedback(0.94f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = width * 0.18f
        canvas.drawLine(cx - r, cy, cx + r, cy, paint)
        if (!menos) canvas.drawLine(cx, cy - r, cx, cy + r, paint)
    }
}

/**
 * Abre las hojas del onboarding con el host compartido de la app ([SheetHost], el mismo de
 * Ajustes) y se ocupa del teclado: mientras hay una hoja abierta la ventana se encoge con el
 * teclado en vez de correrse, asi el boton de la hoja nunca queda debajo (N1).
 *
 * El modo de la ventana vuelve al que estaba cuando el paso se va de pantalla, para no dejarlo
 * cambiado en el resto de la app.
 */
internal class TecladoDeHojas(private val activity: Activity?) {

    private var original = -1

    @Suppress("DEPRECATION") // sin AndroidX no hay reemplazo directo de ADJUST_RESIZE
    fun abrir(content: View): () -> Unit {
        val act = activity ?: return {}
        if (original < 0) original = act.window.attributes.softInputMode
        act.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val cerrar = SheetHost.show(act, content)
        return { cerrar() }
    }

    fun restaurar() {
        val act = activity ?: return
        if (original >= 0) {
            act.window.setSoftInputMode(original)
            original = -1
        }
    }
}

/** Lee el calendario del telefono. Solo lectura: la app nunca escribe en el. */
internal object CalendarImport {

    const val REQ = 4711

    class Grupo(val titulo: String, val veces: Int)

    fun has(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun request(activity: Activity) {
        activity.requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), REQ)
    }

    /** Eventos de las ultimas cuatro semanas, agrupados por titulo y ordenados por frecuencia. */
    fun recent(ctx: Context, semanas: Int = 4): List<Grupo> {
        if (!has(ctx)) return emptyList()
        val fin = System.currentTimeMillis()
        val inicio = fin - semanas * 7L * 86_400_000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(inicio.toString())
            .appendPath(fin.toString())
            .build()
        val cuenta = LinkedHashMap<String, Int>()
        try {
            ctx.contentResolver.query(
                uri, arrayOf(CalendarContract.Instances.TITLE), null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val t = c.getString(0)?.trim().orEmpty()
                    if (t.isNotEmpty()) cuenta[t] = (cuenta[t] ?: 0) + 1
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        return cuenta.entries
            .sortedByDescending { it.value }
            .map { Grupo(it.key, it.value) }
    }
}
