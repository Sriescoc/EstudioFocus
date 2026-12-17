package com.estudio.focus.ui

import com.estudio.focus.logic.Phase
import com.estudio.focus.logic.Status

/**
 * LA ESCENA DE HOY, EN UN SOLO LUGAR.
 *
 * La usan la pantalla de Hoy y la de Bloqueo para dibujar el mismo personaje, en el mismo lugar y
 * con el mismo paso. Antes cada una tenia su camino: Hoy un video fotografico y Bloqueo otro, y
 * por eso la altura del personaje no se podia comparar entre las dos. Santiago pidio sacar los
 * videos de todos lados: ahora las dos dibujan con [HeroScene] y esta funcion decide que se ve.
 *
 * El lugar y la pose salen de la fase del horario. Los dos parametros opcionales existen solo
 * para las capturas: [lugar] elige el lugar y [forzada] la pose. Ninguno cambia el dibujo, solo
 * cual de las escenas se pinta.
 */
object EscenaHoy {

    /** La actividad que le toca a esa fase, o la que pida la captura. */
    fun actividad(st: Status, forzada: String?): String = when {
        forzada == "dormir" -> "recostado_perfil_dormir"
        forzada == "escribir" -> "sentado_activo_escribir"
        forzada == "de_pie" -> "de_pie_frente_pizarra"
        st.phase == Phase.SESION || st.phase == Phase.PRUEBA -> "sentado_activo_computador"
        st.phase == Phase.PAUSA -> "de_pie_perfil_apoyado"
        else -> "recostado_perfil_dormir"
    }

    /**
     * El ancla de esa actividad en Su pieza: la cama y las de pie en la 24, la silla y el
     * escritorio en la 48. El laboratorio tiene el frente en la 24 y el meson en la fila 39, asi
     * que ahi el que escribe va en la 40.
     */
    fun ancla(actividad: String, lugar: String?): Int = when {
        lugar == "laboratorio" -> 40
        actividad == "sentado_activo_computador" || actividad == "sentado_activo_escribir" -> 48
        else -> 24
    }

    /** Pinta la escena en la vista que le pasen. La misma para Hoy y para Bloqueo. */
    fun poner(e: HeroScene, st: Status, lugar: String?, forzada: String?) {
        val actividad = actividad(st, forzada)
        val una = listOf(actividad)
        e.setEscena(
            fondo = if (lugar == "laboratorio") LugarLaboratorio.fondo else LugarPieza.fondo,
            props = null,
            frente = if (lugar == "laboratorio") LugarLaboratorio.frente else LugarPieza.frente,
            personaje = ActividadEscena.personaje(una),
            clima = null,
            ancla = ancla(actividad, lugar),
            poses = 1,
            cicloMs = 4000,
            luz = Luz.DIA
        )
        if (actividad == "recostado_perfil_dormir") e.ajustarPose(0, LugarPieza.AJUSTE_DORMIR)
        ActividadEscena.prop(una)?.let { e.prop = it }
    }
}
