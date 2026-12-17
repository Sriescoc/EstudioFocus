package com.estudio.focus.ui

/**
 * Interruptor de sonido de la app.
 *
 * Por ahora solo guarda el estado: la carga de los siete audios con SoundPool y la
 * reproduccion entran con la integracion del sonido, que va despues de esta. El valor de
 * verdad vive en AppState.soundOn; esto es la copia que consulta el codigo que reproduce.
 */
object Sound {

    @Volatile
    private var enabled: Boolean = false

    fun setEnabled(on: Boolean) {
        enabled = on
    }

    fun isEnabled(): Boolean = enabled
}
