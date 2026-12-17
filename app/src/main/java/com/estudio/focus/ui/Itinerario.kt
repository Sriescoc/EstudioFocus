package com.estudio.focus.ui

import com.estudio.focus.logic.Phase

/**
 * LA TABLA DE TRAMO A LUGAR: que lugar, en que columna y con que pose, a cada hora del dia.
 *
 * Es la tabla del verificador, tal como la entrego (md5 c9ed3fb0), pasada a codigo sin cambiar un
 * minuto. Antes la escena no sabia donde estaba el personaje: dibujaba siempre Su pieza y sacaba
 * la pose de la fase del horario. Ahora el lugar, el ancla y la pose salen de aca.
 *
 * EL DIA TIENE SEIS FORMAS. Tres para dia de clases (A, B, C), dos para dia libre (D, E) y una
 * para el dia del examen (F). La forma se elige por el numero de dia del ano: modulo 3 en dia de
 * clases, modulo 2 en dia libre, y el 15 de enero siempre F. Es estable todo el dia y cambia de un
 * dia al otro.
 *
 * EL CORTE A LA MITAD. Cada tramo trae si, al cortarse la sesion, el personaje se queda en el
 * lugar o vuelve a Su pieza. Los transitos vuelven; las paradas se quedan. "Cortarse" es lo que la
 * app ya sabe: la sesion que se termino antes de tiempo, que es `Status.skipped`.
 *
 * LAS HORAS SON MINUTOS DESDE LAS CERO. 10:00 es 600. El tramo de las cero a la hora de despertar
 * no se repite: es la misma fila de dormir del final del dia, al otro lado de la medianoche, y por
 * eso el que pregunta antes de la primera fila recibe la ultima.
 */
object Itinerario {

    /** Un tramo: desde y hasta en minutos, el lugar, el ancla, la pose y si vuelve al cortarse. */
    class Tramo(
        val desde: Int,
        val hasta: Int,
        val lugar: String,
        val ancla: Int,
        val pose: String,
        val vuelve: Boolean
    )

    private fun t(desde: String, hasta: String, lugar: String, ancla: Int, pose: String,
                  vuelve: Boolean = false): Tramo =
        Tramo(minutos(desde), minutos(hasta), lugar, ancla, pose, vuelve)

    /** "10:30" a 630. Las 24:00 son 1440, el final del dia. */
    fun minutos(hora: String): Int {
        val dos = hora.split(":")
        return dos[0].toInt() * 60 + dos[1].toInt()
    }

    /** La forma del dia: A, B, C, D, E o F. */
    fun forma(diaDelAnio: Int, phase: Phase): String = when (phase) {
        Phase.EXAMEN -> "F"
        Phase.DOMINGO, Phase.FERIADO -> if (diaDelAnio % 2 == 0) "D" else "E"
        else -> when (diaDelAnio % 3) {
            0 -> "A"
            1 -> "B"
            else -> "C"
        }
    }

    /** Los tramos de una forma, en orden. */
    fun tramos(forma: String): List<Tramo> = when (forma) {
        "B" -> B
        "C" -> C
        "D" -> D
        "E" -> E
        "F" -> F
        else -> A
    }

    /** El tramo que le toca a ese minuto. Antes del primero, el ultimo: el que duerme. */
    fun tramo(forma: String, minuto: Int): Tramo {
        val lista = tramos(forma)
        for (uno in lista) if (minuto >= uno.desde && minuto < uno.hasta) return uno
        return lista[lista.size - 1]
    }

    // A · dia de escritorio (clases)
    private val A = listOf(
        t("10:00", "10:10", "Su pieza", 24, "recostado_frente_estirarse"),
        t("10:10", "10:30", "cocina", 40, "sentado_recto_comer"),
        t("10:30", "13:20", "Su pieza", 48, "sentado_recto_leer"),
        t("13:20", "14:00", "terraza", 48, "de_pie_frente_brazos_abiertos"),
        t("14:00", "16:00", "comedor", 40, "sentado_recto_comer"),
        t("16:00", "18:30", "Su pieza", 48, "sentado_activo_escribir"),
        t("18:30", "22:30", "living", 40, "sentado_recto_ver_tele"),
        t("22:30", "24:00", "Su pieza", 24, "recostado_perfil_dormir")
    )

    // B · dia de cafe y biblioteca (clases)
    private val B = listOf(
        t("10:00", "10:10", "Su pieza", 24, "recostado_frente_estirarse"),
        t("10:10", "10:20", "baño", 32, "de_pie_frente_mano_a_la_cara"),
        t("10:20", "10:30", "cocina", 40, "sentado_recto_comer"),
        t("10:30", "13:20", "Su pieza", 48, "sentado_recto_leer"),
        t("13:20", "13:30", "Pasillo o entrada", 16, "caminando_perfil_caminar", true),
        t("13:30", "13:35", "Calle o vereda", 16, "caminando_perfil_caminar", true),
        t("13:35", "14:40", "café", 40, "sentado_recto_leer"),
        t("14:40", "14:50", "Calle o vereda", 16, "caminando_perfil_caminar", true),
        t("14:50", "15:00", "micro", 16, "de_pie_perfil_mano_arriba", true),
        t("15:00", "18:30", "biblioteca", 40, "sentado_recto_leer"),
        t("18:30", "19:00", "micro", 16, "de_pie_perfil_mano_arriba", true),
        t("19:00", "22:30", "living", 40, "sentado_recto_ver_tele"),
        t("22:30", "24:00", "Su pieza", 24, "recostado_perfil_dormir")
    )

    // C · dia de facultad (clases)
    private val C = listOf(
        t("10:00", "10:10", "Su pieza", 24, "recostado_frente_estirarse"),
        t("10:10", "10:20", "baño", 32, "de_pie_frente_mano_a_la_cara"),
        t("10:20", "10:30", "cocina", 40, "sentado_recto_comer"),
        t("10:30", "13:20", "Su pieza", 48, "sentado_activo_escribir"),
        t("13:20", "13:30", "Pasillo o entrada", 16, "caminando_perfil_caminar", true),
        t("13:30", "13:40", "paradero del bus", 24, "caminando_perfil_caminar", true),
        t("13:40", "13:50", "micro", 16, "de_pie_perfil_mano_arriba", true),
        t("13:50", "15:00", "Patio o jardín", 32, "sentado_recto_comer"),
        t("15:00", "15:10", "pasillo de la facultad", 16, "caminando_perfil_caminar", true),
        t("15:10", "15:50", "laboratorio", 24, "de_pie_perfil_esperando"),
        t("15:50", "16:00", "pasillo de la facultad", 16, "caminando_perfil_caminar", true),
        t("16:00", "18:30", "sala de clases", 16, "sentado_activo_escribir"),
        t("18:30", "18:45", "pasillo de la facultad", 16, "caminando_perfil_caminar", true),
        t("18:45", "19:00", "micro", 16, "de_pie_perfil_mano_arriba", true),
        t("19:00", "22:30", "living", 40, "sentado_recto_ver_tele"),
        t("22:30", "24:00", "Su pieza", 24, "recostado_perfil_dormir")
    )

    // D · domingo
    private val D = listOf(
        t("09:00", "09:10", "Su pieza", 24, "recostado_frente_estirarse"),
        t("09:10", "10:30", "cocina", 40, "sentado_recto_comer"),
        t("10:30", "11:10", "azotea", 40, "de_pie_frente_regar"),
        t("11:10", "13:00", "living", 40, "sentado_recto_ver_tele"),
        t("13:00", "14:30", "comedor", 40, "sentado_recto_comer"),
        t("14:30", "14:45", "Pasillo o entrada", 16, "caminando_perfil_caminar", true),
        t("14:45", "15:00", "Calle o vereda", 16, "caminando_perfil_caminar", true),
        t("15:00", "17:30", "parque", 16, "caminando_frente_caminar"),
        t("17:30", "18:00", "Calle o vereda", 16, "caminando_perfil_caminar", true),
        t("18:00", "22:00", "living", 40, "sentado_recto_ver_tele"),
        t("22:00", "24:00", "Su pieza", 24, "recostado_perfil_dormir")
    )

    // E · feriado
    private val E = listOf(
        t("09:30", "09:40", "Su pieza", 24, "recostado_frente_estirarse"),
        t("09:40", "10:30", "cocina", 40, "sentado_recto_comer"),
        t("10:30", "13:00", "living", 40, "sentado_recto_ver_tele"),
        t("13:00", "14:30", "comedor", 40, "sentado_recto_comer"),
        t("14:30", "14:50", "micro", 16, "de_pie_perfil_mano_arriba", true),
        t("14:50", "15:50", "plaza", 16, "caminando_frente_caminar"),
        t("15:50", "16:50", "café", 40, "sentado_recto_leer"),
        t("16:50", "17:30", "librería", 40, "sentado_recto_leer"),
        t("17:30", "17:50", "micro", 16, "de_pie_perfil_mano_arriba", true),
        t("17:50", "22:00", "living", 40, "sentado_recto_ver_tele"),
        t("22:00", "24:00", "Su pieza", 24, "recostado_perfil_dormir")
    )

    // F · examen, 15 de enero
    private val F = listOf(
        t("07:00", "07:10", "Su pieza", 24, "recostado_frente_estirarse"),
        t("07:10", "09:00", "cocina", 40, "sentado_recto_comer"),
        t("09:00", "13:00", "Su pieza", 48, "sentado_activo_escribir"),
        t("13:00", "14:00", "comedor", 40, "sentado_recto_comer"),
        t("14:00", "16:00", "Su pieza", 48, "sentado_activo_escribir"),
        t("16:00", "22:00", "living", 24, "de_pie_frente_esperando"),
        t("22:00", "24:00", "Su pieza", 24, "recostado_perfil_dormir")
    )
}
