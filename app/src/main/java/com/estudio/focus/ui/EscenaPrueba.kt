package com.estudio.focus.ui

/**
 * ---------------------------------------------------------------------------------------
 * UNA ESCENA DE PRUEBA, SOLO PARA MEDIR EL ENCUADRE
 * ---------------------------------------------------------------------------------------
 * ANDAMIO. Esto no es contenido y no se queda: es un fondo y un personaje de relleno para poder
 * medir el lienzo sin depender del dibujo. El lugar de verdad es [LugarPieza] y el personaje de
 * verdad es [PersonajeSprite]; este archivo solo se usa con `--es escena andamio`.
 *
 * CONDICION DE BORRADO: se borra cuando la medicion del encuadre quede firmada, o sea cuando el
 * heroe de Hoy muestre el lienzo a 16 px por celda, el personaje entero con los pies en la linea
 * de piso y 47,3 filas visibles, medido sobre la captura y no sobre la cuenta. Si este archivo
 * sigue aca despues de eso, se borra igual: no tiene otra funcion.
 *
 * Lo que prueba, y es lo unico que prueba: que el lienzo de 61 x 72 celdas se dibuja a 16 px por
 * celda en este telefono, que en Hoy se ven 47,3 filas, que la linea de piso cae a 278,3 dp del
 * borde superior del heroe, y que el personaje de 32 celdas mide 512 px = 195 dp.
 *
 * El personaje de relleno tiene la forma de una persona (cabeza, torso, dos piernas) para que se
 * pueda ver a simple vista si entra entero o si se le cortan los pies. No es el sprite.
 */
object EscenaPrueba {

    // ---------------------------------------------------------------- el fondo (pasada 1)

    /** Pared, ventana, cama a la izquierda y escritorio a la derecha. Un cuarto, en bloques. */
    val fondo = Capa { x, y ->
        when {
            // Piso: de la linea de piso para abajo.
            y >= Lienzo.FILA_PISO -> PaletaEscena.PISO
            // Zocalo: dos filas de madera pegadas al piso.
            y >= Lienzo.FILA_PISO - 2 -> PaletaEscena.MADERA
            // Ventana: cielo con marco de madera.
            y in 5..17 && x in 9..23 -> {
                val marco = x == 9 || x == 23 || y == 5 || y == 17 || x == 16 || y == 11
                if (marco) PaletaEscena.MADERA else PaletaEscena.CIELO
            }
            // Cama a la izquierda: respaldo alto y colchon.
            y in 34..57 && x in 1..19 -> {
                when {
                    x == 1 || x == 19 || y == 34 -> PaletaEscena.MADERA
                    y >= 47 -> PaletaEscena.TELA
                    else -> PaletaEscena.PARED_SOM
                }
            }
            // Escritorio a la derecha: tapa y patas.
            y in 45..46 && x in 34..58 -> PaletaEscena.MADERA
            y in 47..57 && (x == 35 || x == 57) -> PaletaEscena.MADERA
            // Estanteria arriba a la derecha.
            y in 2..4 && x in 38..57 -> PaletaEscena.MADERA
            else -> PaletaEscena.PARED
        }
    }

    // ---------------------------------------------------------------- los props (pasada 2)

    /** Un libro sobre el escritorio y una lampara encendida: la mancha de luz del piso. */
    val props = Capa { x, y ->
        when {
            y in 42..44 && x in 40..47 -> PaletaEscena.TELA
            y in 30..33 && x in 52..54 -> PaletaEscena.LUZ
            y in 34..44 && x == 53 -> PaletaEscena.METAL
            y in 56..57 && x in 44..56 -> PaletaEscena.LUZ
            else -> PaletaEscena.NADA
        }
    }

    // ---------------------------------------------------------------- el frente (pasada 5)

    /** Nada tapa al personaje todavia. Existe para que la pasada este cableada. */
    val frente = Capa { _, _ -> PaletaEscena.NADA }

    // ---------------------------------------------------------------- el personaje

    /**
     * Personaje de relleno: cabeza, torso, dos piernas y dos brazos, en una cuadricula de 32 x 32
     * con los pies en la fila 31. No es el sprite y no pretende serlo.
     */
    val personaje = Personaje { _, x, y, _ ->
        val piel = 0xFFE8C39E.toInt()
        val pelo = 0xFF2A2F3A.toInt()
        val ropa = 0xFF3E5C86.toInt()
        val zapatos = 0xFF1B1F28.toInt()
        when {
            // Cabeza: filas 2 a 10, columnas 11 a 20.
            y in 2..10 && x in 11..20 -> if (y <= 4) pelo else piel
            // Cuello.
            y in 11..12 && x in 14..17 -> piel
            // Torso: filas 13 a 22.
            y in 13..22 && x in 10..21 -> ropa
            // Brazos pegados al cuerpo.
            y in 14..21 && (x == 9 || x == 22) -> ropa
            // Manos.
            y == 22 && (x == 9 || x == 22) -> piel
            // Piernas: filas 23 a 29.
            y in 23..29 && (x in 12..15 || x in 16..19) -> ropa
            // Zapatos: filas 30 y 31, que es donde apoya.
            y in 30..31 && (x in 11..15 || x in 16..20) -> zapatos
            else -> 0
        }
    }
}
