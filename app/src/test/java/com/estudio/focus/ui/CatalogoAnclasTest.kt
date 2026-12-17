package com.estudio.focus.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La comprobacion del ancla, para que la regla no dependa de acordarse de la columna 27.
 *
 * Cuatro cosas: que la cuenta este bien en un caso conocido, que toda pose quepa al menos en un
 * ancla y que las que no caben en alguna esten declaradas con su motivo, que las poses anchas
 * queden fuera del ancla 48, y que los arrays por pose midan lo mismo y sus indices no se salgan.
 *
 * Desde que el sprite crecio a 61 poses, la lista de las que no entran en el ancla 48 se declara
 * a mano: si aparece una pose nueva en esa lista es que el dibujante la hizo mas ancha, y se
 * agrega aca con su razon en vez de aflojar la comprobacion.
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
    fun `cada pose cabe en al menos un ancla y las que no caben estan declaradas`() {
        // Las seis que no entran en el ancla 48: las cuatro de 21 de ancho y las dos acostadas
        // de 29. Con el ancla 48 se corren 32 columnas y se salen por la derecha.
        val anchas = setOf(
            "sentado_recto_ver_tele",
            "de_pie_frente_regar",
            "recostado_perfil_dormir",
            "recostado_perfil_mirar_celular",
            "recostado_perfil_leer",
            "recostado_perfil_ver_tele",
        )
        for (pose in Sprite.POSE_NOMBRES.indices) {
            val nombre = Sprite.POSE_NOMBRES[pose]
            val caben = CatalogoAnclas.ANCLAS.filter { CatalogoAnclas.cabe(pose, it) }
            assertTrue("$nombre no cabe en ninguna ancla", caben.isNotEmpty())
            if (nombre in anchas) {
                assertFalse(
                    "$nombre ahora si cabe en el ancla 48: sacala de la lista de anchas",
                    CatalogoAnclas.cabe(pose, 48)
                )
            }
        }
        // La de estirarse mide 31 de ancho y tampoco entra en el ancla 16, pero si en la 24.
        val estirarse = CatalogoAnclas.pose("recostado_frente_estirarse")
        assertTrue(estirarse >= 0)
        assertFalse(CatalogoAnclas.motivo(estirarse, 16), CatalogoAnclas.cabe(estirarse, 16))
        assertTrue(CatalogoAnclas.cabe(estirarse, 24))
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
        val poses = Sprite.POSE_NOMBRES.size
        assertEquals(poses, Sprite.MANOS.size)
        assertEquals(poses, Sprite.ANCLAS.size)
        assertEquals(poses, Sprite.ANCLAS_POR_PROP.size)
        assertEquals(poses, Sprite.SITIO_ANCLA.size)
        assertEquals(poses, Sprite.PROP_DE_POSE.size)
        for (pose in Sprite.POSE_NOMBRES.indices) {
            val nombre = Sprite.POSE_NOMBRES[pose]
            val mano = Sprite.MANOS[pose]
            val ancla = Sprite.ANCLAS[pose]
            assertTrue(nombre, mano[0] in 0..31 && mano[1] in 0..31)
            assertTrue(nombre, ancla[0] in 0..31 && ancla[1] in 0..31)
            val variante = Sprite.PROP_DE_POSE[pose]
            if (variante.isNotEmpty()) {
                assertNotNull(
                    "$nombre declara el prop $variante y ese dibujo no esta en el sprite",
                    Sprite.variantePorNombre(variante)
                )
            }
        }
    }

    @Test
    fun `el ancla del prop manda sobre la de la pose, y sin entrada cae en la de la pose`() {
        // sentado_recto_comer lleva plato y taza: el plato tiene la de la pose y la taza todavia
        // no tiene entrada propia, asi que las dos tienen que resolver a la de ANCLAS sin fallar.
        val comer = CatalogoAnclas.pose("sentado_recto_comer")
        assertTrue(comer >= 0)
        assertArrayEquals(Sprite.ANCLAS[comer], Sprite.anclaDe(comer, "plato"))
        assertArrayEquals(Sprite.ANCLAS[comer], Sprite.anclaDe(comer, "taza"))
        // Una pose fuera de rango no revienta: devuelve (0, 0) y el que llama decide.
        assertArrayEquals(intArrayOf(0, 0), Sprite.anclaDe(9999, "plato"))
    }
}
