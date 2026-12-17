package com.estudio.focus.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La comprobacion del ancla, para que la regla no dependa de acordarse de la columna 27.
 *
 * Tres cosas: que la cuenta este bien en un caso conocido, que las cuatro anclas de siempre
 * sirvan para las veintinueve poses, y que las poses anchas queden fuera del ancla 48, que es
 * justo el motivo por el que el catalogo no puede usarlas ahi.
 */
class CatalogoAnclasTest {

    @Test
    fun `la cuenta del ancla da lo mismo que la medicion a mano`() {
        // sentado_recto_leer ocupa las columnas 8 a 23 del sprite, 16 columnas de ancho.
        val leer = CatalogoAnclas.pose("sentado_recto_leer")
        assertEquals(8..23, CatalogoAnclas.envolvente(leer))
        // En el ancla 24 el contenido cae en 16 a 31, que es lo que se midio sobre el lienzo.
        assertEquals(16..31, CatalogoAnclas.enLienzo(leer, 24))
        // En el ancla 40 cae en 32 a 47, que es donde esta el asiento de la silla en Su pieza.
        assertEquals(32..47, CatalogoAnclas.enLienzo(leer, 40))
        assertTrue(CatalogoAnclas.cabe(leer, 24))
    }

    @Test
    fun `las cuatro anclas de siempre sirven para las veintinueve poses`() {
        assertEquals(29, Sprite.POSE_NOMBRES.size)
        for (ancla in intArrayOf(16, 24, 32, 40)) {
            for (pose in Sprite.POSE_NOMBRES.indices) {
                assertTrue(
                    CatalogoAnclas.motivo(pose, ancla),
                    CatalogoAnclas.cabe(pose, ancla)
                )
            }
        }
    }

    @Test
    fun `el ancla 48 no sirve para las poses anchas y el motivo lo dice`() {
        val anchas = listOf(
            "sentado_recto_ver_tele",
            "de_pie_frente_regar",
            "recostado_perfil_dormir",
            "recostado_perfil_mirar_celular"
        )
        for (nombre in anchas) {
            val pose = CatalogoAnclas.pose(nombre)
            assertTrue(nombre, pose >= 0)
            assertFalse(
                CatalogoAnclas.motivo(pose, 48),
                CatalogoAnclas.cabe(pose, 48)
            )
            // Las mismas poses si caben en el ancla 24, que es la que se usa para dormir.
            assertTrue(nombre, CatalogoAnclas.cabe(pose, 24))
        }
        // El dormir en el ancla 24: 10 a 38, entero sobre la cama.
        assertEquals(10..38, CatalogoAnclas.enLienzo(CatalogoAnclas.pose("recostado_perfil_dormir"), 24))
    }

    @Test
    fun `todas las poses son de 32 por 32, que es lo que el motor supone`() {
        for (pose in Sprite.POSE_NOMBRES.indices) {
            val filas = Sprite.POSES[pose]
            assertEquals(Sprite.POSE_NOMBRES[pose], 32, filas.size)
            for (fila in filas) assertEquals(Sprite.POSE_NOMBRES[pose], 32, fila.length)
        }
    }

    @Test
    fun `cada pose tiene su prop declarado y el indice no se sale`() {
        assertEquals(Sprite.POSE_NOMBRES.size, Sprite.MANOS.size)
        assertEquals(Sprite.POSE_NOMBRES.size, Sprite.ANCLAS.size)
        for (pose in Sprite.POSE_NOMBRES.indices) {
            val mano = Sprite.MANOS[pose]
            val ancla = Sprite.ANCLAS[pose]
            assertTrue(Sprite.POSE_NOMBRES[pose], mano[0] in 0..31 && mano[1] in 0..31)
            assertTrue(Sprite.POSE_NOMBRES[pose], ancla[0] in 0..31 && ancla[1] in 0..31)
        }
    }
}
