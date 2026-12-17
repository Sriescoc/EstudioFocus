package com.estudio.focus.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.estudio.focus.R

/**
 * Los siete audios de la app, con un solo SoundPool.
 *
 * maxStreams = 2 porque solo pueden sonar dos cosas a la vez: el toque de marcar y un evento.
 * USAGE_ASSISTANCE_SONIFICATION es la combinacion que hace que mande el volumen de sonidos del
 * sistema y que el modo silencio los apague, que es lo que pide el criterio S9.
 *
 * El interruptor es uno solo: AppState.soundOn. Esta copia la escribe MainActivity al abrir y la
 * hoja de Ajustes cuando se toca la fila.
 */
object Sound {

    @Volatile
    private var enabled: Boolean = false

    private var pool: SoundPool? = null
    private val ids = HashMap<Int, Int>()
    private val listos = HashSet<Int>()

    private val recursos = intArrayOf(
        R.raw.sf_mark,
        R.raw.sf_session_start,
        R.raw.sf_session_end,
        R.raw.sf_day_complete,
        R.raw.sf_streak,
        R.raw.sf_lock_on,
        R.raw.sf_launch
    )

    fun setEnabled(on: Boolean) {
        enabled = on
    }

    fun isEnabled(): Boolean = enabled

    /** Carga los siete audios una vez. Se llama al abrir la app, para que el primer toque no llegue tarde. */
    fun warm(context: Context) {
        if (pool != null) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val p = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attrs).build()
        p.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) listos.add(sampleId)
        }
        val app = context.applicationContext
        for (res in recursos) {
            ids[res] = p.load(app, res, 1)
        }
        pool = p
    }

    /** Suena el recurso. Si el interruptor esta apagado o el audio no cargo todavia, no pasa nada. */
    fun play(res: Int) {
        if (!enabled) return
        val p = pool ?: return
        val id = ids[res] ?: return
        if (!listos.contains(id)) return
        p.play(id, 1f, 1f, 1, 0, 1f)
    }

    fun stop(res: Int) {
        val p = pool ?: return
        ids[res]?.let { p.stop(it) }
    }
}
