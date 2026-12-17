package com.estudio.focus.ui

/**
 * La regla del ancla, en un solo lugar y comprobable.
 *
 * El ancla es la columna del lienzo donde cae la columna 16 del sprite. Una pose no puede ir en
 * cualquier ancla: su contenido tiene que quedar dentro del lienzo y con dos columnas de margen a
 * cada lado, porque el borde del cuadro no es sitio para un brazo ni para una mano.
 *
 * Esto NO elige el ancla. Los pares de lugar, pose y ancla los declara el catalogo, que es un
 * dato. Esto solo dice si el par elegido cabe, y cuando no cabe, por que.
 */
object CatalogoAnclas {

    /** La columna del sprite que el ancla pone en su misma columna del lienzo. */
    const val COLUMNA_CENTRO = 16

    /** Columnas libres que tiene que quedar a cada lado. */
    const val MARGEN_SEGURO = 2

    const val LIENZO_ANCHO = 61

    /** Las anclas que existen. Fuera de estas no hay lugar donde apoyar el personaje. */
    val ANCLAS = intArrayOf(16, 24, 32, 40, 48)

    /** El indice de la pose por su nombre, o -1 si no existe. */
    fun pose(nombre: String): Int = Sprite.POSE_NOMBRES.indexOf(nombre)

    /** Las columnas del sprite que la pose ocupa, de la primera a la ultima con algo pintado. */
    fun envolvente(pose: Int): IntRange {
        val filas = Sprite.POSES[pose]
        var primera = Int.MAX_VALUE
        var ultima = Int.MIN_VALUE
        for (fila in filas) {
            for (x in fila.indices) {
                if (fila[x] == '0') continue
                if (x < primera) primera = x
                if (x > ultima) ultima = x
            }
        }
        return primera..ultima
    }

    /** Las columnas del lienzo donde cae esa pose con ese ancla. */
    fun enLienzo(pose: Int, ancla: Int): IntRange {
        val e = envolvente(pose)
        val corrimiento = ancla - COLUMNA_CENTRO
        return (e.first + corrimiento)..(e.last + corrimiento)
    }

    fun cabe(pose: Int, ancla: Int): Boolean {
        val columnas = enLienzo(pose, ancla)
        return columnas.first >= MARGEN_SEGURO && columnas.last <= LIENZO_ANCHO - 1 - MARGEN_SEGURO
    }

    /** El motivo por el que no cabe, para que un fallo diga que pasa y no solo que fallo. */
    fun motivo(pose: Int, ancla: Int): String {
        val nombre = Sprite.POSE_NOMBRES.getOrNull(pose) ?: "pose $pose"
        val columnas = enLienzo(pose, ancla)
        if (cabe(pose, ancla)) {
            return "$nombre en el ancla $ancla cae en las columnas ${columnas.first} a ${columnas.last} y cabe"
        }
        val lado = if (columnas.first < MARGEN_SEGURO) "se sale por la izquierda" else "se sale por la derecha"
        return "$nombre en el ancla $ancla cae en las columnas ${columnas.first} a ${columnas.last} y $lado: " +
            "el margen seguro es de $MARGEN_SEGURO columnas y el lienzo va de 0 a ${LIENZO_ANCHO - 1}"
    }
}
