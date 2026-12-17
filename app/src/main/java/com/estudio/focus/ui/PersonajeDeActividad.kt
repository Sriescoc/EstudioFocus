package com.estudio.focus.ui

/**
 * El adaptador del sprite: convierte las filas de 32 caracteres de [Sprite] en los pixeles que
 * pide [HeroScene]. No dibuja nada ni decide nada: es una traduccion de formato.
 *
 * LA TRAMPA QUE HAY ACA, y que ya hizo caer a otro banco de pruebas: [HeroScene] le pasa a
 * [Personaje.pixel] el INDICE DE CUADRO DE LA ACTIVIDAD, de 0 a poses-1, y NO el indice de la
 * pose del sprite. Con `poses = 1` eso es siempre 0, asi que si el adaptador indexara el sprite
 * con lo que le llega, toda escena dibujaria la pose 0, que es la que lee. Por eso el parametro
 * se llama [cuadroDeLaActividad] y no `pose`: un parametro que se llama igual que otra cosa es la
 * mitad del error.
 *
 * La otra mitad es que ese mismo contrato es lo que hace que una pose fija y una caminata de
 * cuatro cuadros entren por la misma firma sin tocar el motor: con `poses = 4` y `cicloMs = 1000`
 * el motor pide 0 a 3 y [cuadros] los traduce a las cuatro poses dibujadas.
 *
 * Cada caracter es un indice de [Sprite.PALETA] en hexadecimal: '0' a '9' y de la 'a' a la 'o'.
 * La luz se ignora a proposito: el sprite trae una sola tabla, y cuando traiga las tres este es
 * el unico archivo que hay que tocar.
 */
class PersonajeDeActividad(private val cuadros: IntArray) : Personaje {

    override fun pixel(cuadroDeLaActividad: Int, x: Int, y: Int, luz: Luz): Int {
        if (cuadros.isEmpty()) return 0
        val sprite = cuadros[Math.floorMod(cuadroDeLaActividad, cuadros.size)]
        if (sprite < 0 || sprite >= Sprite.POSES.size) return 0
        val fila = Sprite.POSES[sprite]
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

    companion object {
        /** El indice de la pose del sprite por su nombre, o -1 si no existe. */
        fun pose(nombre: String): Int = Sprite.POSE_NOMBRES.indexOf(nombre)

        /** Una actividad de una sola pose: el motor pide siempre el cuadro 0. */
        fun deUnaPose(nombre: String): PersonajeDeActividad =
            PersonajeDeActividad(intArrayOf(pose(nombre)))

        /** Una actividad de varios cuadros, en el orden en que el motor los va a pedir. */
        fun dePoses(nombres: List<String>): PersonajeDeActividad =
            PersonajeDeActividad(IntArray(nombres.size) { pose(nombres[it]) })
    }
}
