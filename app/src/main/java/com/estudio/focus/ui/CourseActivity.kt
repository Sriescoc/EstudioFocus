package com.estudio.focus.ui

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.estudio.focus.data.Store
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course

/**
 * Pantalla del ramo (Curso): portada monograma de 160 dp, encabezado con el avance y la grilla
 * de items. La grilla es el mismo componente que usa la ficha del item (ItemGrid).
 *
 * Reemplaza al CourseActivity anterior: la portada deja de ser la foto de neon, los cuadros
 * pasan de 44x46 a 56x56 con 12 dp de separacion y 5 columnas centradas, y hay una barra fija
 * abajo con "Marcar la siguiente".
 */
class CourseActivity : Activity() {

    private lateinit var state: AppState
    private lateinit var course: Course
    private lateinit var root: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var tvHeadCount: TextView
    private lateinit var tvFootCount: TextView
    private lateinit var bar: BarView

    private var gridClases: ItemGrid? = null
    private var gridAyud: ItemGrid? = null
    private var tvClasesCount: TextView? = null
    private var tvAyudCount: TextView? = null

    companion object {
        /** Alto de la barra de abajo, sin el hairline de 1 px. */
        const val BAR_DP = 64
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.Color.ink0
        window.navigationBarColor = Theme.Color.ink0
        window.sharedElementsUseOverlay = true
        state = Store.load(this)
        val found = state.course(intent.getStringExtra("courseId"))
        if (found == null) {
            finish()
            return
        }
        course = found
        setContentView(build())
        render()
    }

    // ------------------------------------------------------------------ armado

    private fun build(): View {
        root = FrameLayout(this).apply { setBackgroundColor(Theme.Color.ink0) }

        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        root.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Aire abajo para que la barra fija no tape el ultimo item de la grilla.
            setPadding(0, 0, 0, dp(BAR_DP + 16))
        }
        scroll.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ))

        // C1: portada de 160 dp, ancho completo, monograma. Sin foto.
        val cover = FrameLayout(this)
        val arte = FrameLayout(this).apply {
            background = rounded(Theme.Color.ink3, Theme.R.card)
            transitionName = "ramo-${course.id}"
            // La marca a 72 dp al 20%: textura, no informacion. El nombre va debajo.
            addView(MarkView(this@CourseActivity, course.id).apply {
                tint = Theme.Color.white20
                layoutParams = FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER)
            })
        }
        cover.addView(arte, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // C2: chevron del juego de iconos, zona de toque de 44 dp, 16 dp del borde superior.
        val back = FrameLayout(this).apply {
            background = pressable(
                outlined(Theme.Color.ink0, Theme.R.chip, 1f, Theme.Color.hairline)
            )
            isClickable = true
            setOnClickListener { finish() }
        }
        back.addView(AppIcon(this@CourseActivity, AppIcon.BACK).apply {
            sizeDp = 24
            tint = Theme.Color.textHi
        }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        cover.addView(back, FrameLayout.LayoutParams(dp(44), dp(44)).apply {
            setMargins(dp(Theme.Sp.l), dp(Theme.Sp.l), 0, 0)
        })
        col.addView(cover, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(160)
        ))

        // C3: nombre en title 20/700, "12 de 27 items" en 14/400 text-mid, barra de 8 dp.
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Theme.Sp.xl), dp(18), dp(Theme.Sp.xl), 0)
        }
        head.addView(label(course.name, Theme.Type.title, Theme.Color.textHi, true))
        tvHeadCount = label("", Theme.Type.body, Theme.Color.textMid).apply {
            setPadding(0, dp(Theme.Sp.xs), 0, 0)
        }
        head.addView(tvHeadCount)
        // La barra va en text-mid, no en el acento: el acento ya lo usan los items marcados y
        // "Marcar la siguiente", y el criterio permite dos usos por pantalla. El gris deja la
        // barra como medida y no como un tercer foco.
        bar = BarView(this).apply {
            startColor = Theme.Color.textMid
            endColor = Theme.Color.textMid
        }
        head.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(8)
        ).apply { topMargin = dp(Theme.Sp.m) })
        col.addView(head)

        // C8: "Clases 12 de 17" y "Ayudantias 6 de 10" en headline, sin mayusculas.
        col.addView(sectionHead("Clases", course.clasesHechas, course.totalClases) { tvClasesCount = it })
        val clases = ItemGrid(this, course.totalClases, course.doneClases) { n -> toggle(false, n) }
        gridClases = clases
        col.addView(clases, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        if (course.totalAyudantias > 0) {
            col.addView(sectionHead("Ayudantías", course.ayudantiasHechas, course.totalAyudantias) { tvAyudCount = it })
            val ayud = ItemGrid(this, course.totalAyudantias, course.doneAyudantias) { n -> toggle(true, n) }
            gridAyud = ayud
            col.addView(ayud, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        root.addView(bottomBar(), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM })
        return root
    }

    private fun sectionHead(title: String, done: Int, total: Int, keep: (TextView) -> Unit): View {
        val r = row().apply {
            setPadding(dp(Theme.Sp.xl), dp(22), dp(Theme.Sp.xl), dp(Theme.Sp.xs))
        }
        r.addView(label(title, Theme.Type.headline, Theme.Color.textHi, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val cuenta = label("$done de $total", Theme.Type.headline, Theme.Color.textMid, true)
        keep(cuenta)
        r.addView(cuenta)
        return r
    }

    /** C9: 64 dp, ink-1 con hairline arriba, la accion en acento y el conteo a la derecha. */
    private fun bottomBar(): View {
        val host = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.Color.ink1)
        }
        host.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1
            )
            setBackgroundColor(Theme.Color.hairline)
        })
        val fila = row().apply {
            setPadding(dp(Theme.Sp.xl), 0, dp(Theme.Sp.xl), 0)
        }
        val accion = label("Marcar la siguiente", Theme.Type.bodyStrong, Theme.Color.accent, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setOnClickListener { markNext() }
            pressFeedback(0.97f)
        }
        fila.addView(accion, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        tvFootCount = label("", Theme.Type.label, Theme.Color.textMid, true).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        fila.addView(tvFootCount, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
        ))
        host.addView(fila, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(BAR_DP)
        ))
        return host
    }

    // ------------------------------------------------------------------ estado

    private fun render() {
        tvHeadCount.text = "${course.hechos} de ${course.totalItems} ítems"
        bar.progress = if (course.totalItems == 0) 0f else course.hechos.toFloat() / course.totalItems
        tvClasesCount?.text = "${course.clasesHechas} de ${course.totalClases}"
        if (course.totalAyudantias > 0) {
            tvAyudCount?.text = "${course.ayudantiasHechas} de ${course.totalAyudantias}"
        }
        tvFootCount.text = "${course.hechos} de ${course.totalItems}"
        gridClases?.render(course.doneClases)
        gridAyud?.render(course.doneAyudantias)
    }

    private fun updateCounts(animate: Boolean) {
        tvHeadCount.text = "${course.hechos} de ${course.totalItems} ítems"
        val pct = if (course.totalItems == 0) 0f else course.hechos.toFloat() / course.totalItems
        if (animate) bar.animateTo(pct) else bar.progress = pct
        tvClasesCount?.text = "${course.clasesHechas} de ${course.totalClases}"
        if (course.totalAyudantias > 0) {
            tvAyudCount?.text = "${course.ayudantiasHechas} de ${course.totalAyudantias}"
        }
        tvFootCount.text = "${course.hechos} de ${course.totalItems}"
    }

    private fun toggle(ayudantia: Boolean, n: Int) {
        val antes = state.marksToday()
        val meta = state.pace().todayTarget
        val marcado = if (ayudantia) course.toggleAyudantia(n) else course.toggleClase(n)
        state.addMark(if (marcado) 1 else -1)
        if (marcado) Feedback.marked(root, antes, antes + 1, meta) else Feedback.unmarked(root)
        // Un solo guardado por toque.
        Store.save(this, state)
        // El cuadro cambia en el lugar: la grilla no se reconstruye.
        if (ayudantia) gridAyud?.cell(n)?.setMarked(marcado)
        else gridClases?.cell(n)?.setMarked(marcado)
        updateCounts(true)
        if (!marcado) {
            // Deshacer: solo al desmarcar, 8 dp sobre la barra de abajo.
            Undo.unmarked(root, dp(BAR_DP + Theme.Sp.s), course.id, ayudantia, n) { recargar() }
        }
    }

    /** Despues de deshacer: el estado se recarga y la pantalla se vuelve a pintar. */
    private fun recargar() {
        val id = course.id
        state = Store.load(this)
        state.course(id)?.let { course = it }
        render()
    }

    // ------------------------------------------------------------------ marcar la siguiente

    private fun markNext() {
        var n = 0
        var ayudantia = false
        for (i in 1..course.totalClases) {
            if (!course.doneClases.contains(i)) {
                n = i
                break
            }
        }
        if (n == 0) {
            for (i in 1..course.totalAyudantias) {
                if (!course.doneAyudantias.contains(i)) {
                    n = i
                    ayudantia = true
                    break
                }
            }
        }
        if (n == 0) return
        toggle(ayudantia, n)
        val celda = (if (ayudantia) gridAyud else gridClases)?.cell(n) ?: return
        celda.post { centrar(celda) }
    }

    /** Lleva la celda a la vista, un poco mas abajo del borde superior. */
    private fun centrar(celda: View) {
        val a = IntArray(2)
        val b = IntArray(2)
        celda.getLocationInWindow(a)
        scroll.getLocationInWindow(b)
        scroll.smoothScrollBy(0, a[1] - b[1] - dp(120))
    }
}
