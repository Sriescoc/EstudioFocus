package com.estudio.focus.ui

import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * La grilla de items de un ramo. Es el mismo componente en la pantalla del ramo (Curso) y en
 * la ficha del item: 5 columnas de 56 x 56 dp, 12 dp de separacion, fila de 68 dp, centrada.
 *
 * El cuadro cambia de estado en el lugar (`setMarked`), sin reconstruir la grilla: por eso
 * marcar no parpadea.
 */
class ItemGrid(
    context: Context,
    private val total: Int,
    done: Set<Int>,
    onTap: (Int) -> Unit
) : LinearLayout(context) {

    companion object {
        const val COLUMNS = 5
        const val CELL_DP = 56
        const val GAP_DP = 12
        const val ROW_DP = 68
    }

    private val cells = ArrayList<ItemCell>()

    init {
        orientation = LinearLayout.VERTICAL
        var i = 1
        while (i <= total) {
            val fila = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                // Alineada a la izquierda: la ultima fila, con menos cuadros, arranca donde las otras.
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, context.dp(ROW_DP)
                )
            }
            for (k in 0 until COLUMNS) {
                val n = i + k
                if (n > total) break
                val celda = ItemCell(context, n)
                celda.setMarked(done.contains(n))
                celda.onTap(onTap)
                val lp = LinearLayout.LayoutParams(context.dp(CELL_DP), context.dp(CELL_DP))
                if (k > 0) lp.marginStart = context.dp(GAP_DP)
                fila.addView(celda, lp)
                cells.add(celda)
            }
            addView(fila)
            i += COLUMNS
        }
    }

    fun cell(n: Int): ItemCell? = cells.firstOrNull { it.number == n }

    /** Vuelve a pintar todas las celdas desde el estado guardado. */
    fun render(done: Set<Int>) {
        for (c in cells) c.setMarked(done.contains(c.number))
    }
}

/**
 * Un cuadro de la grilla. Marcado: relleno acento y check en accent-ink, sin numero.
 * Sin marcar: ink-3 plano y el numero en 14/600 text-mid.
 */
class ItemCell(context: Context, val number: Int) : FrameLayout(context) {

    private val check: AppIcon = AppIcon(context, AppIcon.CHECK).apply {
        sizeDp = 24
        tint = Theme.Color.accentInk
    }

    private val num: TextView = context.label(
        number.toString(), Theme.Type.bodyStrong, Theme.Color.textMid, true
    ).apply {
        gravity = Gravity.CENTER
    }

    var marked: Boolean = false
        private set

    init {
        addView(check, FrameLayout.LayoutParams(
            context.dp(24), context.dp(24), Gravity.CENTER
        ))
        addView(num, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setMarked(false)
    }

    fun setMarked(value: Boolean) {
        marked = value
        background = pressable(
            if (value) rounded(Theme.Color.accent, Theme.R.inner)
            else rounded(Theme.Color.ink3, Theme.R.inner)
        )
        check.visibility = if (value) View.VISIBLE else View.GONE
        num.visibility = if (value) View.GONE else View.VISIBLE
    }

    /** Toque: escala 1,0 a 1,08 y de vuelta, con la vibracion CONFIRM. */
    fun onTap(action: (Int) -> Unit) {
        isClickable = true
        setOnClickListener { v ->
            // El sonido y la vibracion los pone el que sabe si se marca o se desmarca (Feedback).
            v.animate().scaleX(1.08f).scaleY(1.08f)
                .setDuration(Theme.Motion.dur(context, Theme.Motion.fast))
                .withEndAction {
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(Theme.Motion.dur(context, Theme.Motion.fast))
                        .start()
                }.start()
            action(number)
        }
    }
}
