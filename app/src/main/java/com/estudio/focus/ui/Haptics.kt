package com.estudio.focus.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Los patrones de vibracion de la app.
 *
 * Corto es toque, largo es estado, subir es progreso, bajar es cierre, doble pesado es aviso.
 * Todos los patrones se distinguen por numero y espaciado de pulsos, no por fuerza, asi que en un
 * telefono sin control de amplitud el ritmo se mantiene igual.
 */
object Haptics {

    @Volatile
    private var enabled: Boolean = false

    fun setEnabled(on: Boolean) {
        enabled = on
    }

    fun isEnabled(): Boolean = enabled

    private fun vibrar(ctx: Context, timings: LongArray, amplitudes: IntArray) {
        if (!enabled) return
        val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val efecto = if (v.hasAmplitudeControl()) {
                    VibrationEffect.createWaveform(timings, amplitudes, -1)
                } else {
                    VibrationEffect.createWaveform(timings, -1)
                }
                v.vibrate(efecto)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(timings, -1)
            }
        } catch (e: Exception) {
            // Un telefono sin vibrador o con el servicio caido no puede tumbar un toque.
        }
    }

    private fun golpe(ctx: Context, ms: Long, amplitud: Int) {
        if (!enabled) return
        val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val efecto = if (v.hasAmplitudeControl()) {
                    VibrationEffect.createOneShot(ms, amplitud)
                } else {
                    VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
                }
                v.vibrate(efecto)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        } catch (e: Exception) {
        }
    }

    /** Marca un item: el CONFIRM del sistema, que ya se sentia bien. */
    fun marked(view: View?) {
        if (!enabled) return
        view?.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.VIRTUAL_KEY
        )
    }

    /** Desmarca: doble parejo, 75 ms. */
    fun unmarked(view: View?) {
        val ctx = view?.context ?: return
        vibrar(ctx, longArrayOf(0, 10, 55, 10), intArrayOf(0, 80, 0, 80))
    }

    /** Empieza una sesion: un pulso de estado, 60 ms. */
    fun sessionStart(view: View?) {
        val ctx = view?.context ?: return
        golpe(ctx, 60, 140)
    }

    /** Termina una sesion: cierre que baja, 180 ms. */
    fun sessionEnd(view: View?) {
        val ctx = view?.context ?: return
        vibrar(ctx, longArrayOf(0, 60, 100, 20), intArrayOf(0, 150, 0, 90))
    }

    /** Sube la racha: progreso de dos pulsos que suben, 109 ms. */
    fun streak(view: View?) {
        val ctx = view?.context ?: return
        vibrar(ctx, longArrayOf(0, 12, 85, 12), intArrayOf(0, 100, 0, 130))
    }

    /** Dia completo: progreso de tres pulsos, 202 ms. */
    fun dayComplete(view: View?) {
        val ctx = view?.context ?: return
        vibrar(ctx, longArrayOf(0, 16, 70, 16, 70, 30), intArrayOf(0, 90, 0, 120, 0, 170))
    }

    /** El bloqueo se activo: doble pesado parejo, 160 ms. */
    fun lockOn(view: View?) {
        val ctx = view?.context ?: return
        vibrar(ctx, longArrayOf(0, 40, 80, 40), intArrayOf(0, 180, 0, 180))
    }
}
