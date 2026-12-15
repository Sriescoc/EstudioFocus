package com.estudio.focus.ui

import com.estudio.focus.R
import com.estudio.focus.logic.Phase
import com.estudio.focus.logic.Status
import com.estudio.focus.model.AppState

/**
 * Clips del personaje: rotan en cada sesion y en cada descanso.
 * Vive aparte porque lo usan el inicio y la pantalla de bloqueo.
 */
object MascotClips {

    private val sesion = intArrayOf(R.raw.sesion_1, R.raw.sesion_2, R.raw.sesion_3, R.raw.sesion_4, R.raw.sesion_5, R.raw.sesion_6, R.raw.sesion_7, R.raw.sesion_8, R.raw.sesion_9)
    private val descanso = intArrayOf(R.raw.descanso_1, R.raw.descanso_2, R.raw.descanso_3, R.raw.descanso_4, R.raw.descanso_5, R.raw.descanso_6, R.raw.descanso_7, R.raw.descanso_8, R.raw.descanso_9, R.raw.descanso_10, R.raw.descanso_11)

    fun forStatus(state: AppState, st: Status): Int {
        val numero = (Regex("\\d+").find(st.title)?.value?.toIntOrNull() ?: 1) - 1
        return when (st.phase) {
            Phase.SESION, Phase.PRUEBA -> sesion[Math.floorMod(numero, sesion.size)]
            Phase.PAUSA -> descanso[Math.floorMod(numero, descanso.size)]
            else -> descanso[Math.floorMod(state.dayKey().hashCode(), descanso.size)]
        }
    }

    /** Foto de respaldo de cada clip (su primer cuadro): la pantalla nunca queda vacia. */
    fun poster(clip: Int): Int = when (clip) {
        R.raw.sesion_1 -> R.drawable.poster_sesion_1
        R.raw.sesion_2 -> R.drawable.poster_sesion_2
        R.raw.sesion_3 -> R.drawable.poster_sesion_3
        R.raw.sesion_4 -> R.drawable.poster_sesion_4
        R.raw.sesion_5 -> R.drawable.poster_sesion_5
        R.raw.sesion_6 -> R.drawable.poster_sesion_6
        R.raw.sesion_7 -> R.drawable.poster_sesion_7
        R.raw.sesion_8 -> R.drawable.poster_sesion_8
        R.raw.sesion_9 -> R.drawable.poster_sesion_9
        R.raw.descanso_1 -> R.drawable.poster_descanso_1
        R.raw.descanso_2 -> R.drawable.poster_descanso_2
        R.raw.descanso_3 -> R.drawable.poster_descanso_3
        R.raw.descanso_4 -> R.drawable.poster_descanso_4
        R.raw.descanso_5 -> R.drawable.poster_descanso_5
        R.raw.descanso_6 -> R.drawable.poster_descanso_6
        R.raw.descanso_7 -> R.drawable.poster_descanso_7
        R.raw.descanso_8 -> R.drawable.poster_descanso_8
        R.raw.descanso_9 -> R.drawable.poster_descanso_9
        R.raw.descanso_10 -> R.drawable.poster_descanso_10
        R.raw.descanso_11 -> R.drawable.poster_descanso_11
        else -> 0
    }
}
