package com.estudio.focus.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * Las ocho marcas de ramo, dibujadas con Canvas.
 *
 * Caja de 24 x 24 con el contenido entre 4,5 y 19,5, centrado en 12. Solo trazo, salvo los
 * puntos, que van rellenos. Grosor 1,75 en la caja de 24, escalado con el tamano pedido, remates
 * y uniones redondos, y un solo color: el que traiga el Paint. Nunca acento.
 *
 * Cada marca usa un esqueleto distinto (caja, diagonal, dos circulos, angulo recto, rombo, onda,
 * cuatro puntos, mastil), que es lo que las hace distinguibles a 28 dp. Las del catalogo no llevan
 * iniciales.
 *
 * Un ramo que no esta en el catalogo no tiene marca: para ese caso se dibujan las iniciales del
 * nombre sobre el relleno que sale de su semilla de color. La regla es marca si la hay, iniciales
 * si no, y nunca un cuadro vacio.
 */
object Marks {

    /** Los ocho ramos del catalogo, que son los unicos que tienen marca dibujada. */
    fun hasMark(id: String): Boolean = id in marcas

    private val marcas = setOf(
        "corp_fin", "fin_analysis", "intl_fin", "supply_chain",
        "intl_trade", "dyn_global", "global_bus_env", "marketing_1"
    )

    /**
     * El relleno de la ficha de un ramo sin marca, derivado de su semilla de color: un tono
     * oscuro y distinto por ramo. El tono sale de la semilla, el valor y la saturacion son fijos
     * para que las iniciales claras siempre pasen el 4,5:1.
     */
    fun seededFill(seed: Int): Int {
        val tono = ((seed.toLong() * 137L) % 360L).toFloat()
        return android.graphics.Color.HSVToColor(floatArrayOf(tono, 0.45f, 0.30f))
    }

    /** Dibuja la marca del ramo centrada en (cx, cy), con la caja de 24 escalada a [sizePx]. */
    fun draw(c: Canvas, id: String, name: String, cx: Float, cy: Float, sizePx: Float, paint: Paint) {
        val k = sizePx / 24f
        val left = cx - sizePx / 2f
        val top = cy - sizePx / 2f
        fun x(v: Float): Float = left + v * k
        fun y(v: Float): Float = top + v * k

        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = 1.75f * k

        // Los puntos van rellenos y con el mismo color.
        val relleno = Paint(paint).apply {
            style = Paint.Style.FILL
            strokeWidth = 0f
        }

        when (id) {
            // Una caja con la boca abierta: el contenedor, la estructura.
            "corp_fin" -> {
                val p = Path().apply {
                    moveTo(x(18f), y(8f))
                    lineTo(x(18f), y(5.5f))
                    lineTo(x(6f), y(5.5f))
                    lineTo(x(6f), y(18.5f))
                    lineTo(x(18f), y(18.5f))
                    lineTo(x(18f), y(16f))
                }
                c.drawPath(p, paint)
            }
            // Un segmento medido: la pendiente leida entre dos puntos.
            "fin_analysis" -> {
                val p = Path().apply {
                    moveTo(x(6.5f), y(17.5f))
                    lineTo(x(17.5f), y(6.5f))
                    moveTo(x(5.2f), y(16.2f))
                    lineTo(x(7.8f), y(18.8f))
                    moveTo(x(16.2f), y(5.2f))
                    lineTo(x(18.8f), y(7.8f))
                }
                c.drawPath(p, paint)
            }
            // Dos circulos que se cruzan: dos economias que se solapan.
            "intl_fin" -> {
                c.drawCircle(x(9.5f), y(12f), 5.5f * k, paint)
                c.drawCircle(x(14.5f), y(12f), 5.5f * k, paint)
            }
            // Un recorrido con su destino: el origen, la ruta, el punto de llegada.
            "supply_chain" -> {
                val p = Path().apply {
                    moveTo(x(6f), y(6.5f))
                    lineTo(x(6f), y(15f))
                    lineTo(x(16.5f), y(15f))
                }
                c.drawPath(p, paint)
                c.drawCircle(x(16.5f), y(15f), 1.5f * k, relleno)
            }
            // Un rombo partido por la mitad: el intercambio, las dos mitades.
            "intl_trade" -> {
                val p = Path().apply {
                    moveTo(x(12f), y(4.5f))
                    lineTo(x(19.5f), y(12f))
                    lineTo(x(12f), y(19.5f))
                    lineTo(x(4.5f), y(12f))
                    close()
                    moveTo(x(4.5f), y(12f))
                    lineTo(x(19.5f), y(12f))
                }
                c.drawPath(p, paint)
            }
            // Dos peldanos que suben a la derecha: una escalera. No se lee como letra a ningun
            // tamano y se distingue de la L de Supply Chain, que tiene un solo codo.
            "dyn_global" -> {
                val p = Path().apply {
                    moveTo(x(5.5f), y(18.5f))
                    lineTo(x(11f), y(18.5f))
                    lineTo(x(11f), y(12.5f))
                    lineTo(x(17.5f), y(12.5f))
                    lineTo(x(17.5f), y(6.5f))
                }
                c.drawPath(p, paint)
            }
            // Cuatro puntos: muchas partes, un sistema.
            "global_bus_env" -> {
                val r = 1.25f * k
                c.drawCircle(x(7.6f), y(7.6f), r, relleno)
                c.drawCircle(x(16.4f), y(7.6f), r, relleno)
                c.drawCircle(x(7.6f), y(16.4f), r, relleno)
                c.drawCircle(x(16.4f), y(16.4f), r, relleno)
            }
            // Un gallardete: la senal levantada.
            "marketing_1" -> {
                val p = Path().apply {
                    moveTo(x(7f), y(19.5f))
                    lineTo(x(7f), y(5f))
                    moveTo(x(7f), y(5f))
                    lineTo(x(17f), y(8f))
                    lineTo(x(7f), y(11f))
                    close()
                }
                c.drawPath(p, paint)
            }
            // Mejor una ficha vacia que una marca equivocada.
            // Sin marca: las iniciales del nombre, centradas y sin recorte.
            else -> {
                val texto = Monograms.initialsFor(id, name)
                val letras = Paint(paint).apply {
                    style = Paint.Style.FILL
                    textAlign = Paint.Align.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    textSize = sizePx * 0.5f
                }
                val medio = (letras.descent() + letras.ascent()) / 2f
                c.drawText(texto, cx, cy - medio, letras)
            }
        }
    }
}

/**
 * La marca del ramo como vista: la ficha de 40 dp de la tarjeta Siguiente, y lo que venga.
 * El color lo pone quien la usa con [tint].
 */
class MarkView(context: Context, private val ramo: String, private val nombre: String = "") : View(context) {

    var tint: Int = Theme.Color.textHi
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val lado = minOf(width, height).toFloat()
        if (lado <= 0f) return
        paint.color = tint
        // La caja de la marca ocupa el 70% del lado, que es el aire que pide la ficha.
        Marks.draw(canvas, ramo, nombre, width / 2f, height / 2f, lado * 0.7f, paint)
    }
}
