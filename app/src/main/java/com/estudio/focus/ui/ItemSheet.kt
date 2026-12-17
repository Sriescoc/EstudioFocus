package com.estudio.focus.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.estudio.focus.data.Store
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course

/**
 * La ficha del item: hoja que sube desde abajo con la grilla del ramo activo, sin cambiar de
 * pantalla. Se cierra arrastrando hacia abajo o tocando fuera.
 *
 * No es una actividad ni un dialogo del sistema: es una capa dentro de la ventana, asi que no
 * necesita nada en el manifiesto.
 *
 * Como se usa desde Hoy (una linea, en MainActivity):
 *
 *     private val ficha = ItemSheet(this)
 *     ...
 *     ficha.show(
 *         onChanged = { nuevo -> state = nuevo; selectTab(TAB_HOME) },
 *         onClosed = { selectTab(TAB_HOME) }
 *     )
 *
 * `onChanged` llega con el estado ya guardado cada vez que se marca o desmarca un item: ahi
 * se vuelven a pintar la linea de asomo de la lengueta y el numero del anillo, sin cerrar la
 * hoja. `onClosed` llega cuando la hoja termina de irse.
 */
class ItemSheet(
    private val activity: Activity,
    /** Alto de la hoja como fraccion de la pantalla. El criterio pide 62%. */
    private val heightPct: Float = 0.62f
) {

    private var overlay: FrameLayout? = null
    private var panel: FrameLayout? = null
    private var velo: View? = null
    private var chipsRow: LinearLayout? = null
    private var gridHost: LinearLayout? = null
    private var footer: TextView? = null
    private var clasesCount: TextView? = null
    private var ayudCount: TextView? = null
    private var gridClases: ItemGrid? = null
    private var gridAyud: ItemGrid? = null

    private var state: AppState? = null
    private var course: Course? = null
    private var onChanged: ((AppState) -> Unit)? = null
    private var onClosed: (() -> Unit)? = null

    private var dragStartY = 0f
    private var dragging = false

    val isOpen: Boolean get() = overlay != null

    private val slop: Int by lazy { ViewConfiguration.get(activity).scaledTouchSlop }

    fun show(onChanged: (AppState) -> Unit = {}, onClosed: () -> Unit = {}) {
        if (overlay != null) return
        this.onChanged = onChanged
        this.onClosed = onClosed
        val st = Store.load(activity)
        state = st
        course = st.activeCourse()

        val host = activity.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val alto = (activity.resources.displayMetrics.heightPixels * heightPct).toInt()

        val ov = FrameLayout(activity).apply { isClickable = true }
        val scrim = View(activity).apply {
            setBackgroundColor(Theme.Color.ink0)
            alpha = 0f
            setOnClickListener { dismiss() }
        }
        ov.addView(scrim, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val hoja = FrameLayout(activity).apply {
            background = fondoHoja()
        }
        ov.addView(hoja, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, alto
        ).apply { gravity = Gravity.BOTTOM })

        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        hoja.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // Manija: la misma forma que la de la lengueta, para que se lea que se arrastra.
        val grip = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, activity.dp(28)
            )
            setOnTouchListener { _, ev -> onGrip(ev) }
        }
        grip.addView(View(activity).apply { setBackgroundColor(Theme.Color.hairline) },
            FrameLayout.LayoutParams(
                activity.dp(44), activity.dp(4), Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = activity.dp(10) })
        col.addView(grip)

        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                activity.dp(Theme.Sp.xl), activity.dp(Theme.Sp.s),
                activity.dp(Theme.Sp.xl), activity.dp(Theme.Sp.m)
            )
            setOnTouchListener { _, ev -> onGrip(ev) }
        }
        head.addView(activity.label("Marcar lo de hoy", Theme.Type.title, Theme.Color.textHi, true))
        col.addView(head)

        // Selector de ramo: ocho fichas monograma de 40 dp, la del ramo activo marcada.
        val chipsScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        chipsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(activity.dp(Theme.Sp.xl), 0, activity.dp(Theme.Sp.xl), 0)
        }
        chipsScroll.addView(chipsRow, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        col.addView(chipsScroll)

        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        gridHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            // 80 dp de aire abajo: la ultima seccion no puede quedar cortada por el borde.
            setPadding(0, activity.dp(Theme.Sp.s), 0, activity.dp(80))
        }
        scroll.addView(gridHost, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        col.addView(scroll)

        footer = activity.label("", Theme.Type.label, Theme.Color.textMid, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(
                activity.dp(Theme.Sp.xl), 0,
                activity.dp(Theme.Sp.xl), activity.dp(Theme.Sp.l)
            )
        }
        col.addView(footer)

        overlay = ov
        panel = hoja
        velo = scrim
        renderChips()
        renderGrid()

        host.addView(ov, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Entrada en 220 ms: el criterio pide 240 o menos.
        hoja.translationY = alto.toFloat()
        hoja.animate().translationY(0f)
            .setDuration(Theme.Motion.dur(activity, Theme.Motion.enter))
            .setInterpolator(Theme.Motion.standard())
            .start()
        scrim.animate().alpha(0.6f)
            .setDuration(Theme.Motion.dur(activity, Theme.Motion.enter))
            .start()
    }

    fun dismiss() {
        val ov = overlay ?: return
        // La franja de deshacer vive dentro de la hoja: al cerrarla se va con ella.
        Undo.dismissCurrent()
        val hoja = panel
        overlay = null
        panel = null
        val parent = ov.parent as? ViewGroup
        onClosed?.invoke()
        onClosed = null
        onChanged = null
        if (hoja == null || parent == null) {
            parent?.removeView(ov)
            return
        }
        val alto = if (hoja.height > 0) hoja.height.toFloat()
        else activity.resources.displayMetrics.heightPixels * heightPct
        hoja.animate().translationY(alto)
            .setDuration(Theme.Motion.dur(activity, Theme.Motion.slow))
            .setInterpolator(Theme.Motion.standard())
            .withEndAction { parent.removeView(ov) }
            .start()
        velo?.animate()?.alpha(0f)
            ?.setDuration(Theme.Motion.dur(activity, Theme.Motion.slow))
            ?.start()
        velo = null
    }

    // ------------------------------------------------------------------ contenido

    private fun fondoHoja(): GradientDrawable {
        val r = activity.dp(Theme.R.sheet).toFloat()
        return GradientDrawable().apply {
            setColor(Theme.Color.ink1)
            // Solo las esquinas de arriba: la hoja termina en el borde de la pantalla.
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
    }

    private fun renderChips() {
        val row = chipsRow ?: return
        val st = state ?: return
        row.removeAllViews()
        // Ocho fichas de 40 dp con 6 dp de separacion entran completas en los 411 dp de la
        // pantalla (320 + 42 + 40 de margenes = 402), asi que ninguna queda fuera de vista.
        for ((i, c) in st.courses.withIndex()) {
            val elegido = c.id == course?.id
            val ficha = FrameLayout(activity).apply {
                isClickable = true
                // El aro del ramo elegido se dibuja encima de la ficha: el monograma no se achica.
                foreground = outlined(
                    Color.TRANSPARENT, 12, 1f,
                    if (elegido) Theme.Color.accent else Theme.Color.ink4
                )
                setOnClickListener {
                    if (course?.id != c.id) {
                        course = c
                        renderChips()
                        renderGrid()
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(activity.dp(40), activity.dp(40))
            if (i > 0) lp.marginStart = activity.dp(6)
            row.addView(ficha, lp)
            // La marca del ramo, 24 dp dentro de la ficha de 40. Si el ramo no esta en el
            // catalogo no hay marca: las iniciales ocupan la ficha entera para poder leerse.
            val conMarca = Marks.hasMark(c.id)
            if (!conMarca) {
                ficha.background = rounded(Marks.seededFill(c.colorSeed), 12)
            }
            val lado = if (conMarca) 24 else 40
            ficha.addView(MarkView(activity, c.id, c.name).apply {
                tint = Theme.Color.textHi
                layoutParams = FrameLayout.LayoutParams(
                    activity.dp(lado), activity.dp(lado), Gravity.CENTER
                )
            })
        }
    }

    private fun renderGrid() {
        val host = gridHost ?: return
        val c = course
        host.removeAllViews()
        gridClases = null
        gridAyud = null
        clasesCount = null
        ayudCount = null
        if (c == null) {
            updateFooter()
            return
        }
        host.addView(sectionHead("Clases", c.clasesHechas, c.totalClases) { clasesCount = it })
        val clases = ItemGrid(activity, c.totalClases, c.doneClases) { n -> toggle(c, false, n) }
        gridClases = clases
        host.addView(clases, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        if (c.totalAyudantias > 0) {
            host.addView(sectionHead("Ayudantías", c.ayudantiasHechas, c.totalAyudantias) { ayudCount = it })
            val ayud = ItemGrid(activity, c.totalAyudantias, c.doneAyudantias) { n -> toggle(c, true, n) }
            gridAyud = ayud
            host.addView(ayud, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        updateFooter()
    }

    private fun sectionHead(title: String, done: Int, total: Int, keep: (TextView) -> Unit): View {
        val r = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                activity.dp(Theme.Sp.xl), activity.dp(Theme.Sp.m),
                activity.dp(Theme.Sp.xl), activity.dp(Theme.Sp.xs)
            )
        }
        r.addView(activity.label(title, Theme.Type.headline, Theme.Color.textHi, true).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        })
        val cuenta = activity.label("$done de $total", Theme.Type.headline, Theme.Color.textMid, true)
        keep(cuenta)
        r.addView(cuenta)
        return r
    }

    private fun updateFooter() {
        val c = course
        footer?.text = if (c == null) "" else "${c.name} · ${c.hechos} de ${c.totalItems} ítems"
        val cc = clasesCount
        val ac = ayudCount
        if (c != null) {
            cc?.text = "${c.clasesHechas} de ${c.totalClases}"
            if (c.totalAyudantias > 0) ac?.text = "${c.ayudantiasHechas} de ${c.totalAyudantias}"
        }
    }

    /** Marca o desmarca: el mismo guardado que Curso, una sola escritura por toque. */
    private fun toggle(c: Course, ayudantia: Boolean, n: Int) {
        val st = state ?: return
        val antes = st.marksToday()
        val meta = st.pace().todayTarget
        val marcado = if (ayudantia) c.toggleAyudantia(n) else c.toggleClase(n)
        st.addMark(if (marcado) 1 else -1)
        if (marcado) Feedback.marked(panel, antes, antes + 1, meta) else Feedback.unmarked(panel)
        Store.save(activity, st)
        if (ayudantia) gridAyud?.cell(n)?.setMarked(marcado)
        else gridClases?.cell(n)?.setMarked(marcado)
        updateFooter()
        onChanged?.invoke(st)
        if (!marcado) {
            val hoja = panel ?: return
            // La franja va sobre el pie y no encima: el conteo tiene que seguir leyendose.
            Undo.unmarked(hoja, activity.dp(44), c.id, ayudantia, n) { restore() }
        }
    }

    /** Despues de deshacer: el estado se recarga y la hoja se vuelve a pintar sin cerrarse. */
    private fun restore() {
        val st = Store.load(activity)
        state = st
        course = st.course(course?.id) ?: st.activeCourse()
        renderChips()
        renderGrid()
        onChanged?.invoke(st)
    }

    // ------------------------------------------------------------------ arrastre

    private fun onGrip(ev: MotionEvent): Boolean {
        val hoja = panel ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = false
                dragStartY = ev.rawY
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.rawY - dragStartY
                if (!dragging && dy > slop) dragging = true
                if (dragging) hoja.translationY = dy.coerceAtLeast(0f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging && hoja.translationY > activity.dp(72)) {
                    dismiss()
                } else {
                    hoja.animate().translationY(0f)
                        .setDuration(Theme.Motion.dur(activity, Theme.Motion.base))
                        .setInterpolator(Theme.Motion.standard())
                        .start()
                }
                dragging = false
            }
        }
        return true
    }
}
