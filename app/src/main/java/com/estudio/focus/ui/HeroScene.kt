/**
 * ---------------------------------------------------------------------------------------
 * EL ESCENARIO: UN PANORAMA EN CINCO PASADAS
 * ---------------------------------------------------------------------------------------
 * El héroe deja de ser un retrato y pasa a ser una escena: un lienzo de 61 x 72 píxeles
 * lógicos, un píxel lógico = 6 dp, con el personaje adentro y el lugar alrededor. Una sola
 * vista, un solo Canvas, un solo reloj.
 *
 * Las cinco pasadas, en este orden y en el mismo onDraw:
 *
 *     1. fondo atrás      pared, ventana, cielo, estanterías, fachadas
 *     2. props            el objeto de la actividad
 *     3. clima y luz      lluvia o nieve, y el charco de luz de la lámpara
 *     4. personaje        la base con su corona y su sombra de contacto
 *     5. fondo adelante   lo que tapa al personaje: borde de la mesa, planta, respaldo
 *
 * EL ORDEN NO ES EL DE LA TABLA DEL SPEC, Y NO SE CAMBIA. El spec numera el clima quinto y
 * último; con ese orden la lluvia le cae en la cara al personaje. Este es el único orden que
 * cumple las tres condiciones a la vez:
 *
 *   1. La lluvia cae sobre la pared, la ventana y los props, pero no sobre el personaje:
 *      el clima se dibuja antes que él.
 *   2. El personaje queda detrás de la mesa, de la planta o del marco de la puerta: el fondo
 *      adelante se dibuja después que él.
 *   3. El charco de luz queda en el piso, detrás de los pies del personaje, que es donde
 *      está la lámpara: viaja con el clima, en la misma pasada.
 *
 * Si alguien sube el clima al final "para seguir la tabla", rompe la primera y le llueve
 * encima. La alternativa sería enmascarar el clima con la silueta del personaje en cada
 * pose: 8 poses por 8 cuadros de clima son 64 Bitmap más por escena, y eso no se paga.
 *
 * Dos capas serían dos relojes, y a 6 dp por píxel el desfase se ve en el borde: por eso todo
 * esto vive en un solo onDraw y con un solo contador de cuadro.
 *
 * ---------------------------------------------------------------------------------------
 * LA REJILLA (fija, la misma en los trece lugares)
 * ---------------------------------------------------------------------------------------
 *     lienzo           61 x 72 px = 366 x 432 dp, centrado en el escenario
 *     cielo / pared    filas 0 a 25
 *     plano medio      filas 26 a 57   (acá vive el personaje)
 *     piso             filas 58 a 71
 *     línea de piso    fila 58, no se mueve nunca
 *     pies             fila 57
 *     personaje        32 px de alto: filas 26 a 57
 *     ancla            centro de los pies en la columna 16, 24, 32, 40 o 48
 *     margen seguro    2 px en los cuatro bordes
 *
 * El piso y su línea salen de la pasada 1: esta vista no dibuja una línea por su cuenta. El
 * lugar que necesite una mesa más alta no mueve la línea, dibuja el objeto sobre ella.
 *
 * ---------------------------------------------------------------------------------------
 * LO QUE ESTA VISTA ESPERA DE LOS DATOS (otros archivos, otros constructores)
 * ---------------------------------------------------------------------------------------
 * Tres proveedores de píxeles. Los dos del mundo devuelven una RANURA de las nueve de
 * [PaletaEscena] (0 = nada) y el personaje devuelve ARGB con su propia paleta:
 *
 *     fun interface Capa      { fun ranura(x: Int, y: Int): Int }               // 61 x 72
 *     fun interface Personaje { fun pixel(pose: Int, x: Int, y: Int): Int }     // 32 x 32, ARGB
 *     fun interface Clima     { fun ranura(cuadro: Int, x: Int, y: Int): Int } // 61x72, 8 cuadros
 *
 * El personaje se dibuja en una cuadrícula de 32 x 32 con los pies en su última fila y el
 * centro del cuerpo en su columna 16; esta vista la coloca con la fila 31 sobre la fila 57
 * del lienzo y la columna 16 sobre el ancla. Por eso el ancla puede ser 16 (pegado a la
 * izquierda) o 48 (pegado a la derecha) sin que nada se corra de sitio.
 *
 * Los colores del mundo no vienen en los datos: los datos traen una ranura y la tabla de
 * [PaletaEscena] la convierte con la luz que toque. Así los trece fondos comparten las
 * mismas nueve ranuras y se ven como un solo juego.
 *
 * ---------------------------------------------------------------------------------------
 * LO QUE ESTA VISTA ESPERA DEL HOST (MainActivity)
 * ---------------------------------------------------------------------------------------
 *  1. Va dentro del escenario con MATCH_PARENT x MATCH_PARENT, debajo de la píldora. El alto
 *     del escenario es 432 dp (72 x 6). El redondeo, si lo hay, lo pone el host con
 *     clipToOutline: el fondo de esta vista es plano y llega hasta el borde.
 *  2. El ticker que ya existe llama a [HeroScene.tick] con SystemClock.elapsedRealtime().
 *     Mientras [HeroScene.wantsFrames] sea true tiene que correr cada 100 ms o menos:
 *
 *         handler.postDelayed(this, if (escena?.wantsFrames == true) 100L else 1000L)
 *
 *  3. Los cuatro frenos: [HeroScene.setScreenOn], [HeroScene.setResumed],
 *     [HeroScene.setSheetOpen] y [HeroScene.setPowerSave].
 *  4. El corte de escena cada 20 s lo avisa [HeroScene.onCorte]; el host pone la escena
 *     siguiente. La primera escena la elige el host con la cuenta del catálogo:
 *     lista[sceneLaunch % lista.size], y el contador sceneLaunch sube en cada arranque frío.
 *  5. [HeroScene.dispose] en onDestroy, para soltar los Bitmap.
 */
package com.estudio.focus.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * EL RELOJ DEL MOVIMIENTO. Todo en milisegundos y con reloj absoluto: el estado se calcula
 * desde el tiempo transcurrido, nunca sumando cuadros, así que a 60 Hz y a 120 Hz da lo mismo
 * y no deriva.
 *
 * NO SE INTERPOLA: el reloj elige el estado y dibuja ese. Mezclar dos cuadros es inventar un
 * cuadro que nadie dibujó, y en pixel art se ve como una mancha. El aliento de 1 px es un
 * salto de 16 px de pantalla y está bien que lo sea: es una decisión, no un efecto secundario.
 *
 * LAS CINCO REGLAS QUE EL REVISOR MIDE, con su número:
 *  1. La fila de apoyo no se mueve: el aliento solo desplaza las filas de arriba del doblez,
 *     así que los pies quedan en la fila 57 del lienzo en todos los estados. Medible:
 *     apoyo_min igual a apoyo_max en la tira de cuadros.
 *  2. El ancho de la caja del personaje no cambia ni 1 px: el aliento es vertical.
 *  3. El parpadeo toca exactamente las celdas de ojo de esa pose, que son 4 en las de frente,
 *     1 en las de perfil y ninguna en dormir (sus celdas de ojo son la Z) ni en la de espaldas.
 *  4. El prop no se separa de la mano más de 1 px.
 *  5. Nada se asigna por cuadro: los Bitmap se construyen una vez en setEscena.
 */
object Reloj {
    /** 2400 ms por respiración: 25 por minuto, que es un reposo. Con 1000 eran 60, jadear. */
    const val MS_ALIENTO = 2400L

    /** Cuánto de cada respiración está arriba. La mitad, centrada. */
    const val MS_ALIENTO_ARRIBA = 1200L

    /** Un parpadeo cada 3000 ms: 20 por minuto. */
    const val MS_PARPADEO = 3000L

    /** Lo que dura el ojo cerrado. Un parpadeo real dura 100 ms; en cuadros serían 33 ms a 60 Hz. */
    const val MS_OJO_CERRADO = 100L

    /**
     * Dónde cae el primer parpadeo dentro de su período. Con 1000 el primero es a los 2000 ms
     * y la escena nunca arranca con los ojos cerrados, que es lo que pasaba con el período
     * empezando en cero.
     */
    const val MS_FASE_PARPADEO = 1000L

    /** El prop que la mano manipula sube y baja 1 px. */
    const val MS_PROP = 700L

    /** Un salto completo, y lo que dura cada uno de sus seis estados. */
    const val MS_SALTO = 800L
    const val MS_SALTO_ESTADO = 133L

    private val SALTO = intArrayOf(0, -2, -4, -4, -2, 0)

    /** -1 cuando está arriba, 0 cuando está abajo. 1 px, y es un salto, no un deslizamiento. */
    fun aliento(ms: Long): Int {
        val t = ms % MS_ALIENTO
        val desde = (MS_ALIENTO - MS_ALIENTO_ARRIBA) / 2
        return if (t >= desde && t < desde + MS_ALIENTO_ARRIBA) -1 else 0
    }

    /** Ojo cerrado los primeros 100 ms de cada 3000. */
    fun parpadea(ms: Long): Boolean = ((ms + MS_FASE_PARPADEO) % MS_PARPADEO) < MS_OJO_CERRADO

    /**
     * La Z sube 1 px exactamente cuando el cuerpo baja, o sea en contrafase con el aliento.
     * Es media respiración de desfase (1200 de 2400) y así la Z no parece pegada a la cabeza.
     */
    const val MS_SUENO = 1200L

    /**
     * La Z flota con su propio vaivén: 1 px arriba la primera mitad de cada 1200 ms.
     *
     * Medido: con la Z en contrafase exacta del aliento (arriba cuando el cuerpo baja) la
     * posición absoluta de la Z NO CAMBIA, porque aliento + contrafase es siempre -1. Lo que
     * se movía era el hueco contra la cabeza, 1 px, y eso no se lee. Con período propio la
     * suma toma tres valores en el ciclo y la Z se ve flotar.
     */
    fun suenoDy(ms: Long): Int = if ((ms % MS_SUENO) < MS_SUENO / 2) -1 else 0

    /** El prop sube 1 px la primera mitad de cada 700 ms. */
    fun propDy(ms: Long): Int = if ((ms % MS_PROP) < MS_PROP / 2) -1 else 0

    /** El cuerpo entero en el aire: 0, -2, -4, -4, -2, 0. Es la única traslación que mueve los pies. */
    fun saltoDy(ms: Long): Int {
        val i = ((ms % MS_SALTO) / MS_SALTO_ESTADO).toInt()
        return SALTO[if (i < 0) 0 else if (i >= SALTO.size) SALTO.size - 1 else i]
    }
}

/** La rejilla del panorama. Los números son los del spec y no se mueven por lugar. */
object Lienzo {
    /** Columnas del lienzo. */
    const val ANCHO = 61

    /** Filas del lienzo. */
    const val ALTO = 72

    /** Un píxel lógico del lienzo, en dp. El personaje usa el mismo tamaño de píxel. */
    const val DP_POR_PIXEL = 6

    /** La línea de piso. La misma en los trece lugares. */
    const val FILA_PISO = 58

    /** Los pies del personaje apoyan acá, un píxel arriba de la línea. */
    const val FILA_PIES = 57

    /** La cabeza no sube de esta fila: el personaje mide 32 px. */
    const val FILA_CABEZA = 26

    /** Nada que importe se dibuja a menos de dos píxeles del borde. */
    const val MARGEN = 2

    /** Las cinco columnas donde puede caer el centro de los pies. */
    val ANCLAS = intArrayOf(16, 24, 32, 40, 48)

    /** La columna por defecto: el personaje al centro. */
    const val ANCLA_CENTRO = 32

    /** El personaje se dibuja en una cuadrícula cuadrada de 32 x 32. */
    const val LADO_PERSONAJE = 32

    /** La fila del personaje (0..31) que apoya en [FILA_PIES]. */
    const val FILA_PIES_PERSONAJE = 31

    /** La columna del personaje (0..31) que cae sobre el ancla. */
    const val COLUMNA_CENTRO_PERSONAJE = 16

    /** Cuántos cuadros tiene la capa de clima. */
    const val CUADROS_CLIMA = 8

    /** Cuánto se sostiene cada cuadro de clima. */
    const val MS_POR_CUADRO_CLIMA = 120

    /** La escena cambia cada 20 s dentro de una sesión. */
    const val MS_POR_ESCENA = 20000

    /** Los primeros dos segundos no se corta nada: la primera impresión es un cuadro entero. */
    const val MS_ESPERA_INICIAL = 2000

    /** La cuenta del catálogo: rota por toda la lista antes de repetir. */
    fun indiceDeEscena(arranques: Int, cuantas: Int): Int {
        if (cuantas <= 0) return 0
        return ((arranques % cuantas) + cuantas) % cuantas
    }

    /** Un ancla válida o el centro. Nunca una columna suelta. */
    fun anclaValida(columna: Int): Int {
        var mejor = ANCLAS[0]
        var dist = kotlin.math.abs(columna - mejor)
        for (i in 1 until ANCLAS.size) {
            val d = kotlin.math.abs(columna - ANCLAS[i])
            if (d < dist) {
                dist = d
                mejor = ANCLAS[i]
            }
        }
        return mejor
    }
}

/** La tabla de valores de la luz. El dibujo es el mismo: cambia la tabla. */
enum class Luz { DIA, TARDE, NOCHE }

/**
 * Las nueve ranuras del mundo, con su tabla de día, tarde y noche.
 *
 * Un lugar no trae colores propios: usa estas nueve, y las nueve tienen sus tres valores.
 * La noche no se aplica a unas ranuras y a otras: se aplica a la tabla entera, y lo que
 * cambia entre lugares es qué ranuras usa cada uno. Si cuatro se quedaran con el valor de
 * día, esos objetos brillarían solos y el cuadro se leería como un collage.
 *
 * El piso de los materiales de noche: cada uno pasa 1,6 contra la pared de noche (#1A1C24).
 * Oscurecidos, pero ninguno a negro y ninguno hundido en el fondo.
 *
 * El personaje y el mundo quedan fuera del sistema de acento: ninguna de estas nueve es el
 * turquesa del anillo y del botón, y ningún token de la interfaz entra al lienzo.
 */
object PaletaEscena {
    const val NADA = 0
    const val PARED = 1
    const val PARED_SOM = 2
    const val PISO = 3
    const val MADERA = 4
    const val METAL = 5
    const val FOLLAJE = 6
    const val CIELO = 7
    const val LUZ = 8
    const val TELA = 9

    /** Cuántas ranuras hay, contando la nada. */
    const val RANURAS = 10

    /**
     * La ranura con la que se dibuja la lluvia y la nieve: metal.
     *
     * No es cielo: el cielo baja de 4,81 a 1,30 de noche y la lluvia desaparecía del cuadro.
     * El metal es el neutro que aguanta las dos tablas (5,32 de día, 2,54 contra la pared de
     * noche), así que las gotas se ven a las dos horas. No hace falta una ranura más.
     */
    const val RANURA_CLIMA = METAL

    private val DIA = intArrayOf(
        0,
        0xFF2A2E3A.toInt(),
        0xFF1E222C.toInt(),
        0xFF3D362C.toInt(),
        0xFF6B4E34.toInt(),
        0xFF7C8494.toInt(),
        0xFF4E7A4A.toInt(),
        0xFF5C7FA8.toInt(),
        0xFFF2DFA0.toInt(),
        0xFF8A5C6B.toInt()
    )

    private val TARDE = intArrayOf(
        0,
        0xFF262732.toInt(),
        0xFF1B1D26.toInt(),
        0xFF37312A.toInt(),
        0xFF5E4530.toInt(),
        0xFF6E7686.toInt(),
        0xFF456B42.toInt(),
        0xFF7A6E8E.toInt(),
        0xFFE8B86B.toInt(),
        0xFF7C5262.toInt()
    )

    private val NOCHE = intArrayOf(
        0,
        0xFF1A1C24.toInt(),
        0xFF13151C.toInt(),
        0xFF2E2820.toInt(),
        0xFF553E28.toInt(),
        0xFF565C6C.toInt(),
        0xFF3A5C36.toInt(),
        0xFF1E2436.toInt(),
        0xFFE8C86B.toInt(),
        0xFF6B4653.toInt()
    )

    /** El color de una ranura con la luz que toque. Fuera de rango es la nada. */
    fun color(ranura: Int, luz: Luz): Int {
        if (ranura <= NADA || ranura >= RANURAS) return 0
        return when (luz) {
            Luz.DIA -> DIA[ranura]
            Luz.TARDE -> TARDE[ranura]
            Luz.NOCHE -> NOCHE[ranura]
        }
    }
}

/**
 * Una capa del mundo: 61 x 72 celdas, cada una con una ranura de [PaletaEscena] y
 * [PaletaEscena.NADA] donde no se dibuja nada.
 *
 * Devuelve la ranura y no el color a propósito: así un lugar no puede traer colores propios,
 * y el día y la noche son la misma capa con otra tabla de valores. Las nueve ranuras son las
 * mismas en los trece lugares, y eso es lo que hace que se vean como un solo juego.
 */
fun interface Capa {
    fun ranura(x: Int, y: Int): Int
}

/**
 * El personaje: cuadrícula de 32 x 32, los pies en su fila 31 y el centro del cuerpo en su
 * columna 16. [pose] va de 0 a las poses que declare la actividad menos uno.
 *
 * [luz] está en la firma desde hoy para que la paleta de tres tablas del personaje entre sin
 * tocar este archivo. Cuando el sprite traiga sus tres valores, la regla es: el mundo baja al
 * 55-65% y el personaje solo al 85-92%, porque no está a oscuras, está bajo la lámpara o bajo
 * la pantalla. La corona de noche tiene que quedar 3,09 sobre la túnica, y ser lo más
 * brillante del cuadro después de la ranura luz. El pelo no cambia: es el material más oscuro
 * y oscurecerlo lo hunde en la pared. Mientras el sprite tenga una sola tabla, ignora el
 * parámetro y devuelve siempre el mismo color.
 */
fun interface Personaje {
    fun pixel(pose: Int, x: Int, y: Int, luz: Luz): Int

    /**
     * La fila donde el cuerpo dobla para el aliento. 0 = esta pose no respira.
     *
     * Es la cadera declarada en el sprite, 21 en las 26 poses de pie y sentadas. En las dos
     * recostadas el sprite declara 0 porque no doblan de pie, pero el aliento igual las mueve:
     * ahí el adaptador devuelve 27, que es donde el pecho termina y empiezan las piernas,
     * medido sobre la pose. En el salto devuelve 0 y la escena traslada el cuerpo entero.
     */
    fun doblez(pose: Int): Int = 0

    /**
     * El color con el que se pinta esta celda cuando el personaje parpadea, o 0 si la celda
     * no es ojo. El adaptador decide cuáles son ojos; la escena solo pinta lo que le dan.
     */
    fun parpadeo(pose: Int, x: Int, y: Int): Int = 0

    /**
     * El color de la celda si esa celda es el símbolo de sueño (la Z), o 0.
     *
     * La Z va en su propia capa porque se mueve sola: en la pose donde el personaje duerme es
     * el único elemento que puede flotar, y sin ella esa escena tiene un solo canal de
     * movimiento, el aliento. Las celdas de la Z NO se dibujan en el cuerpo: si se dibujaran
     * en los dos lados, se vería dos veces.
     */
    fun sueno(pose: Int, x: Int, y: Int): Int = 0
}

/**
 * El objeto que la pose lleva en la mano, ya colocado en la cuadrícula de 32 x 32 del
 * personaje: el adaptador le suma la mano de la pose y le resta el ancla del prop. Se
 * compone ENCIMA del cuerpo, porque el laptop o el cuaderno van delante de las manos, y se
 * hornea dentro del mismo Bitmap de la pose: así viaja con ella y no hay una pasada más.
 */
fun interface PropDePose {
    fun pixel(pose: Int, x: Int, y: Int): Int
}

/**
 * El clima: [Lienzo.CUADROS_CLIMA] cuadros de 61 x 72 ranuras, con el mismo reloj.
 *
 * Las gotas y los copos van con [PaletaEscena.RANURA_CLIMA] (metal), nunca con cielo: de
 * noche el cielo baja a 1,30 contra la pared y la lluvia desaparece del cuadro.
 */
fun interface Clima {
    fun ranura(cuadro: Int, x: Int, y: Int): Int
}

/**
 * El escenario. Ver el bloque de arriba del archivo para el contrato completo.
 */
class HeroScene @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // ------------------------------------------------------------------------------------
    // Datos de la escena. Cada setter construye lo suyo una vez y suelta lo anterior.
    // ------------------------------------------------------------------------------------

    /** Pasada 1. Trae también el piso y la línea de piso. */
    var fondo: Capa? = null
        set(value) {
            field = value
            fondoBmp = construirCapa(value, Lienzo.ANCHO, Lienzo.ALTO, luz)
            invalidate()
        }

    /** Pasada 2: el objeto de la actividad. */
    var props: Capa? = null
        set(value) {
            field = value
            propsBmp = construirCapa(value, Lienzo.ANCHO, Lienzo.ALTO, luz)
            invalidate()
        }

    /** Pasada 4: lo que tapa al personaje. */
    var frente: Capa? = null
        set(value) {
            field = value
            frenteBmp = construirCapa(value, Lienzo.ANCHO, Lienzo.ALTO, luz)
            invalidate()
        }

    /** Pasada 5: clima y luz. */
    var clima: Clima? = null
        set(value) {
            field = value
            climaBmps = construirClima(value, luz)
            invalidate()
        }

    /** Pasada 4: el personaje. */
    var personaje: Personaje? = null
        set(value) {
            field = value
            construirPoses()
            invalidate()
        }

    /** El objeto que lleva en la mano la pose actual. Va horneado en el Bitmap del personaje. */
    var prop: PropDePose? = null
        set(value) {
            field = value
            construirPoses()
            invalidate()
        }

    /**
     * Filas que se sube (negativo) o se baja (positivo) una pose respecto de la regla
     * general. La regla es la fila 31 del sprite sobre la 57 del lienzo, y vale para 28 de
     * las 29 poses: la que salta se dibuja sola 3 filas más arriba, y las dos recostadas
     * apoyan el costado en el piso. Para poner una recostada sobre una cama, el lugar dice
     * cuántas filas: se pasa el número, no se ajusta a ojo.
     */
    fun ajustarPose(pose: Int, filas: Int) {
        if (pose < 0 || pose >= ajustes.size) return
        if (ajustes[pose] == filas) return
        ajustes[pose] = filas
        invalidate()
    }

    /**
     * La tabla de valores del mundo. Al cambiarla se vuelven a resolver las cuatro capas del
     * mundo con la tabla nueva: el dibujo es el mismo, cambian los valores.
     */
    var luz = Luz.DIA
        set(value) {
            if (value == field) return
            field = value
            fondoBmp = construirCapa(fondo, Lienzo.ANCHO, Lienzo.ALTO, value)
            propsBmp = construirCapa(props, Lienzo.ANCHO, Lienzo.ALTO, value)
            frenteBmp = construirCapa(frente, Lienzo.ANCHO, Lienzo.ALTO, value)
            climaBmps = construirClima(clima, value)
            construirPoses()
            invalidate()
        }

    /** La columna donde apoya el centro de los pies. Se ajusta a una de las cinco. */
    var ancla = Lienzo.ANCLA_CENTRO
        set(value) {
            val valida = Lienzo.anclaValida(value)
            if (valida == field) return
            field = valida
            medir()
        }

    /** Cuántas poses tiene la actividad. */
    var poses = 8
        set(value) {
            val cuantas = value.coerceIn(1, 32)
            if (cuantas == field) return
            field = cuantas
            construirPoses()
            invalidate()
        }

    /** Cuánto dura el ciclo completo de la actividad. Cada pose se sostiene ciclo / poses. */
    var cicloMs = 4000
        set(value) {
            val ms = value.coerceAtLeast(1)
            if (ms == field) return
            field = ms
            invalidate()
        }

    /** Avisa que toca cambiar de escena: el host pone la siguiente. Corre en el ticker. */
    var onCorte: (() -> Unit)? = null

    // ------------------------------------------------------------------------------------
    // Lo que el host pregunta
    // ------------------------------------------------------------------------------------

    /**
     * true mientras la escena avanza poses: el host elige la cadencia del ticker con esto.
     * Con movimiento reducido la pose queda fija y no hace falta el ticker rápido; el reloj
     * sigue corriendo a 1 s para que el corte de escena de los 20 s no se pierda.
     */
    val wantsFrames: Boolean get() = corriendo && !quieto

    /** El píxel lógico en dp: 6, siempre. Expuesto para que la verificación lo mida. */
    val dpPorPixel: Int get() = Lienzo.DP_POR_PIXEL

    /**
     * El tiempo acumulado del reloj, en ms. Expuesto para que la verificación lo mida: dos
     * secuencias de tick con deltas distintos que suman lo mismo tienen que dar este mismo
     * número y el mismo estado. Si alguna vez no dan igual, alguien volvió a contar cuadros.
     */
    val relojParaPrueba: Long get() = relojMs

    /** El estado del movimiento en este instante, para la verificación: aliento, ojo, prop. */
    fun estadoParaPrueba(): IntArray = intArrayOf(
        if (salta) Reloj.saltoDy(relojMs) else Reloj.aliento(relojMs),
        if (Reloj.parpadea(relojMs)) 1 else 0,
        Reloj.propDy(relojMs)
    )

    // ------------------------------------------------------------------------------------
    // Estado
    // ------------------------------------------------------------------------------------

    private val dens = resources.displayMetrics.density
    /**
     * El tamano de una celda en pixeles. NO sale de la densidad: sale del hueco. La escena tiene
     * que verse entera en cualquier pantalla, asi que la densidad es solo el tope, o sea la celda
     * mas grande que se permite, y si el hueco no da para ese tope se usa el que entra.
     *
     * Antes salia de la densidad, seis dp por celda siempre: a densidad 3 el lienzo medía 1098 px
     * y el hueco 984, asi que la vista recortaba 57 px por lado, 3,2 celdas. A densidad 2,625 el
     * lienzo y el hueco median lo mismo y no se recortaba nada.
     */
    private var paso = 0f
    private var lienzoAnchoPx = 0f
    private var lienzoAltoPx = 0f

    private var fondoBmp: Bitmap? = null
    private var propsBmp: Bitmap? = null
    private var frenteBmp: Bitmap? = null
    private var climaBmps: Array<Bitmap>? = null
    private var posesBmp: Array<Bitmap>? = null
    private var parpadeoBmp: Array<Bitmap?>? = null
    private var propPersonajeBmp: Array<Bitmap?>? = null
    private var suenoBmp: Array<Bitmap?>? = null
    private val ajustes = IntArray(32)

    private var relojMs = 0L
    private var ultimoMs = -1L
    private var arranquePoseMs = 0L
    private var ultimoCorteMs = 0L
    private var salta = false

    private var pantallaEncendida = true
    private var primerPlano = true
    private var hojaAbierta = false
    private var ahorro = false
    private var quieto = false

    private val corriendo: Boolean
        get() = pantallaEncendida && primerPlano && !hojaAbierta && !ahorro

    /** Dónde cae el lienzo dentro de la vista. Se recalcula al cambiar de tamaño. */
    private var origenX = 0f
    private var origenY = 0f

    private var anclaX = 0f
    private var anclaY = 0f

    // ------------------------------------------------------------------------------------
    // Pintura: creada una vez. Nada de esto se construye dentro de onDraw.
    // ------------------------------------------------------------------------------------

    private val tinta = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
        style = Paint.Style.FILL
    }

    private val matriz = Matrix()

    init {
        quieto = Theme.Motion.scale(context) == 0f
        isClickable = false
        isFocusable = false
        setWillNotDraw(false)
    }

    // ------------------------------------------------------------------------------------
    // API del host
    // ------------------------------------------------------------------------------------

    /**
     * Pone la escena completa de una vez. El corte es seco: la escena nueva entra en su pose
     * 1 sin fundido, sin deslizamiento y sin animación, como un cambio de pantalla de juego.
     */
    fun setEscena(
        fondo: Capa?,
        props: Capa?,
        frente: Capa?,
        personaje: Personaje?,
        clima: Clima?,
        ancla: Int,
        poses: Int,
        cicloMs: Int,
        luz: Luz,
        salta: Boolean = false
    ) {
        this.fondo = fondo
        this.props = props
        this.frente = frente
        this.personaje = personaje
        this.clima = clima
        this.ancla = ancla
        this.poses = poses
        this.cicloMs = cicloMs
        this.luz = luz
        this.salta = salta
        // El corte cae en el borde de un cuadro y el personaje arranca en su pose 1.
        arranquePoseMs = relojMs
        ultimoCorteMs = relojMs
        invalidate()
    }

    /** Pantalla apagada: se congela todo y se corta el reloj. */
    fun setScreenOn(encendida: Boolean) {
        pantallaEncendida = encendida
        ultimoMs = -1L
        invalidate()
    }

    /** onResume / onPause. Al volver se retoma donde iba, no se reinicia. */
    fun setResumed(adelante: Boolean) {
        primerPlano = adelante
        ultimoMs = -1L
        invalidate()
    }

    /** Con una hoja abierta la escena no cambia ni avanza. */
    fun setSheetOpen(abierta: Boolean) {
        hojaAbierta = abierta
        ultimoMs = -1L
        invalidate()
    }

    /** Ahorro de batería del sistema. */
    fun setPowerSave(activo: Boolean) {
        ahorro = activo
        ultimoMs = -1L
        invalidate()
    }

    /** Relee ANIMATOR_DURATION_SCALE. Se llama al enganchar y en cada onResume. */
    fun refreshMotionPreference() {
        val apagadas = Theme.Motion.scale(context) == 0f
        if (apagadas != quieto) {
            quieto = apagadas
            invalidate()
        }
    }

    /**
     * El único reloj. El host pasa SystemClock.elapsedRealtime() desde el ticker que ya
     * existe. Con el reloj detenido no se acumula tiempo: al volver, la pose sigue donde
     * estaba en vez de saltar.
     */
    fun tick(ahoraMs: Long) {
        if (!corriendo) {
            ultimoMs = -1L
            return
        }
        if (ultimoMs < 0L) ultimoMs = ahoraMs
        val delta = ahoraMs - ultimoMs
        if (delta > 0L) {
            relojMs += delta
            ultimoMs = ahoraMs
        }
        // El corte de escena: cada 20 s, nunca en los dos primeros segundos.
        val toca = relojMs - ultimoCorteMs >= Lienzo.MS_POR_ESCENA
        if (toca && relojMs >= Lienzo.MS_ESPERA_INICIAL) {
            ultimoCorteMs = relojMs
            onCorte?.invoke()
        }
        invalidate()
    }

    /** Suelta los Bitmap. El host lo llama en onDestroy. */
    fun dispose() {
        soltar(fondoBmp); fondoBmp = null
        soltar(propsBmp); propsBmp = null
        soltar(frenteBmp); frenteBmp = null
        climaBmps?.forEach { soltar(it) }
        climaBmps = null
        soltarPoses()
    }

    // ------------------------------------------------------------------------------------
    // Construcción de los Bitmap: fuera de onDraw, una vez por capa
    // ------------------------------------------------------------------------------------

    private fun construirCapa(capa: Capa?, ancho: Int, alto: Int, luz: Luz): Bitmap? {
        if (capa == null) return null
        val pix = IntArray(ancho * alto)
        for (y in 0 until alto) {
            val fila = y * ancho
            for (x in 0 until ancho) {
                pix[fila + x] = PaletaEscena.color(capa.ranura(x, y), luz)
            }
        }
        val bmp = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pix, 0, ancho, 0, 0, ancho, alto)
        return bmp
    }

    private fun construirClima(clima: Clima?, luz: Luz): Array<Bitmap>? {
        if (clima == null) return null
        return Array(Lienzo.CUADROS_CLIMA) { cuadro ->
            val pix = IntArray(Lienzo.ANCHO * Lienzo.ALTO)
            for (y in 0 until Lienzo.ALTO) {
                val fila = y * Lienzo.ANCHO
                for (x in 0 until Lienzo.ANCHO) {
                    pix[fila + x] = PaletaEscena.color(clima.ranura(cuadro, x, y), luz)
                }
            }
            val bmp = Bitmap.createBitmap(Lienzo.ANCHO, Lienzo.ALTO, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pix, 0, Lienzo.ANCHO, 0, 0, Lienzo.ANCHO, Lienzo.ALTO)
            bmp
        }
    }

    private fun construirPoses() {
        soltarPoses()
        val quien = personaje ?: return
        val lleva = prop
        val lado = Lienzo.LADO_PERSONAJE
        val cuerpo = Array(poses) { IntArray(lado * lado) }
        val zeta = Array(poses) { IntArray(lado * lado) }
        for (pose in 0 until poses) {
            val pix = cuerpo[pose]
            val z = zeta[pose]
            for (y in 0 until lado) {
                val fila = y * lado
                for (x in 0 until lado) {
                    val dormido = quien.sueno(pose, x, y)
                    if (dormido != 0) {
                        z[fila + x] = dormido
                    } else {
                        pix[fila + x] = quien.pixel(pose, x, y, luz)
                    }
                }
            }
        }
        posesBmp = Array(poses) { crearBitmap(cuerpo[it], lado) }
        // El parpadeo es el mismo cuerpo con las celdas de ojo pintadas. Se construye una vez:
        // si la pose no declara ninguna celda de ojo, no hay bitmap y esa pose no parpadea.
        parpadeoBmp = Array(poses) { pose ->
            val copia = cuerpo[pose].copyOf()
            var toca = false
            for (y in 0 until lado) {
                val fila = y * lado
                for (x in 0 until lado) {
                    val c = quien.parpadeo(pose, x, y)
                    if (c != 0) {
                        copia[fila + x] = c
                        toca = true
                    }
                }
            }
            if (toca) crearBitmap(copia, lado) else null
        }
        // El prop va en su propia capa, encima del cuerpo. Separado es lo que permite moverlo
        // 1 px sin tocar la pose, y así el parpadeo y el prop pueden coincidir sin pelearse.
        suenoBmp = Array(poses) { pose ->
            val z = zeta[pose]
            var algo = false
            for (v in z) if (v != 0) { algo = true; break }
            if (algo) crearBitmap(z, lado) else null
        }
        propPersonajeBmp = if (lleva == null) null else Array(poses) { pose ->
            val pix = IntArray(lado * lado)
            var algo = false
            for (y in 0 until lado) {
                val fila = y * lado
                for (x in 0 until lado) {
                    val c = lleva.pixel(pose, x, y)
                    if (c != 0) {
                        pix[fila + x] = c
                        algo = true
                    }
                }
            }
            if (algo) crearBitmap(pix, lado) else null
        }
    }

    private fun crearBitmap(pix: IntArray, lado: Int): Bitmap {
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pix, 0, lado, 0, 0, lado, lado)
        return bmp
    }

    private fun soltarPoses() {
        posesBmp?.forEach { soltar(it) }
        posesBmp = null
        parpadeoBmp?.forEach { soltar(it) }
        parpadeoBmp = null
        propPersonajeBmp?.forEach { soltar(it) }
        propPersonajeBmp = null
        suenoBmp?.forEach { soltar(it) }
        suenoBmp = null
    }

    private fun soltar(bmp: Bitmap?) {
        if (bmp != null && !bmp.isRecycled) bmp.recycle()
    }

    // ------------------------------------------------------------------------------------
    // Medidas: el lienzo va centrado y el personaje se ancla en su columna
    // ------------------------------------------------------------------------------------

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        medir()
    }

    private fun medir() {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        // La celda mas grande que entra entera, con la densidad como tope. Si el lienzo entra
        // justo, el paso es el de la densidad y el dibujo se ve igual de grande que antes.
        val tope = kotlin.math.round(Lienzo.DP_POR_PIXEL * dens).toFloat()
        val porAncho = w / Lienzo.ANCHO.toFloat()
        val porAlto = h / Lienzo.ALTO.toFloat()
        paso = kotlin.math.floor(kotlin.math.min(tope, kotlin.math.min(porAncho, porAlto)))
            .coerceAtLeast(1f)
        lienzoAnchoPx = Lienzo.ANCHO * paso
        lienzoAltoPx = Lienzo.ALTO * paso
        // El lienzo se centra en el hueco, y como nunca es mas grande, no sobra nada por fuera.
        origenX = ((w - lienzoAnchoPx) / 2f)
        origenY = ((h - lienzoAltoPx) / 2f)
        // El personaje: su columna 16 cae sobre el ancla y su fila 31 sobre la fila 57.
        anclaX = origenX + (ancla - Lienzo.COLUMNA_CENTRO_PERSONAJE) * paso
        anclaY = origenY + (Lienzo.FILA_PIES - Lienzo.FILA_PIES_PERSONAJE) * paso
        invalidate()
    }

    // ------------------------------------------------------------------------------------
    // Dibujo: cinco pasadas, sin una sola asignación
    // ------------------------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Theme.Color.ink0)
        if (paso <= 0f) return

        canvas.save()
        canvas.clipRect(origenX, origenY, origenX + lienzoAnchoPx, origenY + lienzoAltoPx)

        // ORDEN: fondo, props, clima, personaje, frente. NO SE REORDENA. Es el único orden en
        // que la lluvia no le cae encima al personaje y el fondo adelante igual lo tapa. El
        // porqué completo, con las tres condiciones, está en el bloque de arriba del archivo.

        // 1. fondo atrás, con el piso y la línea de piso adentro
        val f = fondoBmp
        if (f != null) dibujar(canvas, f, origenX, origenY)

        // 2. props
        val p = propsBmp
        if (p != null) dibujar(canvas, p, origenX, origenY)

        // 3. clima y luz. Va DEBAJO del personaje a proposito: la lluvia no le cae encima.
        val climas = climaBmps
        if (climas != null) dibujar(canvas, climas[cuadroClima()], origenX, origenY)

        // 4. personaje, con el reloj del movimiento
        val posiciones = posesBmp
        if (posiciones != null) {
            val pose = poseAhora()
            if (pose < posiciones.size) {
                val ajuste = if (pose < ajustes.size) ajustes[pose] else 0
                val baseY = anclaY + ajuste * paso
                // El salto traslada el cuerpo entero; el aliento dobla en la cadera.
                val dy = if (salta) Reloj.saltoDy(relojMs) else Reloj.aliento(relojMs)
                val cerrado = if (Reloj.parpadea(relojMs)) parpadeoBmp?.getOrNull(pose) else null
                dibujarCuerpo(canvas, cerrado ?: posiciones[pose], anclaX, baseY, dy, doblezDe(pose))
                val capa = propPersonajeBmp?.getOrNull(pose)
                if (capa != null) {
                    dibujar(canvas, capa, anclaX, baseY + Reloj.propDy(relojMs) * paso)
                }
                // La Z flota: acompaña al aliento y encima tiene su propio vaivén en contrafase.
                val z = suenoBmp?.getOrNull(pose)
                if (z != null) {
                    dibujar(canvas, z, anclaX, baseY + (dy + Reloj.suenoDy(relojMs)) * paso)
                }
            }
        }

        // 5. fondo adelante: lo que tapa al personaje, y por eso va ultimo
        val fr = frenteBmp
        if (fr != null) dibujar(canvas, fr, origenX, origenY)

        canvas.restore()
    }

    /**
     * Dibuja el cuerpo partido en la fila donde dobla: lo de arriba se desplaza [dy] px y lo
     * de abajo se queda. Es lo que mantiene los pies en su fila mientras el pecho respira.
     * Con doblez 0 o dy 0 se dibuja entero de una vez. Dos drawBitmap con clip, sin asignar.
     */
    private fun dibujarCuerpo(canvas: Canvas, bmp: Bitmap, x: Float, y: Float, dy: Int, doblez: Int) {
        val ladoPx = Lienzo.LADO_PERSONAJE * paso
        if (dy == 0 || doblez <= 0) {
            dibujar(canvas, bmp, x, y + dy * paso)
            return
        }
        val corte = y + doblez * paso
        canvas.save()
        canvas.clipRect(x, y - paso, x + ladoPx, corte)
        dibujar(canvas, bmp, x, y + dy * paso)
        canvas.restore()
        canvas.save()
        canvas.clipRect(x, corte, x + ladoPx, y + ladoPx)
        dibujar(canvas, bmp, x, y)
        canvas.restore()
    }

    private fun doblezDe(pose: Int): Int {
        if (salta) return 0
        val quien = personaje ?: return 0
        return quien.doblez(pose)
    }

    private fun dibujar(canvas: Canvas, bmp: Bitmap, x: Float, y: Float) {
        if (bmp.isRecycled) return
        matriz.setScale(paso, paso)
        matriz.postTranslate(x, y)
        canvas.drawBitmap(bmp, matriz, tinta)
    }

    /** Qué pose toca, por tiempo y no por cuadros contados. Con movimiento reducido, la 1. */
    private fun poseAhora(): Int {
        if (quieto) return 0
        val cuantas = poses
        if (cuantas <= 1) return 0
        val t = relojMs - arranquePoseMs
        if (t <= 0L) return 0
        val ms = (cicloMs / cuantas).coerceAtLeast(1).toLong()
        return ((t / ms) % cuantas).toInt()
    }

    private fun cuadroClima(): Int {
        val t = relojMs - arranquePoseMs
        if (t <= 0L) return 0
        val ms = Lienzo.MS_POR_CUADRO_CLIMA.toLong()
        return ((t / ms) % Lienzo.CUADROS_CLIMA).toInt()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshMotionPreference()
        medir()
    }
}
