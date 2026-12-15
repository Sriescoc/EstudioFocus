package com.estudio.focus.logic

/**
 * Prueba de bloqueo. Vive solo en memoria a proposito:
 * cerrar la app, matarla desde recientes o reiniciar el telefono la borra sola,
 * asi que una prueba nunca puede dejar el telefono bloqueado.
 */
object DemoLock {

    /** Techo duro: la prueba no dura mas que esto, diga lo que diga quien la arranca. */
    const val MAX_MS: Long = 3 * 60_000L

    private var until = 0L

    val untilMillis: Long get() = until

    fun start(minutes: Int = 1) {
        val now = System.currentTimeMillis()
        until = now + minOf(minutes * 60_000L, MAX_MS)
    }

    fun active(now: Long = System.currentTimeMillis()): Boolean = until > now

    fun secondsLeft(now: Long = System.currentTimeMillis()): Long =
        ((until - now) / 1000L).coerceAtLeast(0L)

    fun end() {
        until = 0L
    }
}
