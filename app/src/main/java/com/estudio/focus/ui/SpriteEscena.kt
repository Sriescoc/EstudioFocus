package com.estudio.focus.ui

/**
 * EL ADAPTADOR entre el sprite del personaje y el motor de la escena.
 *
 * Contrato que hay que respetar, y que se descubre tarde si no está escrito:
 *
 *  - El motor le pasa a TODOS los métodos de [Personaje] y de [PropDePose] el ÍNDICE DE POSE
 *    DE LA ACTIVIDAD, de 0 a poses-1, NO el índice de la pose del sprite. Con poses = 1 ese
 *    índice es siempre 0, así que el adaptador lo IGNORA y usa la pose que le tocó a la escena.
 *    Con poses = 4, como en las caminatas, el motor pide 0 a 3 y el adaptador los mapea a los
 *    cuatro cuadros dibujados. Es la misma firma para una pose fija y para cuatro.
 *
 *  - La luz NO cambia los colores del personaje: la paleta del sprite es fija y la del mundo
 *    tiene tres tablas. Está así por decisión, no por olvido, pero quiere decir que de noche el
 *    personaje se ve igual que de día. Si algún día se quiere que cambie, la tabla va acá.
 *
 *  - El doblez del aliento es la cadera declarada en el sprite, 21 en las 26 poses de pie y
 *    sentadas. En las dos recostadas el sprite declara 0 porque no doblan de pie, pero el
 *    aliento igual las tiene que mover: ahí devolvemos 27, que es donde el pecho termina y
 *    empiezan las piernas, medido sobre la pose. En el salto devuelve 0 y el motor traslada
 *    el cuerpo entero.
 *
 *  - El parpadeo solo se aplica en las poses donde TODAS las celdas de índice 5 caen en una
 *    sola fila: son 27 de las 29. Las otras dos no parpadean, y por razones distintas:
 *    recostado_perfil_dormir tiene 14 celdas de índice 5 y 10 son la Z, y caminando_espaldas
 *    no tiene ninguna porque va de espaldas. Pintar por paleta en dormir le borraría media Z.
 *
 *  - La Z sale del cuerpo y va en su propia capa, si no se vería dos veces.
 */
object SpriteEscena {

    private const val LADO = Sprite.ANCHO

    /**
     * Poses que NO parpadean aunque tengan ojos dibujados. Es una tabla con su razón y no una
     * regla: en dormir los ojos ya están dibujados cerrados, y pintarlos de piel cada 3 s los
     * borraría. La alternativa era adivinar por forma, y una forma que se cumple en 28 poses y
     * falla en una no es una regla, es una excepción disfrazada.
     */
    private val NO_PARPADEA = setOf("recostado_perfil_dormir")

    private fun caracter(pose: Int, x: Int, y: Int): Char = Sprite.POSES[pose][y][x]

    private fun esPiel(c: Char): Boolean = c == '1' || c == '2'

    /**
     * LA Z SE RECONOCE POR TAMAÑO DE COMPONENTE, no por fila ni por caja.
     *
     * Las celdas de índice 5 son los ojos y, en la pose donde duerme, además la Z. Probé dos
     * reglas antes y las dos rompían la Z: por fila única quedaba afuera la fila 23, que
     * comparte fila con la cara, y por caja de piel entraban tres celdas que quedan sobre la
     * mano. La que funciona es la conectividad: los ojos son grupos de 1 o 2 celdas y la Z es
     * un solo grupo de 10. Con vecindad de 8, un grupo de 5 o más celdas es la Z y el resto
     * son ojos. Medido: dormir da un grupo de 10 y dos de 2; la recostada despierta da dos de
     * 2 y ningún grupo grande; las 27 restantes dan grupos de 1 o 2.
     */
    private val esZ: Array<BooleanArray> = Array(Sprite.POSES.size) { pose ->
        val marca = BooleanArray(LADO * LADO)
        val visto = BooleanArray(LADO * LADO)
        val pila = IntArray(LADO * LADO)
        for (y in 0 until LADO) for (x in 0 until LADO) {
            val inicio = y * LADO + x
            if (visto[inicio] || caracter(pose, x, y) != '5') continue
            var tope = 0
            pila[tope++] = inicio
            visto[inicio] = true
            val grupo = ArrayList<Int>()
            while (tope > 0) {
                val c = pila[--tope]
                grupo.add(c)
                val cx = c % LADO
                val cy = c / LADO
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = cx + dx
                    val ny = cy + dy
                    if (nx < 0 || ny < 0 || nx >= LADO || ny >= LADO) continue
                    val n = ny * LADO + nx
                    if (visto[n] || caracter(pose, nx, ny) != '5') continue
                    visto[n] = true
                    pila[tope++] = n
                }
            }
            if (grupo.size >= 5) for (c in grupo) marca[c] = true
        }
        marca
    }

    /** Las celdas que se pintan de piel al parpadear. Vacío = esa pose no parpadea. */
    private val ojos: Array<BooleanArray> = Array(Sprite.POSES.size) { pose ->
        val m = BooleanArray(LADO * LADO)
        if (Sprite.POSE_NOMBRES[pose] !in NO_PARPADEA) {
            for (y in 0 until LADO) for (x in 0 until LADO) {
                if (caracter(pose, x, y) == '5' && !esZ[pose][y * LADO + x]) m[y * LADO + x] = true
            }
        }
        m
    }

    /** Las celdas de la Z: el grupo grande de índice 5. */
    private val sueno: Array<BooleanArray> = Array(Sprite.POSES.size) { pose -> esZ[pose] }

    private fun color(c: Char): Int = if (c == '0') 0 else Sprite.PALETA[c.digitToInt(36)]

    /** El personaje de una pose del sprite, listo para setEscena. */
    fun personaje(pose: Int): Personaje = object : Personaje {
        override fun pixel(frame: Int, x: Int, y: Int, luz: Luz): Int =
            if (sueno[pose][y * LADO + x]) 0 else color(caracter(pose, x, y))

        override fun doblez(frame: Int): Int {
            val cadera = Sprite.CADERA[pose]
            return if (cadera > 0) cadera else 27
        }

        override fun parpadeo(frame: Int, x: Int, y: Int): Int =
            if (ojos[pose][y * LADO + x]) Sprite.PALETA[1] else 0

        override fun sueno(frame: Int, x: Int, y: Int): Int =
            if (sueno[pose][y * LADO + x]) Sprite.PALETA[5] else 0
    }

    /**
     * El prop de una pose, en su propia capa y en la rejilla del cuerpo: el sprite declara la
     * mano donde apoya y la celda del prop que cae en esa mano, así que el prop se dibuja en
     * (MANOS - ANCLAS). Null si la pose no lleva prop.
     */
    fun prop(pose: Int): PropDePose? {
        val filas = Sprite.varianteDePose(pose) ?: return null
        if (filas.isEmpty()) return null
        val mano = Sprite.MANOS[pose]
        val ancla = Sprite.ANCLAS[pose]
        return PropDePose { _, x, y ->
            val px = x - mano[0] + ancla[0]
            val py = y - mano[1] + ancla[1]
            if (py < 0 || py >= filas.size) 0
            else {
                val fila = filas[py]
                if (px < 0 || px >= fila.length) 0 else color(fila[px])
            }
        }
    }

    /** El color del ojo cerrado en esa celda, o 0. Para contar y para probar desde afuera. */
    fun parpadeo(pose: Int, x: Int, y: Int): Int = if (ojos[pose][y * LADO + x]) Sprite.PALETA[1] else 0

    /** true si esa pose tiene alguna celda de ojo, o sea si puede parpadear. */
    fun parpadea(pose: Int): Boolean = ojos[pose].any { it }

    /** Cuántas celdas tiene la Z en esa pose. Cero en todas menos en la que duerme. */
    fun celdasDeSueno(pose: Int): Int = sueno[pose].count { it }
}
