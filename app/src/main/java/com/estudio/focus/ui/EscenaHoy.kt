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
 *
 * EN USO NORMAL EL LUGAR ES SIEMPRE SU PIEZA: la app no cambia de lugar, la escena es una sola y
 * el personaje esta en su pieza. Los otros lugares entran solo cuando una captura los pide por
 * nombre, que es como se revisa cada lugar sin esperar a que la fase lo elija.
 */
object EscenaHoy {

    /**
     * El lugar que se pinta: su fondo, su frente y el ancla que le toca a esa actividad.
     *
     * El ancla de la azotea es la 40, y no la 16: la pose de regar lleva la regadera a la derecha
     * del cuerpo, asi que desde la 40 el agua cae sobre el borde de la maceta de la derecha (53 a
     * 60) y desde la 16 caeria en la baldosa, dieciseis columnas a la derecha de la maceta de la
     * izquierda. La maceta de la izquierda no se puede regar sin una pose espejada.
     */
    private class Lugar(val fondo: Capa, val frente: Capa, val ancla: Int)

    private fun lugarDe(nombre: String?, actividad: String): Lugar = when (nombre) {
        "laboratorio" -> Lugar(LugarLaboratorio.fondo, LugarLaboratorio.frente, 40)
        "azotea" -> Lugar(LugarAzotea.fondo, LugarAzotea.frente, 40)
        else -> Lugar(LugarPieza.fondo, LugarPieza.frente, ancla(actividad, null))
    }

    /**
     * La actividad que le toca a esa fase, o la que pida la captura.
     *
     * La captura puede pedir una de las tres de siempre por su nombre corto, o una pose del
     * sprite por su nombre completo. Lo segundo hace falta para capturar acciones que no son
     * ninguna de las tres, como regar las macetas, y sin esto la captura de la azotea dibujaba
     * al que duerme.
     */
    fun actividad(st: Status, forzada: String?): String = when {
        forzada == "dormir" -> "recostado_perfil_dormir"
        forzada == "escribir" -> "sentado_activo_escribir"
        forzada == "de_pie" -> "de_pie_frente_pizarra"
        forzada != null && Sprite.POSE_NOMBRES.contains(forzada) -> forzada
        st.phase == Phase.SESION || st.phase == Phase.PRUEBA -> "sentado_activo_computador"
        st.phase == Phase.PAUSA -> "de_pie_perfil_apoyado"
        else -> "recostado_perfil_dormir"
    }

    /**
     * El ancla de esa actividad en Su pieza: la cama y las de pie en la 24, la silla y el
     * escritorio en la 48. El laboratorio tiene el frente en la 24 y el meson en la fila 39, asi
     * que ahi el que escribe va en la 40. La azotea tiene sus dos anclas, 24 y 40, y la de regar
     * es la 40, la unica desde donde la regadera llega a la maceta.
     */
    fun ancla(actividad: String, lugar: String?): Int = when {
        lugar == "laboratorio" -> 40
        lugar == "azotea" -> 40
        actividad == "sentado_activo_computador" || actividad == "sentado_activo_escribir" -> 48
        else -> 24
    }

    /** Pinta la escena en la vista que le pasen. La misma para Hoy y para Bloqueo. */
    fun poner(e: HeroScene, st: Status, lugar: String?, forzada: String?) {
        val actividad = actividad(st, forzada)
        val una = listOf(actividad)
        val donde = lugarDe(lugar, actividad)
        e.setEscena(
            fondo = donde.fondo,
            props = null,
            frente = donde.frente,
            personaje = ActividadEscena.personaje(una),
            clima = null,
            ancla = donde.ancla,
            poses = 1,
            cicloMs = 4000,
            luz = Luz.DIA
        )
        if (actividad == "recostado_perfil_dormir") e.ajustarPose(0, LugarPieza.AJUSTE_DORMIR)
        ActividadEscena.prop(una)?.let { e.prop = it }
    }
}
