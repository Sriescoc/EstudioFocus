package com.estudio.focus.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * Monogramas de los ramos: dos iniciales sobre un gris plano, sin foto y sin numero.
 *
 * Las imagenes viven en assets/courses/<id>.jpg (512x512) y assets/courses/<id>_cover.jpg
 * (1024x440). Si un archivo falta, se dibuja el mismo monograma por codigo: la app nunca
 * puede quedar con un cuadro vacio.
 *
 * Este archivo es nuevo y no toca nada de Ui.kt ni de Theme.kt. Si el primer constructor
 * prefiere tenerlo dentro de Ui.kt, se puede mover sin cambiar una linea de las pantallas.
 */
object Monograms {

    /** Las iniciales de cada ramo. Ninguna pareja se repite. */
    private val initials = mapOf(
        "corp_fin" to "CO",
        "fin_analysis" to "FA",
        "intl_fin" to "IF",
        "supply_chain" to "SC",
        "intl_trade" to "IT",
        "dyn_global" to "DG",
        "global_bus_env" to "GE",
        "marketing_1" to "MA"
    )

    private val cache = HashMap<String, Bitmap?>()

    /**
     * Iniciales del ramo. Si el id no esta en la tabla, se sacan del nombre.
     *
     * Salta los conectores y las palabras cortas en minuscula ("Electivo de Mate" da EM, no ED),
     * pero conserva las cortas en mayuscula, que son numeros romanos ("Calculo I" da CI). Con una
     * sola palabra usa sus dos primeras letras ("Calculo" da CA). Nunca devuelve un guion.
     */
    fun initialsFor(id: String, name: String = ""): String {
        initials[id]?.let { return it }
        val conectores = setOf("de", "del", "la", "el", "los", "las", "un", "una", "y", "e")
        val crudas = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val utiles = crudas.filter { w ->
            w.lowercase() !in conectores && (w.length >= 3 || w == w.uppercase())
        }
        val base = if (utiles.isNotEmpty()) utiles else crudas.ifEmpty { listOf(id) }
        if (base.size >= 2) {
            return base[0].substring(0, 1).uppercase() + base[1].substring(0, 1).uppercase()
        }
        val sola = base[0]
        return sola.substring(0, minOf(2, sola.length)).uppercase()
    }

    private fun bitmap(ctx: Context, file: String): Bitmap? {
        if (cache.containsKey(file)) return cache[file]
        val bmp = try {
            ctx.assets.open("courses/$file.jpg").use { BitmapFactory.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
        cache[file] = bmp
        return bmp
    }

    /**
     * Portada ancha del ramo: 1024x440, la misma relacion del marco de 371x160 dp.
     * Se pide el ancho completo y el alto en dp; el radio lo aplica la vista.
     */
    fun cover(ctx: Context, id: String, name: String, heightDp: Int, radiusDp: Number): FrameLayout {
        val tile = tile(ctx, "${id}_cover", id, name, radiusDp, wide = true)
        tile.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(heightDp)
        )
        return tile
    }

    /** Ficha cuadrada: 512x512. Se usa en el selector de ramo de la ficha del item. */
    fun square(ctx: Context, id: String, name: String, sideDp: Int, radiusDp: Number): FrameLayout {
        val tile = tile(ctx, id, id, name, radiusDp, wide = false)
        tile.layoutParams = FrameLayout.LayoutParams(ctx.dp(sideDp), ctx.dp(sideDp))
        return tile
    }

    private fun tile(
        ctx: Context,
        file: String,
        id: String,
        name: String,
        radiusDp: Number,
        wide: Boolean
    ): FrameLayout {
        val host = FrameLayout(ctx)
        val bmp = bitmap(ctx, file)
        if (bmp != null) {
            host.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(bmp)
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        } else {
            // Respaldo dibujado: las mismas iniciales, la misma altura de mayuscula.
            host.addView(MonogramView(ctx).apply {
                letters = initialsFor(id, name)
                capRatio = if (wide) 0.26f else 0.34f
                byHeight = wide
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        host.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, ctx.fpx(radiusDp))
            }
        }
        host.clipToOutline = radiusDp.toFloat() > 0f
        return host
    }
}

/**
 * El monograma dibujado a mano, para cuando falta el archivo.
 * Fondo ink-3, iniciales en text-hi al 16%, altura de mayuscula = capRatio del lado menor.
 */
class MonogramView(context: Context) : View(context) {

    var letters: String = ""
    var capRatio: Float = 0.34f
    /** En la portada ancha la altura de mayuscula se mide sobre el alto, no sobre el lado menor. */
    var byHeight: Boolean = false
    var tint: Int = Theme.Color.textHi
    var inkAlpha: Float = 0.16f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val caja = Rect()

    init {
        setBackgroundColor(Theme.Color.ink3)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (letters.isEmpty()) return
        val base = if (byHeight) height.toFloat() else minOf(width, height).toFloat()
        if (base <= 0f || width <= 0) return
        paint.color = tint
        paint.alpha = (255 * inkAlpha).toInt().coerceIn(0, 255)
        paint.typeface = Fuente.de(context, 600)
        paint.textAlign = Paint.Align.CENTER
        paint.letterSpacing = -0.01f
        // Se mide a 100 y se escala: asi la altura de mayuscula es exactamente la pedida.
        paint.textSize = 100f
        paint.getTextBounds(letters, 0, letters.length, caja)
        if (caja.height() > 0) {
            paint.textSize = 100f * (base * capRatio) / caja.height().toFloat()
        }
        val fm = paint.fontMetrics
        val y = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(letters, width / 2f, y, paint)
    }
}
