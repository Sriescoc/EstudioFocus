package com.estudio.focus.ui

/**
 * El adaptador del sprite: convierte las filas de 32 caracteres de [Sprite] en los pixeles que
 * pide [HeroScene]. No dibuja nada ni decide nada: es una traduccion de formato.
 *
 * La cuadricula del sprite es de 32 x 32 con los pies en su fila 31 y el centro del cuerpo en su
 * columna 16, que es exactamente lo que la escena espera, asi que no hay reescalado ni corrimiento.
 *
 * Cada caracter es un indice de [Sprite.PALETA] en hexadecimal: '0' a '9' y de la 'a' a la 'o'.
 *
 * La luz se ignora por ahora, y esta escrito a proposito: el sprite trae una sola tabla de color.
 * Cuando traiga las tres, este es el unico lugar que hay que tocar.
 */
object PersonajeSprite : Personaje {

    /** El indice de la pose por su nombre, o -1 si no existe. Sirve para no cablear numeros. */
    fun pose(nombre: String): Int = Sprite.POSE_NOMBRES.indexOf(nombre)

    override fun pixel(pose: Int, x: Int, y: Int, luz: Luz): Int {
        if (pose < 0 || pose >= Sprite.POSES.size) return 0
        val fila = Sprite.POSES[pose]
        if (y < 0 || y >= fila.size) return 0
        val linea = fila[y]
        if (x < 0 || x >= linea.length) return 0
        val c = linea[x]
        val indice = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'o' -> c - 'a' + 10
            else -> 0
        }
        return Sprite.PALETA[indice]
    }
}
