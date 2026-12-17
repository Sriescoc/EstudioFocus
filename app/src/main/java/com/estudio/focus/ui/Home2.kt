package com.estudio.focus.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * Hoja inferior arrastrable: asoma una manija y sube al arrastrarla (o al tocarla).
 * Dos posiciones, cerrada y abierta, con un rebote corto al soltar.
 */
class DragSheet(context: Context) : FrameLayout(context) {

    /** Alto real de la lengueta: el contenido de abajo se aparta este alto, no uno adivinado. */
    val altoLengueta: Int = context.dp(36)

    private val handle: View = View(context)
    private val contentHost = ScrollView(context)
    private var collapsedY = 0f
    private var expandedY = 0f
    private var dragging = false
    private var startY = 0f
    private var startTranslation = 0f
    private var velocity: VelocityTracker? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var ready = false
    private var ultimoAltoContenido = 0

    /** Avisa cuando la hoja queda abierta, para animar las tarjetas de adentro. */
    var onOpened: (() -> Unit)? = null
    var onClosed: (() -> Unit)? = null

    val isOpen: Boolean get() = ready && translationY < (collapsedY + expandedY) / 2f

    init {
        setWillNotDraw(false)
        handle.layoutParams = LayoutParams(
            LayoutParams.MATCH_PARENT, context.dp(36)
        ).apply { gravity = android.view.Gravity.TOP }
        addView(handle)
        contentHost.layoutParams = LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT
        ).apply { topMargin = context.dp(36) }
        contentHost.isVerticalScrollBarEnabled = false
        addView(contentHost)
        // Cuando el contenido termina de medirse, la hoja se re-ancla: si no, se queda con el
        // alto de la primera medicion y no aprovecha el 80% de la pantalla.
        contentHost.viewTreeObserver.addOnGlobalLayoutListener {
            val alto = contentHost.getChildAt(0)?.height ?: 0
            if (alto > 0 && alto != ultimoAltoContenido) {
                ultimoAltoContenido = alto
                anclar()
            }
        }
        // Hasta saber donde va, la hoja no se muestra: nunca puede tapar el personaje.
        alpha = 0f
        handle.setOnTouchListener { _, ev -> onDrag(ev) }
        contentHost.setOnTouchListener { _, ev ->
            // Con la hoja cerrada, arrastrar el contenido tambien la abre.
            if (!isOpen) onDrag(ev) else false
        }
    }

    fun setContent(v: View) {
        contentHost.removeAllViews()
        contentHost.addView(v)
        // Recien con el contenido medido se sabe donde termina la hoja.
        contentHost.post { anclar() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        anclar()
    }

    /**
     * El alto de la hoja sale del contenido: termina donde termina la ultima tarjeta, y el borde
     * superior nunca sube mas alla del 20% de la pantalla. Una hoja que se ajusta se ve terminada;
     * una que choca contra un tope fijo se ve cortada.
     */
    fun anclar() {
        if (height <= 0) return
        val estabaAbierta = ready && isOpen
        collapsedY = (height - context.dp(36)).toFloat()
        // El borde superior de la hoja nunca sube del 20% de la PANTALLA (no del alto de la
        // hoja, que termina arriba del dock y dejaba el borde en el 19%). El contenido se
        // desplaza adentro.
        // El 20% se mide sobre la pantalla completa, la de las capturas: 2400 px. Ni heightPixels
        // ni el alto del contenedor sirven, porque los dos dejan afuera una barra del sistema.
        // getRealMetrics es la unica que da la pantalla entera.
        val dm = android.util.DisplayMetrics()
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val pantalla = dm.heightPixels
        val topeArriba = (pantalla * 0.20f).toInt()
        // Donde arranca la hoja dentro de la pantalla: su borde sin trasladar.
        val enPantalla = IntArray(2)
        getLocationOnScreen(enPantalla)
        val base = if (enPantalla[1] > 0) enPantalla[1] - translationY.toInt() else 0
        val hastaTope = (topeArriba - base).coerceAtLeast(0)
        expandedY = Math.min(hastaTope.toFloat(), collapsedY)
        android.util.Log.i("EFHOJA", "base=$base height=$height pantalla=$pantalla tope=$topeArriba expanded=${expandedY.toInt()}")
        val visible = (height - expandedY.toInt()).coerceAtLeast(context.dp(36))
        // El ScrollView mide lo que se ve, no la pantalla entera: sin esto no desplazaria nada.
        val altoScroll = (visible - context.dp(36)).coerceAtLeast(context.dp(36))
        val lp = contentHost.layoutParams as LayoutParams
        if (lp.height != altoScroll) {
            lp.height = altoScroll
            contentHost.layoutParams = lp
            contentHost.requestLayout()
        }
        ready = true
        translationY = if (estabaAbierta) expandedY else collapsedY
        // Ya tiene posicion: recien ahora aparece.
        if (alpha < 1f) {
            animate().alpha(1f).setDuration(Theme.Motion.dur(context, Theme.Motion.pressOut)).start()
        }
    }

    /** Solo para las capturas: lleva el contenido al final del scroll sin depender de gestos. */
    fun scrollToEnd() {
        contentHost.postDelayed({ contentHost.fullScroll(View.FOCUS_DOWN) }, 420)
    }

    fun open(animate: Boolean = true) {
        if (!ready) return
        // Ya abierta: no se vuelve a animar (era lo que hacia saltar la hoja al tocar de nuevo).
        if (isOpen && Math.abs(translationY - expandedY) < 1f) return
        if (animate) {
            // Una sola pasada de 260 ms con una curva que frena al final: sin rebote y sin
            // parada intermedia, que era lo que se sentia como un enganche.
            animate().translationY(expandedY)
                .setDuration(Theme.Motion.dur(context, Theme.Motion.slow))
                .setInterpolator(Theme.Motion.standard())
                .withEndAction { onOpened?.invoke() }.start()
        } else {
            translationY = expandedY
            onOpened?.invoke()
        }
    }

    fun close() {
        if (!ready) return
        animate().translationY(collapsedY)
            .setDuration(Theme.Motion.dur(context, Theme.Motion.slow))
            .setInterpolator(Theme.Motion.standard()).withEndAction { onClosed?.invoke() }.start()
    }

    fun toggle() {
        if (isOpen) close() else open()
    }

    private fun onDrag(ev: MotionEvent): Boolean {
        if (!ready) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = false
                startY = ev.rawY
                startTranslation = translationY
                velocity = VelocityTracker.obtain().apply { addMovement(ev) }
                animate().cancel()
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(ev)
                if (!dragging) {
                    // Hasta pasar el umbral no se mueve nada; y al empezar se re-ancla el dedo
                    // para que la hoja siga al dedo uno a uno, sin el salto del umbral.
                    if (Math.abs(ev.rawY - startY) <= touchSlop) return true
                    dragging = true
                    startY = ev.rawY
                    startTranslation = translationY
                }
                val crudo = startTranslation + (ev.rawY - startY)
                translationY = if (crudo < expandedY) {
                    // Mas alla del tope de arriba la hoja resiste: se mueve un cuarto de lo
                    // que pide el dedo y como mucho 24 dp, para que no se arranque de lugar.
                    val exceso = (expandedY - crudo) * 0.25f
                    expandedY - Math.min(exceso, context.dp(24).toFloat())
                } else {
                    crudo.coerceAtMost(collapsedY)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocity?.computeCurrentVelocity(1000)
                val v = velocity?.yVelocity ?: 0f
                velocity?.recycle()
                velocity = null
                dragging = false
                val middle = (collapsedY + expandedY) / 2f
                val toque = Math.abs(ev.rawY - startY) < touchSlop
                when {
                    // Un toque sin arrastre abre o cierra.
                    toque -> if (isOpen) close() else open()
                    // Un arrastre corto pero rapido decide por la direccion.
                    Math.abs(v) > 300f -> if (v < 0) open() else close()
                    else -> if (translationY < middle) open() else close()
                }
            }
        }
        return true
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Theme.Color.white31
    }

    private val fondoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Theme.Color.ink1
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // La hoja tapa lo de atras por completo: el fondo se dibuja aca, antes que las tarjetas.
        // Arriba redondeado y abajo recto, porque la hoja toca el borde de la pantalla.
        if (width > 0 && height > 0) {
            val r = context.dp(Theme.R.sheet).toFloat()
            val forma = Path().apply {
                addRoundRect(
                    RectF(0f, 0f, width.toFloat(), height.toFloat()),
                    floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f),
                    Path.Direction.CW
                )
            }
            canvas.drawPath(forma, fondoPaint)
        }
        // La manija: una pildora corta y centrada.
        val w = context.dp(44).toFloat()
        val h = context.dp(5).toFloat()
        val cx = width / 2f
        val cy = context.dp(11).toFloat()
        canvas.drawRoundRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, h / 2f, h / 2f, handlePaint)
    }
}

/** Contenedor de las tarjetas de la hoja, con entrada escalonada. */
fun staggerIn(views: List<View>) {
    views.forEachIndexed { i, v ->
        v.alpha = 0f
        v.translationY = v.context.dp(18).toFloat()
        v.animate().alpha(1f).translationY(0f)
            .setStartDelay((Theme.Motion.staggerBase + i * Theme.Motion.staggerStep).toLong())
            .setDuration(Theme.Motion.dur(v.context, Theme.Motion.slow))
            .setInterpolator(Theme.Motion.standard())
            .start()
    }
}

/** Barra de pestañas con indicador que se desliza. */
class SegmentedDock(context: Context) : FrameLayout(context) {

    private val indicator = View(context)
    private val items = ArrayList<LinearLayout>()
    private var selected = 0
    private var itemWidth = 0f

    init {
        indicator.background = outlined(Theme.Color.accentTint, Theme.R.chip, 1f, Theme.Color.transparent)
        addView(indicator)
    }

    fun setUp(labels: List<String>, icons: List<Int>, onPick: (Int) -> Unit) {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            setPadding(context.dp(6), context.dp(6), context.dp(6), context.dp(6))
            background = outlined(Theme.surfaceHi, Theme.R.chip, 1f, Theme.stroke)
        }
        for (i in labels.indices) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, context.dp(44), 1f)
                isClickable = true
                pressFeedback(0.95f)
                setOnClickListener {
                    onPick(i)
                    select(i)
                }
            }
            item.addView(NavIcon(context, icons[i]).apply {
                tint = Theme.textDim
                layoutParams = LinearLayout.LayoutParams(context.dp(24), context.dp(24))
                    .apply { marginEnd = context.dp(6) }
            })
            item.addView(context.label(labels[i], Theme.T.label, Theme.textDim, true))
            bar.addView(item)
            items.add(item)
        }
        addView(bar)
        post {
            itemWidth = (bar.width - context.dp(12)) / labels.size.toFloat()
            indicator.layoutParams = LayoutParams(itemWidth.toInt(), context.dp(44)).apply {
                topMargin = context.dp(6)
                marginStart = context.dp(6)
            }
            select(selected, animate = false)
        }
    }

    fun select(index: Int, animate: Boolean = true) {
        selected = index
        for (i in items.indices) {
            val on = i == index
            val icon = items[i].getChildAt(0) as NavIcon
            val text = items[i].getChildAt(1) as android.widget.TextView
            icon.tint = if (on) Theme.accent else Theme.textDim
            icon.filled = on
            text.setTextColor(if (on) Theme.text else Theme.textDim)
            icon.animate().scaleX(if (on) 1.15f else 1f).scaleY(if (on) 1.15f else 1f)
                .setDuration(Theme.Motion.dur(context, Theme.Motion.base)).start()
        }
        val target = index * itemWidth
        if (animate) {
            indicator.animate().translationX(target)
                .setDuration(Theme.Motion.dur(context, Theme.Motion.slow))
                .setInterpolator(Theme.Motion.standard()).start()
        } else {
            indicator.translationX = target
        }
    }
}
