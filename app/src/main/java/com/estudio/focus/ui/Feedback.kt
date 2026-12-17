package com.estudio.focus.ui

import android.view.View
import com.estudio.focus.R

/**
 * El sonido y la vibracion de un toque que marca.
 *
 * La precedencia es una sola para las dos cosas: dia completo > racha > marcar. El unico caso real
 * es el primer item del dia, que suena con la racha y no con el tick de marcar: un gesto, un
 * patron, un sonido.
 */
object Feedback {

    /**
     * [antes] y [despues] son los items marcados hoy, y [meta] lo que pide el dia.
     */
    fun marked(view: View?, antes: Int, despues: Int, meta: Int) {
        val diaCompleto = meta > 0 && antes < meta && despues >= meta
        val subeRacha = antes == 0 && despues > 0
        when {
            diaCompleto -> {
                Sound.play(R.raw.sf_day_complete)
                Haptics.dayComplete(view)
            }
            subeRacha -> {
                Sound.play(R.raw.sf_streak)
                Haptics.streak(view)
            }
            else -> {
                Sound.play(R.raw.sf_mark)
                Haptics.marked(view)
            }
        }
    }

    /** Desmarcar no suena: solo el doble parejo. */
    fun unmarked(view: View?) {
        Haptics.unmarked(view)
    }
}
