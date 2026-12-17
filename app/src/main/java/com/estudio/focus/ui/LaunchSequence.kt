package com.estudio.focus.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.estudio.focus.data.Store
import com.estudio.focus.logic.PaceCalculator
import com.estudio.focus.logic.Phase
import com.estudio.focus.logic.Schedule
import com.estudio.focus.model.AppState
import org.json.JSONObject
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Secuencia de arranque (P3, seccion 6 de la especificacion).
 *
 * Una sola vista dibujada con Canvas sobre una capa de hardware, movida por un unico
 * ValueAnimator de 1180 ms (tope duro 1300). Sin video, sin cadena de postDelayed y sin
 * asignar nada dentro de onDraw: las Paint, el Path y el RectF se crean una vez.
 *
 * Cuando corre:
 *  - solo en arranque en frio desde el lanzador (intent MAIN/LAUNCHER y sin banderas de
 *    "traer al frente"), y nunca dos veces en el mismo proceso;
 *  - como mucho una vez cada cinco minutos; la marca va en las mismas preferencias de Store
 *    pero con su propia clave, asi que el JSON del estado no cambia;
 *  - nunca cuando BlockerService trae la app adelante: esa entrada llega por onNewIntent y,
 *    si la actividad se recrea, el intent trae REORDER_TO_FRONT (las dos quedan fuera);
 *  - nunca con las animaciones del sistema apagadas.
 *
 * Integracion: una linea al final de MainActivity.onCreate. Ver la nota de integracion.
 */
object LaunchSequence {

    // ------------------------------------------------------------------ tiempos (ms)
    // Tiempos de la especificacion de v68: 1700 ms con un tramo quieto de 200 ms entre 1300 y
    // 1500. Ese tramo es el que hace que la animacion se alcance a leer.
    private const val T_MARK_IN = 160          // el sello aparece 0 -> 1, escala 0.94 -> 1
    private const val T_ARC_END = 900          // el arco cierra el circulo
    private const val T_WORD_END = 780         // el nombre termina de entrar
    private const val T_LINE_IN = 900
    private const val T_LINE_END = 1200
    private const val T_COUNT_IN = 900         // la cifra del centro cuenta desde cero
    private const val T_COUNT_END = 1300
    private const val T_FADE_IN = 1500         // el sello se va, la app aparece
    private const val T_FADE_END = 1700
    private const val DURATION = 1700          // tope duro de la especificacion: 1900

    /**
     * Marca en la que suena el archivo: 160 ms, el cuadro en que la marca esta completa y el arco
     * empieza a cerrar. A 120 caia con la marca al 75%, antes de que se terminara de dibujar.
     */
    const val SOUND_AT_MS = 160

    // ------------------------------------------------------------------ medidas (dp)
    private const val MARK_RADIUS_DP = 48f
    private const val STROKE_START_DP = 6f
    private const val STROKE_END_DP = 4f
    private const val DOT_RADIUS_DP = 11f      // 22 dp de diametro: la marca del dock escalada
    private const val WORD_SIZE_SP = 16f       // Type.headline
    private const val WORD_TRACKING = 0.08f    // +8%
    private const val LINE_WIDTH_DP = 120f
    private const val GAP_WORD_DP = 12f        // aire entre el anillo y el nombre
    private const val GAP_LINE_DP = 10f
    private const val COUNT_SIZE_SP = 44f      // Type.numeralXl
    private const val GROUP_LIFT_DP = 12f      // el grupo sube un poco sobre el centro

    // ------------------------------------------------------------------ control
    private const val KEY_LAST = "launch_last_at"
    private const val MIN_GAP_MS = 5L * 60L * 1000L

    /** Ya se mostro en este proceso: una actividad recreada no la vuelve a mostrar. */
    @Volatile
    private var ranInProcess = false

    /** True mientras la secuencia esta en pantalla. La puede leer quien pause el video. */
    @Volatile
    var running = false
        private set

    /**
     * Opcional: aviso cuando la secuencia termina o se cancela. Sirve para retomar lo que
     * se pauso debajo (por ejemplo el video del personaje). No hace falta para que funcione.
     */
    var onEnd: (() -> Unit)? = null

    /** Momento en que la portada se puso en pantalla: para medirla por dentro, no por el video. */
    private var t0 = 0L
    private var n = 0
    private var current: LaunchView? = null
    private var app: Application? = null
    private var lifecycle: Application.ActivityLifecycleCallbacks? = null

    /**
     * Punto de entrada. Devuelve true si la secuencia arranco.
     *
     * Se le pasa el estado que la actividad ya cargo: en un arranque en frio Store.load() ya
     * corrio en onCreate y no vale la pena leer y parsear las preferencias dos veces.
     */
    fun showIfDue(activity: Activity, state: AppState): Boolean {
        if (!isDue(activity)) return false
        return force(activity, state)
    }

    /**
     * Arranca la secuencia sin mirar si toca. Solo la usa la grabacion del movimiento, que
     * necesita ver el arranque completo aunque se haya mostrado hace un minuto.
     */
    fun force(activity: Activity, state: AppState): Boolean {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        if (root.childCount == 0) return false

        ranInProcess = true
        markShown(activity)
        t0 = System.currentTimeMillis()
        n++
        Log.d("EstudioFocus", "portada: inicio n=" + n + " t=" + t0)

        val view = LaunchView(activity, root, state)
        current = view
        running = true
        app = activity.application
        root.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        watchStop(activity)
        view.begin { cancel() }
        return true
    }

    /** Igual que arriba, pero cargando el estado. Para quien no lo tenga a mano. */
    fun showIfDue(activity: Activity): Boolean {
        if (!isDue(activity)) return false
        return showIfDue(activity, Store.load(activity))
    }

    /** Corta la secuencia, restaura la app y saca la vista. Seguro sin nada corriendo. */
    fun cancel() {
        val v = current ?: return
        current = null
        running = false
        v.stop()
        (v.parent as? ViewGroup)?.removeView(v)
        unregisterLifecycle()
        onEnd?.invoke()
    }

    // ------------------------------------------------------------------ condiciones

    private fun isDue(activity: Activity): Boolean {
        if (running || current != null) return false
        if (ranInProcess) return false
        // Animaciones del sistema apagadas: la secuencia se salta entera.
        if (Theme.Motion.scale(activity) <= 0f) return false
        val intent = activity.intent ?: return false
        if (intent.action != Intent.ACTION_MAIN) return false
        if (intent.categories?.contains(Intent.CATEGORY_LAUNCHER) != true) return false
        val traido = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
            Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT or
            Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
        if (intent.flags and traido != 0) return false
        return System.currentTimeMillis() - lastShown(activity) >= MIN_GAP_MS
    }

    private fun prefs(activity: Activity) =
        activity.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun lastShown(activity: Activity): Long = prefs(activity).getLong(KEY_LAST, 0L)

    /** Se marca al arrancar, no al terminar: si el proceso muere a mitad, no se repite. */
    private fun markShown(activity: Activity) {
        prefs(activity).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
    }

    /** Nombre de las preferencias y de la clave que escribe Store. No se renombran nunca. */
    const val PREFS = "estudio_focus_prefs"
    const val KEY_STATE = "state_v2"
    const val KEY_SOUND_ON = "soundOn"

    /**
     * Si la actividad se va a segundo plano, la secuencia se cancela: animar algo que nadie
     * ve es justo lo que la especificacion prohibe. Se usa el ciclo de vida de la aplicacion
     * para no pedirle nada a MainActivity.
     */
    private fun watchStop(activity: Activity) {
        if (lifecycle != null) return
        val cb = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStopped(a: Activity) {
                if (a === activity) cancel()
            }

            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}

            override fun onActivityDestroyed(a: Activity) {
                if (a === activity) cancel()
            }
        }
        lifecycle = cb
        activity.application.registerActivityLifecycleCallbacks(cb)
    }

    private fun unregisterLifecycle() {
        val cb = lifecycle ?: return
        lifecycle = null
        try {
            app?.unregisterActivityLifecycleCallbacks(cb)
        } catch (e: Exception) {
            // Nada que desregistrar.
        }
    }

    // ------------------------------------------------------------------ la vista

    private class LaunchView(
        context: Context,
        private val root: ViewGroup,
        state: AppState
    ) : View(context) {

        /** La app de verdad, debajo: se le baja el alfa para que el cruce revele un cuadro ya armado. */
        private val content: View? = if (root.childCount > 0) root.getChildAt(0) else null

        private val density = resources.displayMetrics.density
        private fun dp(v: Float): Float = v * density

        private val bg = Paint().apply { color = Theme.Color.ink0 }
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = Theme.Color.accent
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Theme.Color.accent
        }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = Theme.Color.hairline
        }
        private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Theme.Color.textHi
            textSize = WORD_SIZE_SP * resources.displayMetrics.scaledDensity
            typeface = Fuente.de(context, 600)
        }
        private val count = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Theme.Color.textMid
            textSize = COUNT_SIZE_SP * resources.displayMetrics.scaledDensity
            typeface = Fuente.de(context, 500)
        }

        private val arcRect = RectF()
        private val arcPath = Path()

        /** 0 a 1 sobre el total: lo unico que mueve el dibujo. */
        private var t = 0f
        private var anim: android.animation.ValueAnimator? = null
        private var ended = false
        private var endCallback: () -> Unit = {}

        /** Cifra del centro, resuelta una vez al arrancar. */
        private val isTime: Boolean
        private val targetValue: Int

        /** Ancho de un digito, medido una vez: las cifras no bailan. */
        private val digitWidth: Float = count.measureText("0")

        init {
            // Una sola capa de hardware para toda la secuencia.
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isClickable = true
            isFocusable = true
            setOnClickListener { jumpToEnd() }

            val st = Schedule.status(state)
            val corriendo = st.phase == Phase.SESION || st.phase == Phase.PAUSA || st.phase == Phase.PRUEBA
            if (corriendo) {
                isTime = true
                targetValue = st.secondsLeft.coerceAtLeast(0L).toInt()
            } else {
                // Sin sesion corriendo, el centro muestra lo que falta hoy.
                isTime = false
                targetValue = PaceCalculator.compute(state).faltaHoy
            }
            // La app queda compuesta detras, invisible y apenas mas grande, desde el primer cuadro.
            content?.alpha = 0f
            content?.scaleX = 1.02f
            content?.scaleY = 1.02f
        }

        fun begin(done: () -> Unit) {
            endCallback = done
            anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = DURATION.toLong()
                interpolator = null
                addUpdateListener { a ->
                    t = a.animatedValue as Float
                    soundIfDue()
                    invalidate()
                }
                start()
            }
        }

        /** Cancelacion (onStop, o el proceso que se va): deja la app como estaba. */
        fun stop() {
            ended = true
            anim?.cancel()
            anim = null
            restore()
        }

        /** Deja la app visible y en su tamano, pase lo que pase. */
        private fun restore() {
            content?.alpha = 1f
            content?.scaleX = 1f
            content?.scaleY = 1f
        }

        private fun jumpToEnd() {
            if (ended) return
            ended = true
            anim?.cancel()
            anim = null
            t = 1f
            restore()
            endCallback()
        }

        // -------------------------------------------------------------- dibujo

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val cx = w / 2f
            val radius = dp(MARK_RADIUS_DP)
            val cy = h / 2f - dp(GROUP_LIFT_DP)

            val p = t * DURATION.toFloat()          // tiempo en ms
            val appIn = fadeIn(p, T_FADE_IN.toFloat(), T_FADE_END.toFloat())
            // El fondo se va con el sello: el cruce es entre dos cosas opacas, nunca un hueco.
            bg.alpha = ((1f - appIn) * 255f).toInt()
            canvas.drawRect(0f, 0f, w, h, bg)
            val markAlpha = fadeIn(p, 0f, T_MARK_IN.toFloat()) * (1f - appIn)
            val wordAlpha = fadeIn(p, T_MARK_IN.toFloat(), T_WORD_END.toFloat()) * (1f - appIn)
            val lineAlpha = fadeIn(p, T_LINE_IN.toFloat(), T_LINE_END.toFloat()) * (1f - appIn)
            val countAlpha = fadeIn(p, T_COUNT_IN.toFloat(), T_COUNT_END.toFloat()) * (1f - appIn)

            // La app aparece por debajo mientras el sello se va: nunca hay un cuadro vacio.
            val contentScale = 1.02f - 0.02f * ease(appIn)
            content?.alpha = appIn
            content?.scaleX = contentScale
            content?.scaleY = contentScale

            if (markAlpha > 0.001f) {
                // Escala 0.94 -> 1 en los primeros 120 ms.
                val grow = 0.94f + 0.06f * ease(fadeIn(p, 0f, T_MARK_IN.toFloat()))
                val r = radius * grow
                // El arco arranca en 270 grados y cierra los 90 que faltan entre 120 y 700 ms.
                val cierre = ease(fadeIn(p, T_MARK_IN.toFloat(), T_ARC_END.toFloat()))
                val sweep = 270f + 90f * cierre
                val stroke = STROKE_START_DP + (STROKE_END_DP - STROKE_START_DP) * cierre

                arc.color = withAlpha(Theme.Color.accent, markAlpha)
                arc.strokeWidth = dp(stroke)
                arcRect.set(cx - r, cy - r, cx + r, cy + r)
                arcPath.reset()
                arcPath.addArc(arcRect, -90f, sweep)
                canvas.drawPath(arcPath, arc)

                // El punto no viaja: nace en el centro desde el primer cuadro. Corrido hacia la
                // punta del arco se leia como simbolo de encendido, no como la marca de la app.
                dot.color = withAlpha(Theme.Color.accent, markAlpha)
                canvas.drawCircle(cx, cy, dp(DOT_RADIUS_DP), dot)
            }

            // Nombre bajo el anillo, con tracking a mano: Paint no tiene letterSpacing.
            val wordTop = cy + radius + dp(GAP_WORD_DP)
            if (wordAlpha > 0.001f) {
                word.color = withAlpha(Theme.Color.textHi, wordAlpha)
                drawTracked(canvas, "EstudioFocus", cx, wordTop + word.textSize, word, WORD_TRACKING)
            }

            // Linea de 1 px que se dibuja de izquierda a derecha bajo el nombre.
            if (lineAlpha > 0.001f) {
                val lw = dp(LINE_WIDTH_DP) * ease(fadeIn(p, T_LINE_IN.toFloat(), T_LINE_END.toFloat()))
                val y = wordTop + word.textSize + dp(GAP_LINE_DP)
                line.color = withAlpha(Theme.Color.hairline, lineAlpha)
                canvas.drawLine(cx - lw / 2f, y, cx - lw / 2f + lw, y, line)
            }

            // Cifra del centro: cuenta desde cero hasta el valor real, con ancho fijo por digito.
            if (countAlpha > 0.001f) {
                val prog = ease(fadeIn(p, T_COUNT_IN.toFloat(), T_COUNT_END.toFloat()))
                val actual = (targetValue * prog).toInt()
                val txt = if (isTime) formatTime(actual) else actual.toString()
                count.color = withAlpha(Theme.Color.textMid, countAlpha)
                drawFixed(canvas, txt, cx, cy + count.textSize * 0.36f, count)
            }

            if (t >= 1f) finishNow()
        }

        private fun finishNow() {
            if (ended) return
            ended = true
            Log.d("EstudioFocus", "portada: fin a los " + (System.currentTimeMillis() - t0) + " ms")
            restore()
            post { endCallback() }
        }

        /** Dibuja centrado sumando el tracking a mano, letra por letra. */
        private fun drawTracked(
            canvas: Canvas, text: String, cx: Float, baseline: Float, paint: Paint, tracking: Float
        ) {
            val extra = tracking * paint.textSize
            var total = 0f
            for (i in text.indices) {
                total += paint.measureText(text, i, i + 1)
                if (i < text.length - 1) total += extra
            }
            var x = cx - total / 2f
            for (i in text.indices) {
                canvas.drawText(text, i, i + 1, x, baseline, paint)
                x += paint.measureText(text, i, i + 1) + extra
            }
        }

        /** Cifras con avance fijo: cada glifo ocupa el ancho de un "0". */
        private fun drawFixed(canvas: Canvas, text: String, cx: Float, baseline: Float, paint: Paint) {
            var x = cx - digitWidth * text.length / 2f
            for (i in text.indices) {
                canvas.drawText(text, i, i + 1, x, baseline, paint)
                x += digitWidth
            }
        }

        // -------------------------------------------------------------- curvas

        /** Aproximacion de PathInterpolator(0.2, 0, 0, 1): entra suave y frena al final. */
        private fun ease(v: Float): Float {
            val x = v.coerceIn(0f, 1f)
            return x * x * (3f - 2f * x)
        }

        private fun fadeIn(p: Float, from: Float, to: Float): Float =
            if (to <= from) 1f else ease(((p - from) / (to - from)).coerceIn(0f, 1f))

        private fun withAlpha(color: Int, a: Float): Int {
            val alpha = (a.coerceIn(0f, 1f) * 255f).toInt()
            return (color and 0x00FFFFFF) or (alpha shl 24)
        }

        private fun formatTime(seconds: Int): String {
            val s = seconds.coerceAtLeast(0)
            val h = s / 3600
            val m = (s % 3600) / 60
            val sec = s % 60
            return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
            else String.format(Locale.US, "%02d:%02d", m, sec)
        }

        // -------------------------------------------------------------- sonido

        private var soundPlayed = false

        private fun soundIfDue() {
            if (soundPlayed) return
            if (t * DURATION.toFloat() < SOUND_AT_MS) return
            soundPlayed = true
            // Un solo interruptor y un solo SoundPool: los de la app (Sound.kt).
            Sound.play(com.estudio.focus.R.raw.sf_launch)
        }
    }
}
