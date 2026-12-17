package com.estudio.focus.ui

import com.estudio.focus.logic.Phase
import com.estudio.focus.logic.Status
import java.util.Calendar

/**
 * LA ESCENA DE HOY, EN UN SOLO LUGAR.
 *
 * La usan la pantalla de Hoy y la de Bloqueo para dibujar el mismo personaje, en el mismo lugar y
 * con el mismo paso. Antes cada una tenia su camino: Hoy un video fotografico y Bloqueo otro, y
 * por eso la altura del personaje no se podia comparar entre las dos. Santiago pidio sacar los
 * videos de todos lados: ahora las dos dibujan con [HeroScene] y esta funcion decide que se ve.
 *
 * DE DONDE SALE EL LUGAR. De la tabla de tramo a lugar ([Itinerario]): la forma del dia y el
 * minuto dan el lugar, la columna y la pose. Antes la escena dibujaba siempre Su pieza y sacaba la
 * pose de la fase; el lugar no salia de ningun lado. Las columnas posibles de cada lugar estan en
 * [AnclasLugar], y los ajustes de fila tambien.
 *
 * EL CORTE. Si la sesion se termino antes de tiempo ([Status.skipped]) y el tramo es un transito,
 * el personaje vuelve a Su pieza: uno ya no esta viajando. Las paradas se quedan donde estan.
 *
 * EL CAMINO DE CAPTURA no cambia: pasando [lugar] y [forzada] se dibuja cualquier lugar del
 * catalogo con cualquier pose del sprite por su nombre, y [minuto], [anclaPedida] y [formaPedida]
 * permiten fijar la hora, la columna y la forma del dia sin tocar el reloj del telefono.
 */
object EscenaHoy {

    /**
     * La actividad que le toca a esa fase, o la que pida la captura.
     *
     * La captura puede pedir una de las tres de siempre por su nombre corto, o una pose del
     * sprite por su nombre completo. Lo segundo hace falta para capturar acciones que no son
     * ninguna de las tres, como regar las macetas.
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
     * La columna que la tabla le da a esa pose en ese lugar, o null si la tabla no tiene esa
     * combinacion. Sirve para que una captura caiga en la misma columna que el uso normal.
     */
    fun anclaDeTabla(lugar: String, pose: String): Int? {
        for (forma in listOf("A", "B", "C", "D", "E", "F")) {
            for (uno in Itinerario.tramos(forma)) {
                if (uno.lugar == lugar && uno.pose == pose) return uno.ancla
            }
        }
        return null
    }

    /**
     * La firma de lo que se ve: lugar, columna y pose. Cambia cuando cambia el tramo, aunque la
     * fase del horario sea la misma, y por eso la pantalla puede volver a pintar solo cuando hace
     * falta: sin esto el personaje se quedaba en el lugar del tramo anterior hasta el proximo
     * cambio de fase.
     */
    fun clave(st: Status, minuto: Int? = null, formaPedida: String? = null): String {
        val ahora = Calendar.getInstance()
        val elMinuto = minuto ?: (ahora.get(Calendar.HOUR_OF_DAY) * 60 + ahora.get(Calendar.MINUTE))
        val forma = formaPedida ?: Itinerario.forma(ahora.get(Calendar.DAY_OF_YEAR), st.phase)
        val tramo = Itinerario.tramo(forma, elMinuto)
        return if (st.skipped && tramo.vuelve) "Su pieza|24|" + tramo.pose
        else tramo.lugar + "|" + tramo.ancla + "|" + tramo.pose
    }

    /**
     * Pinta la escena en la vista que le pasen. La misma para Hoy y para Bloqueo.
     *
     * [minuto] es el minuto del dia y solo lo usa la captura; en uso normal sale del reloj.
     */
    fun poner(
        e: HeroScene,
        st: Status,
        lugar: String?,
        forzada: String?,
        minuto: Int? = null,
        anclaPedida: Int? = null,
        formaPedida: String? = null
    ) {
        val ahora = Calendar.getInstance()
        val ahoraMin = ahora.get(Calendar.HOUR_OF_DAY) * 60 + ahora.get(Calendar.MINUTE)
        val elMinuto = minuto ?: ahoraMin
        val forma = formaPedida ?: Itinerario.forma(ahora.get(Calendar.DAY_OF_YEAR), st.phase)

        val donde: AnclasLugar.Lugar
        val pose: String
        val ancla: Int

        if (lugar != null) {
            // CAMINO DE CAPTURA: el lugar y la pose que pida el guion, por nombre.
            donde = AnclasLugar.deOSuPieza(lugar)
            pose = actividad(st, forzada)
            ancla = anclaPedida ?: anclaDeTabla(donde.nombre, pose) ?: donde.anclas[0]
        } else {
            val tramo = Itinerario.tramo(forma, elMinuto)
            if (st.skipped && tramo.vuelve) {
                donde = AnclasLugar.deOSuPieza("Su pieza")
                pose = tramo.pose
                ancla = 24
            } else {
                donde = AnclasLugar.deOSuPieza(tramo.lugar)
                pose = tramo.pose
                ancla = tramo.ancla
            }
        }

        val una = listOf(pose)
        e.setEscena(
            fondo = donde.fondo,
            props = null,
            frente = donde.frente,
            personaje = ActividadEscena.personaje(una),
            clima = null,
            ancla = ancla,
            poses = 1,
            cicloMs = 4000,
            luz = Luz.DIA
        )
        // Siempre se escribe el ajuste, tambien el cero: si no, el de la escena anterior se queda.
        e.ajustarPose(0, donde.ajuste(pose))
        ActividadEscena.prop(una)?.let { e.prop = it }
    }
}
