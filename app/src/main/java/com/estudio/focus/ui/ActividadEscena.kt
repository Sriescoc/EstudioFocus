package com.estudio.focus.ui

/**
 * EL MAPEO DE CUADROS DE UNA ACTIVIDAD, encima de [SpriteEscena].
 *
 * No es un segundo adaptador: el adaptador es [SpriteEscena], que traduce el sprite a pixeles,
 * resuelve la cadera del aliento, el parpadeo y la Z. Esto de aca solo resuelve otra cosa: una
 * actividad puede tener mas de un cuadro dibujado, y el motor pide el cuadro (0 a poses-1) y no
 * la pose del sprite.
 *
 * Con una pose fija el motor pide siempre 0 y la lista tiene un solo elemento. Con cuatro, como
 * las caminatas, el motor pide 0 a 3 y esta lista los traduce a las cuatro poses dibujadas. La
 * misma firma sirve para las dos, sin tocar el motor.
 *
 * Se mantiene aparte de [SpriteEscena] a proposito: ese archivo lo escribe el compositor y lo va
 * a seguir actualizando, y asi su version nueva se reemplaza tal cual sin perder esto.
 */
object ActividadEscena {

    /** El indice de la pose del sprite por su nombre, o -1 si no existe. */
    fun pose(nombre: String): Int = Sprite.POSE_NOMBRES.indexOf(nombre)

    /**
     * Una actividad de varias poses, en el orden en que el motor las va a pedir. Cada cuadro se
     * resuelve con [SpriteEscena], asi que la cadera, el parpadeo y la Z salen de alla.
     */
    fun personaje(nombres: List<String>): Personaje {
        val poses = IntArray(nombres.size) { pose(nombres[it]) }
        val cuadros = Array(poses.size) { SpriteEscena.personaje(poses[it]) }
        return object : Personaje {
            private fun cual(frame: Int): Personaje = cuadros[Math.floorMod(frame, cuadros.size)]

            override fun pixel(frame: Int, x: Int, y: Int, luz: Luz): Int =
                cual(frame).pixel(0, x, y, luz)

            override fun doblez(frame: Int): Int = cual(frame).doblez(0)

            override fun parpadeo(frame: Int, x: Int, y: Int): Int = cual(frame).parpadeo(0, x, y)

            override fun sueno(frame: Int, x: Int, y: Int): Int = cual(frame).sueno(0, x, y)
        }
    }

    /** Una actividad de una sola pose. */
    fun personajeDeUnaPose(nombre: String): Personaje = personaje(listOf(nombre))

    /** El prop de una actividad de varias poses, o null si ninguna lo lleva. */
    fun prop(nombres: List<String>): PropDePose? {
        val props = Array(nombres.size) { SpriteEscena.prop(pose(nombres[it])) }
        if (props.all { it == null }) return null
        return PropDePose { frame, x, y ->
            props[Math.floorMod(frame, props.size)]?.pixel(0, x, y) ?: 0
        }
    }
}
