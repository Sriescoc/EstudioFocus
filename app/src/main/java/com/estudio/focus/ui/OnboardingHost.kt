package com.estudio.focus.ui

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Catalog

/**
 * El onboarding de cuatro pasos (seccion 3 de "El salto grande, parte 1").
 *
 * Este archivo tiene tres cosas:
 *  1. El modelo del borrador ([OnboardingDraft]): lo unico que se va juntando entre los pasos.
 *     Los cuatro pasos leen y escriben aca, y cada vez que se vuelve a un paso su vista se arma
 *     de nuevo desde el borrador.
 *  2. La condicion de la seccion 1, en una sola funcion: [estaConfigurado] / [mustShow].
 *  3. El host: el contador "1 de 4", la flecha de volver, la accion primaria al pie y el cambio
 *     de paso. Los pasos 1 y 2 llegan como funciones y no se tocan desde aca.
 *
 * El host no aplica nada al estado de la app: al confirmar entrega un [OnboardingResult] con los
 * numeros ya calculados y quien llama decide que guardar (planStart, planConfigured, cuota).
 */

/** Un ramo mientras se esta armando el plan: todavia no tiene id ni marcas. */
class DraftCourse(
    var name: String = "",
    var clases: Int = 0,
    var ayudantias: Int = 0,
    /** Cuanto le lleva estudiar una clase. Es lo que el usuario elige en el paso 1. */
    var minutesPerItem: Int = 30,
    /** De donde sale el degradado del monograma, para que dos ramos no salgan iguales. */
    var colorSeed: Int = 0
) {
    val items: Int get() = clases + ayudantias
    val minutos: Int get() = items * minutesPerItem
}

/** Un tramo del dia, en minutos desde medianoche. */
class DraftSpan(var desdeMin: Int, var hastaMin: Int) {
    val minutos: Int get() = (hastaMin - desdeMin).coerceAtLeast(0)
}

/**
 * Lo que el onboarding va juntando entre los cuatro pasos.
 * Dia 0 es domingo, igual que en el JSON de `availability` del spec.
 */
class OnboardingDraft(
    val courses: MutableList<DraftCourse> = mutableListOf(),
    val availability: MutableMap<Int, MutableList<DraftSpan>> = LinkedHashMap(),
    var examMillis: Long = Catalog.defaultExamMillis()
) {
    /** El minimo del paso 1: al menos un ramo con items. */
    fun hayRamos(): Boolean = courses.any { it.items > 0 }

    /** El minimo del paso 2: al menos un tramo en algun dia. */
    fun hayTramos(): Boolean = availability.values.any { it.isNotEmpty() }
}

/**
 * Un paso ya armado: su vista y si cumple el minimo para poder avanzar.
 * [onChange] es opcional: el paso lo puede llamar cuando algo cambie la validez. El host no
 * depende de eso: igual vuelve a mirar la validez sola, varias veces por segundo mientras el
 * onboarding esta abierto, y en cada toque dentro del paso.
 */
class OnboardingStep(
    val view: View,
    val canAdvance: () -> Boolean = { true }
) {
    var onChange: (() -> Unit)? = null

    /**
     * Opcional: si el paso pidio un permiso (el del calendario, en el paso 1), aca llega el
     * resultado. Devuelve true si el paso lo uso. El paso lo setea al construirse:
     *
     *     val paso = OnboardingStep(vista) { draft.hayRamos() }
     *     paso.onPermissionResult = { codigo, resultados -> abrirLaListaSiConcedio(codigo, resultados) }
     */
    var onPermissionResult: ((Int, IntArray) -> Boolean)? = null
}

/** Los numeros del plan, calculados una sola vez a partir del borrador (seccion 4). */
class OnboardingResult(
    val courses: List<DraftCourse>,
    val availability: Map<Int, List<DraftSpan>>,
    val examMillis: Long,
    val diasDeEstudio: Int,
    val totalItems: Int,
    val minutosPorDia: Int,
    val itemsPorDia: Int,
    /** Una linea por caso raro que haya que decir en el resumen. Vacio si no hay nada. */
    val avisos: List<String>
)

object OnboardingHost {

    const val PASOS = 4

    /** Cada cuanto el host vuelve a mirar si la accion primaria se enciende. */
    private const val LATIDO_MS = 300L

    /** Lo que hay que hacer si llega el boton de atras del telefono. Ver [handleBack]. */
    private var atrasActivo: (() -> Boolean)? = null

    /** El ultimo paso 1 armado: es el unico que pide permisos, y es a quien se le reenvian. */
    private var pasoRamos: OnboardingStep? = null

    /**
     * La condicion de la seccion 1, sin preguntarle nada a nadie: si da verdadero, la app ya esta
     * configurada y el onboarding no se muestra nunca (es el caso de su telefono).
     * Se mira el total de items marcados y no el mapa de marcas por dia, para que una entrada en
     * cero no cuente como dato.
     */
    fun estaConfigurado(state: AppState): Boolean =
        state.planConfigured ||
            state.planStartMillis > 0L ||
            state.totalHechos > 0 ||
            state.marksByDay.values.any { it > 0 }

    fun mustShow(state: AppState): Boolean = !estaConfigurado(state)

    /**
     * El boton de atras del telefono. Devuelve true si el onboarding lo uso (volvio un paso) y
     * false si no hay onboarding abierto o si ya esta en el paso 1, para que la app lo trate como
     * siempre (salir).
     *
     * MainActivity lo engancha asi:
     *     override fun onBackPressed() {
     *         if (!OnboardingHost.handleBack()) super.onBackPressed()
     *     }
     */
    fun handleBack(): Boolean = atrasActivo?.invoke() ?: false

    /**
     * El resultado de un permiso pedido desde un paso del onboarding. Devuelve true si algun
     * paso lo uso (y entonces no hay que hacer nada mas) y false si no habia ningun paso
     * esperando ese permiso.
     *
     * MainActivity lo engancha asi, y con esto la importacion del calendario abre sola cuando la
     * persona acepta, sin tener que tocar el boton dos veces:
     *
     *     override fun onRequestPermissionsResult(codigo: Int, permisos: Array<String>, resultados: IntArray) {
     *         if (!OnboardingHost.onRequestPermissionsResult(codigo, resultados)) {
     *             super.onRequestPermissionsResult(codigo, permisos, resultados)
     *         }
     *     }
     */
    fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray): Boolean {
        val paso = pasoRamos ?: return false
        val atender = paso.onPermissionResult ?: return false
        return atender(requestCode, grantResults)
    }

    /**
     * Abre el onboarding a pantalla completa sobre la ventana de la actividad.
     *
     * [courses] y [schedule] son los pasos 1 y 2, que llegan de otro archivo: el host no sabe
     * como estan hechos, solo los llama y les pasa el borrador.
     * [onConfirm] recibe los numeros del plan cuando se toca "Empezar el plan".
     */
    fun show(
        activity: Activity,
        courses: (Context, OnboardingDraft) -> OnboardingStep,
        schedule: (Context, OnboardingDraft) -> OnboardingStep,
        onConfirm: (OnboardingResult) -> Unit
    ) {
        val ctx = activity
        val draft = OnboardingDraft()

        val host = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.Color.ink0)
            setPadding(
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.l),
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.xxl)
            )
        }

        // ---- Arriba: volver y el contador de cuatro -----------------------------------------
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = FrameLayout(ctx).apply {
            isClickable = true
            visibility = View.INVISIBLE
            pressFeedback(0.92f)
        }
        back.addView(AppIcon(ctx, AppIcon.BACK).apply {
            tint = Theme.textDim
            layoutParams = FrameLayout.LayoutParams(ctx.dp(20), ctx.dp(20)).apply {
                gravity = Gravity.CENTER
            }
        })
        header.addView(back, LinearLayout.LayoutParams(ctx.dp(44), ctx.dp(44)))
        val contador = ctx.label("1 de $PASOS", Theme.Type.label, Theme.Color.textLo, true, 0.06f)
            .apply { gravity = Gravity.END }
        header.addView(
            contador,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        host.addView(header)

        // ---- El paso, que ocupa lo que sobra ------------------------------------------------
        val content = FrameLayout(ctx)
        host.addView(
            content,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { topMargin = ctx.dp(Theme.Sp.m) }
        )

        // ---- La accion primaria, al pie -----------------------------------------------------
        val primary: TextView = ctx.buttonPrimary("Continuar") {}
        primary.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(56)
        ).apply { topMargin = ctx.dp(Theme.Sp.l) }
        host.addView(primary)

        var paso = 0
        var actual: OnboardingStep? = null
        var cerrada = false
        var habilitado: Boolean? = null

        fun refrescarBoton() {
            val puede = actual?.canAdvance?.invoke() ?: false
            // Solo se toca el boton cuando cambia: el latido lo consulta tres veces por segundo.
            if (habilitado == puede) return
            habilitado = puede
            primary.isEnabled = puede
            primary.isClickable = puede
            // El apagado se pinta, no se transparenta: con alfa 0,35 en la vista la etiqueta no
            // pasa de 1,33:1 contra el relleno. Asi el relleno queda igual de apagado y la
            // palabra se lee (3,2:1 con text-mid).
            primary.alpha = 1f
            if (puede) {
                primary.background = pressable(rounded(Theme.accent, Theme.R.button))
                primary.setTextColor(Theme.Color.accentInk)
            } else {
                primary.background = rounded(Theme.Color.accentDim, Theme.R.button)
                primary.setTextColor(Theme.textDim)
            }
        }

        fun pintar() {
            content.removeAllViews()
            habilitado = null
            val nuevo = when (paso) {
                0 -> courses(ctx, draft)
                1 -> schedule(ctx, draft)
                2 -> OnboardingExam.step(ctx, draft)
                else -> OnboardingSummary.step(ctx, draft)
            }
            nuevo.onChange = { refrescarBoton() }
            if (paso == 0) pasoRamos = nuevo
            actual = nuevo
            content.addView(
                nuevo.view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            nuevo.view.enterScreen()
            contador.text = "${paso + 1} de $PASOS"
            back.visibility = if (paso == 0) View.INVISIBLE else View.VISIBLE
            primary.text = if (paso == PASOS - 1) "Empezar el plan" else "Continuar"
            refrescarBoton()
        }

        // El host revalida solo, sin depender de que el paso avise: en cada toque dentro del
        // paso y en un latido corto mientras el onboarding esta abierto. Asi la accion se
        // enciende en cuanto el borrador cambia, aunque el cambio venga de una hoja o de un
        // dialogo que no pasa por aca.
        content.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) refrescarBoton()
            false
        }
        val handler = Handler(Looper.getMainLooper())
        val latido = object : Runnable {
            override fun run() {
                if (cerrada) return
                refrescarBoton()
                handler.postDelayed(this, LATIDO_MS)
            }
        }

        fun volver(): Boolean {
            if (paso > 0) {
                paso--
                pintar()
                return true
            }
            return false
        }

        fun cerrarTodo() {
            if (cerrada) return
            cerrada = true
            atrasActivo = null
            pasoRamos = null
            handler.removeCallbacksAndMessages(null)
            host.animate().alpha(0f)
                .setDuration(Theme.Motion.dur(ctx, Theme.Motion.enter))
                .withEndAction { (host.parent as? ViewGroup)?.removeView(host) }
                .start()
        }

        primary.setOnClickListener {
            if (paso == PASOS - 1) {
                if (actual?.canAdvance?.invoke() != true) return@setOnClickListener
                val resultado = OnboardingSummary.resultado(draft)
                cerrarTodo()
                onConfirm(resultado)
            } else if (actual?.canAdvance?.invoke() == true) {
                paso++
                pintar()
            }
        }

        back.setOnClickListener { volver() }

        pintar()

        val parent = activity.findViewById<ViewGroup>(android.R.id.content)
        if (parent == null) return
        parent.addView(
            host,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        host.alpha = 0f
        host.animate().alpha(1f)
            .setDuration(Theme.Motion.dur(ctx, Theme.Motion.enter)).start()

        atrasActivo = { volver() }
        handler.postDelayed(latido, LATIDO_MS)
    }
}
