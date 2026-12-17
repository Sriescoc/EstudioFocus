package com.estudio.focus.ui

/**
 * LA TABLA DE ANCLAS POR LUGAR, EN CODIGO Y NO EN COMENTARIOS.
 *
 * Cada lugar trae sus anclas declaradas en la cabecera del archivo, pero el codigo no podia
 * leerlas: estaban escritas en comentarios. Esto es la misma lista, con los mismos numeros, en una
 * constante. La escena la consulta para saber en que columna se dibuja el personaje en cada lugar,
 * y la tabla de tramo a lugar elige entre esas columnas.
 *
 * LOS AJUSTES. Un ancla no es solo la columna: hay lugares donde la pose tiene que subir o bajar
 * unas filas para apoyar. Hoy solo dos lugares lo declaran, Su pieza (el que duerme, -12) y el
 * living (el que se sienta, -1), y son los dos que estan aca. Los otros dieciocho van en cero: si
 * alguno necesita otro ajuste, se pregunta antes de escribirlo, no se inventa.
 *
 * LOS NOMBRES son los del catalogo, que no siempre son los del archivo: "Su pieza" es LugarPieza,
 * "Pasillo o entrada" es LugarPasillo, "Calle o vereda" es LugarCalle, "Patio o jardin" es
 * LugarPatio, "paradero del bus" es LugarParadero y "pasillo de la facultad" es
 * LugarPasilloFacultad. El resto es el nombre con mayuscula.
 */
object AnclasLugar {

    /**
     * Un lugar de la tabla: su nombre de catalogo, sus dos capas, las columnas donde se dibuja el
     * personaje y los ajustes de fila por pose.
     */
    class Lugar(
        val nombre: String,
        val fondo: Capa,
        val frente: Capa,
        val anclas: IntArray,
        val ajustes: Map<String, Int> = emptyMap()
    ) {

        /**
         * Las filas que hay que correr esta pose en este lugar. Se busca el nombre exacto primero
         * y despues el prefijo mas largo, para que "sentado_" cubra las seis sentadas sin
         * escribirlas una por una.
         */
        fun ajuste(pose: String): Int {
            ajustes[pose]?.let { return it }
            var filas = 0
            var largo = -1
            for ((clave, valor) in ajustes) {
                if (pose.startsWith(clave) && clave.length > largo) {
                    largo = clave.length
                    filas = valor
                }
            }
            return filas
        }

        /** Si el lugar declara esa columna. Sirve para no dibujar fuera de lo que el lugar tiene. */
        fun tieneAncla(columna: Int): Boolean = anclas.contains(columna)
    }

    val TODOS: List<Lugar> = listOf(
        Lugar("Su pieza", LugarPieza.fondo, LugarPieza.frente, intArrayOf(24, 48),
            mapOf("recostado_perfil_dormir" to LugarPieza.AJUSTE_DORMIR)),
        Lugar("cocina", LugarCocina.fondo, LugarCocina.frente, intArrayOf(24, 40)),
        Lugar("terraza", LugarTerraza.fondo, LugarTerraza.frente, intArrayOf(24, 40, 48)),
        Lugar("comedor", LugarComedor.fondo, LugarComedor.frente, intArrayOf(24, 40)),
        Lugar("living", LugarLiving.fondo, LugarLiving.frente, intArrayOf(24, 40),
            mapOf("sentado_" to LugarLiving.AJUSTE_SENTADO)),
        Lugar("baño", LugarBano.fondo, LugarBano.frente, intArrayOf(32)),
        Lugar("Pasillo o entrada", LugarPasillo.fondo, LugarPasillo.frente, intArrayOf(16, 48)),
        Lugar("Calle o vereda", LugarCalle.fondo, LugarCalle.frente, intArrayOf(16, 32, 48)),
        Lugar("café", LugarCafe.fondo, LugarCafe.frente, intArrayOf(24, 40)),
        Lugar("micro", LugarMicro.fondo, LugarMicro.frente, intArrayOf(16, 24, 40)),
        Lugar("biblioteca", LugarBiblioteca.fondo, LugarBiblioteca.frente, intArrayOf(16, 24, 40)),
        Lugar("paradero del bus", LugarParadero.fondo, LugarParadero.frente, intArrayOf(24, 40)),
        Lugar("Patio o jardín", LugarPatio.fondo, LugarPatio.frente, intArrayOf(16, 32, 48)),
        Lugar("pasillo de la facultad", LugarPasilloFacultad.fondo, LugarPasilloFacultad.frente,
            intArrayOf(16, 48)),
        Lugar("laboratorio", LugarLaboratorio.fondo, LugarLaboratorio.frente, intArrayOf(24, 40)),
        Lugar("sala de clases", LugarSalaDeClases.fondo, LugarSalaDeClases.frente, intArrayOf(16, 40)),
        Lugar("azotea", LugarAzotea.fondo, LugarAzotea.frente, intArrayOf(24, 40)),
        Lugar("parque", LugarParque.fondo, LugarParque.frente, intArrayOf(16, 32, 48)),
        Lugar("plaza", LugarPlaza.fondo, LugarPlaza.frente, intArrayOf(16, 32, 48)),
        Lugar("librería", LugarLibreria.fondo, LugarLibreria.frente, intArrayOf(24, 40))
    )

    /** El lugar por su nombre de catalogo, o null si el nombre no es de la tabla. */
    fun de(nombre: String): Lugar? = TODOS.firstOrNull { it.nombre == nombre }

    /** El lugar, o Su pieza si el nombre no existe: la escena nunca se queda sin lugar. */
    fun deOSuPieza(nombre: String): Lugar = de(nombre) ?: TODOS[0]
}
