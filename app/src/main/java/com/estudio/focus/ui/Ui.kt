package com.estudio.focus.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.MediaPlayer
import android.util.Log
import com.estudio.focus.R
import android.util.TypedValue
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Paleta de la app. Ahora todo sale del sistema de diseno (Theme): un solo acento y grises.
 * Los nombres viejos (violet, mint, amber, pink) quedan como alias para no tocar cada pantalla,
 * pero apuntan al mismo acento: la app deja de tener cinco colores compitiendo.
 */
fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

fun Context.fpx(v: Number): Float = v.toFloat() * resources.displayMetrics.density

fun Context.sp(v: Number): Float = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_SP, v.toFloat(), resources.displayMetrics
)

/** dp a px sin contexto (densidad del sistema), para los drawables de fondo. */
private fun dpx(v: Number): Float =
    v.toFloat() * android.content.res.Resources.getSystem().displayMetrics.density

fun rounded(fill: Int, radius: Number): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(fill)
    cornerRadius = dpx(radius)
}

fun outlined(fill: Int, radius: Number, strokeWidth: Number, strokeColor: Int): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = dpx(radius)
        setStroke(dpx(strokeWidth).toInt().coerceAtLeast(1), strokeColor)
    }


fun pressable(content: GradientDrawable, rippleColor: Int = Theme.Color.white20): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(rippleColor), content, null)

/**
 * Manrope empaquetada en la app (sin dependencias): un cache por peso, para no crear una
 * tipografia nueva en cada etiqueta.
 */
object Fuente {
    private val cache = HashMap<Int, Typeface>()

    fun de(context: Context, peso: Int): Typeface {
        cache[peso]?.let { return it }
        val res = when (peso) {
            500 -> R.font.manrope_500
            600 -> R.font.manrope_600
            700 -> R.font.manrope_700
            else -> R.font.manrope_400
        }
        val t = try {
            context.resources.getFont(res)
        } catch (e: Exception) {
            Typeface.create("sans-serif", Typeface.NORMAL)
        }
        cache[peso] = t
        return t
    }
}

fun Context.label(
    text: String,
    sizeSp: Number,
    color: Int = Theme.Color.textHi,
    bold: Boolean = false,
    letterSpacing: Float = 0f
): TextView = TextView(this).apply {
    val ctx = this@label
    this.text = text
    setTextColor(color)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
    typeface = Fuente.de(ctx, if (bold) 600 else 400)
    if (letterSpacing != 0f) this.letterSpacing = letterSpacing
    includeFontPadding = false
}

fun Context.number(text: String, sizeSp: Number, color: Int = Theme.Color.textHi): TextView {
    val ctx = this
    return label(text, sizeSp, color, true).apply {
        // Cifras en Manrope 500: sin el peso light sintetizado de antes.
        typeface = Fuente.de(ctx, 500)
    }
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.col(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
}

fun View.fadeUp(delay: Long = 0L) {
    alpha = 0f
    translationY = context.dp(14).toFloat()
    animate().alpha(1f).translationY(0f)
        .setDuration(Theme.Motion.dur(context, Theme.Motion.enterLong))
        .setStartDelay(delay).setInterpolator(Theme.Motion.standard()).start()
}

/** Anillo de cuenta regresiva dibujado a mano (sin dependencias). */
class RingView(context: Context) : View(context) {

    var fraction = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    /** Mueve el arco hasta la fraccion nueva en vez de saltar. */
    fun animateTo(target: Float, duration: Long = -1L) {
        val from = fraction
        val to = target.coerceIn(0f, 1f)
        if (from == to) return
        val anim = android.animation.ValueAnimator.ofFloat(from, to)
        anim.duration = if (duration > 0) duration else Theme.Motion.dur(context, Theme.Motion.ring)
        anim.interpolator = Theme.Motion.standard()
        anim.addUpdateListener { a -> fraction = a.animatedValue as Float }
        anim.start()
    }

    var bigText: String = "00:00"
        set(value) {
            field = value
            invalidate()
        }

    var smallText: String = ""
        set(value) {
            field = value
            invalidate()
        }

    var accentStart: Int = Theme.Color.accent
    var accentEnd: Int = Theme.Color.accent

    /** 0 a 1: cuanto avanzo la bolita que sale del anillo. */
    private var ballT = 0f
    private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ballAnim: android.animation.ValueAnimator? = null

    /** Lanza una bolita desde el anillo hacia afuera. */
    fun pulseBall() {
        ballAnim?.cancel()
        ballAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Theme.Motion.dur(context, Theme.Motion.pulse)
            interpolator = Theme.Motion.pulseCurve()
            addUpdateListener { a ->
                ballT = a.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bigPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val size = if (h > 0) minOf(w, h) else w
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val stroke = size * 0.085f
        val radius = (size - stroke) / 2f

        bgPaint.style = Paint.Style.STROKE
        bgPaint.strokeWidth = stroke
        bgPaint.strokeCap = Paint.Cap.ROUND
        bgPaint.color = Theme.Color.white12
        canvas.drawCircle(cx, cy, radius, bgPaint)

        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        arcPaint.style = Paint.Style.STROKE
        arcPaint.strokeWidth = stroke
        arcPaint.strokeCap = Paint.Cap.ROUND
        // Un solo color de acento: el anillo no se degrada. Se abre un hueco arriba para que el
        // arco se lea como progreso y no como un circulo cerrado.
        arcPaint.shader = null
        arcPaint.color = accentStart
        val hueco = 2.5f
        canvas.drawArc(rect, -90f + hueco, (360f - hueco * 2f) * fraction, false, arcPaint)

        // Bolita que sale del anillo y se apaga: el tiempo que corre se ve, no solo se lee.
        if (ballT > 0f && ballT < 1f) {
            val angulo = Math.toRadians(-90.0 + hueco + (360.0 - hueco * 2.0) * fraction.toDouble())
            val salida = radius + (radius * 0.45f) * ballT
            val bx = cx + (Math.cos(angulo) * salida).toFloat()
            val by = cy + (Math.sin(angulo) * salida).toFloat()
            val rr = stroke * 0.55f * (1f - ballT * 0.5f)
            ballPaint.color = accentEnd
            ballPaint.alpha = (255 * (1f - ballT)).toInt().coerceIn(0, 255)
            canvas.drawCircle(bx, by, rr, ballPaint)
        }

        bigPaint.color = Theme.Color.textHi
        bigPaint.textAlign = Paint.Align.CENTER
        bigPaint.typeface = Fuente.de(context, 500)
        bigPaint.textSize = size * 0.20f
        val hasSmall = smallText.isNotEmpty()
        val bigY = cy + if (hasSmall) -size * 0.02f else bigPaint.textSize * 0.34f
        canvas.drawText(bigText, cx, bigY + bigPaint.textSize * 0.34f, bigPaint)

        if (hasSmall) {
            smallPaint.color = Theme.Color.textMid
            smallPaint.textAlign = Paint.Align.CENTER
            smallPaint.typeface = Fuente.de(context, 600)
            smallPaint.textSize = size * 0.075f
            canvas.drawText(smallText, cx, bigY + bigPaint.textSize * 0.34f + smallPaint.textSize * 1.6f, smallPaint)
        }
    }
}

/** Sube un numero desde cero hasta el valor final, con la misma curva en toda la app. */
fun countUp(view: TextView, target: Int, prefix: String = "", suffix: String = "", duration: Long = -1L) {
    if (target <= 0) {
        view.text = "$prefix$target$suffix"
        return
    }
    val anim = android.animation.ValueAnimator.ofInt(0, target)
    anim.duration = if (duration > 0) duration else Theme.Motion.dur(view.context, Theme.Motion.countLong)
    anim.interpolator = Theme.Motion.overshoot()
    anim.addUpdateListener { a -> view.text = "$prefix${a.animatedValue as Int}$suffix" }
    view.setTag(0x7F0F0001, anim)
    anim.start()
}

/** Velo degradado de tres tramos: arranca transparente y cierra abajo. */
fun scrimBox(radius: Number): android.graphics.drawable.GradientDrawable =
    android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0x00000000, 0x59000000, 0xF0000000.toInt())
    ).apply { cornerRadius = dpx(radius) }

/** Barra de avance redondeada con degradado. */
class BarView(context: Context) : View(context) {

    var progress = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    /** Llena la barra desde donde esta hasta el valor nuevo. */
    fun animateTo(target: Float, duration: Long = -1L) {
        val from = progress
        val to = target.coerceIn(0f, 1f)
        if (from == to) return
        val anim = android.animation.ValueAnimator.ofFloat(from, to)
        anim.duration = if (duration > 0) duration else Theme.Motion.dur(context, Theme.Motion.bar)
        anim.interpolator = Theme.Motion.standard()
        anim.addUpdateListener { a -> progress = a.animatedValue as Float }
        anim.start()
    }

    var startColor: Int = Theme.Color.accent
    var endColor: Int = Theme.Color.accent
    var trackColor: Int = Theme.Color.white13

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, context.dp(8))
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val r = h / 2f
        paint.shader = null
        paint.color = trackColor
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), h), r, r, paint)
        val w = width * progress
        if (w > 1f) {
            // El color de la pista deja su alfa en el pincel: con el shader puesto se comeria el
            // relleno y la barra se veria casi negra. Se vuelve a alfa lleno antes de pintar.
            paint.alpha = 255
            paint.color = startColor
            canvas.drawRoundRect(RectF(0f, 0f, maxOf(w, h), h), r, r, paint)
            paint.alpha = 255
        }
    }
}

/** Imagenes de cada ramo, guardadas en assets/courses/<id>.jpg */
object Images {

    private val cache = HashMap<String, Bitmap?>()

    fun course(ctx: Context, id: String): Bitmap? {
        if (cache.containsKey(id)) return cache[id]
        val bmp = try {
            ctx.assets.open("courses/$id.jpg").use { BitmapFactory.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
        cache[id] = bmp
        return bmp
    }

    fun cover(ctx: Context, id: String, heightDp: Int, radiusDp: Number = 14): ImageView =
        ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(heightDp)
            )
            val bmp = course(ctx, id)
            if (bmp != null) {
                setImageBitmap(bmp)
            } else {
                setBackgroundColor(Theme.Color.ink3)
            }
            // recorte redondeado: el outline se define a mano, si no el clip deja la vista en blanco
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, ctx.fpx(radiusDp))
                }
            }
            clipToOutline = true
        }
}

fun space(ctx: Context, dp: Int): View = View(ctx).apply {
    layoutParams = LinearLayout.LayoutParams(1, ctx.dp(dp))
}

fun divider(ctx: Context): View = View(ctx).apply {
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
        topMargin = ctx.dp(12)
        bottomMargin = ctx.dp(12)
    }
    setBackgroundColor(Theme.Color.white10)
}

fun FrameLayout.screen(): FrameLayout = this


/**
 * Un solo juego de iconos, dibujados con trazos parejos (sin emojis ni fuentes de iconos).
 * Todos miden 24 dp y comparten el mismo grosor de linea.
 */
class AppIcon(context: Context, var kind: Int) : View(context) {

    var tint: Int = Theme.textDim
        set(value) {
            field = value
            invalidate()
        }

    /** Lado del icono en dp. El trazo no cambia: 1.75dp en todos los tamanos. */
    var sizeDp: Int = 24
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    companion object {
        const val SLIDERS = 0
        const val GEAR = SLIDERS
        const val CHEVRON = 1
        const val CHECK = 2
        const val BACK = 3
        const val PLUS = 4
        const val CLOSE = 5
        const val PLAY = 6
        const val PAUSE = 7
        const val SKIP_PREV = 8
        const val SKIP_NEXT = 9
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(sizeDp), context.dp(sizeDp))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = tint
        // Un solo grosor de trazo en toda la app: 1.75dp, sin importar el tamano del icono.
        paint.strokeWidth = dpx(1.75f)
        paint.style = Paint.Style.STROKE
        val cx = w / 2f
        val cy = h / 2f
        when (kind) {
            SLIDERS -> {
                // Tres lineas con su perilla: se lee como ajustes, no como un sol.
                val ys = floatArrayOf(h * 0.28f, h * 0.50f, h * 0.72f)
                val knobs = floatArrayOf(w * 0.64f, w * 0.38f, w * 0.60f)
                for (i in 0 until 3) canvas.drawLine(w * 0.18f, ys[i], w * 0.82f, ys[i], paint)
                paint.style = Paint.Style.FILL
                for (i in 0 until 3) canvas.drawCircle(knobs[i], ys[i], dpx(2.1f), paint)
            }
            CHEVRON -> {
                val p = android.graphics.Path()
                p.moveTo(w * 0.40f, h * 0.28f)
                p.lineTo(w * 0.60f, h * 0.50f)
                p.lineTo(w * 0.40f, h * 0.72f)
                canvas.drawPath(p, paint)
            }
            CHECK -> {
                val p = android.graphics.Path()
                p.moveTo(w * 0.26f, h * 0.52f)
                p.lineTo(w * 0.44f, h * 0.70f)
                p.lineTo(w * 0.74f, h * 0.32f)
                canvas.drawPath(p, paint)
            }
            BACK -> {
                val p = android.graphics.Path()
                p.moveTo(w * 0.58f, h * 0.28f)
                p.lineTo(w * 0.38f, h * 0.50f)
                p.lineTo(w * 0.58f, h * 0.72f)
                canvas.drawPath(p, paint)
            }
            PLUS -> {
                canvas.drawLine(cx, h * 0.30f, cx, h * 0.70f, paint)
                canvas.drawLine(w * 0.30f, cy, w * 0.70f, cy, paint)
            }
            CLOSE -> {
                canvas.drawLine(w * 0.32f, h * 0.32f, w * 0.68f, h * 0.68f, paint)
                canvas.drawLine(w * 0.68f, h * 0.32f, w * 0.32f, h * 0.68f, paint)
            }
            PLAY -> {
                paint.style = Paint.Style.FILL
                val p = android.graphics.Path()
                p.moveTo(w * 0.38f, h * 0.28f)
                p.lineTo(w * 0.72f, h * 0.50f)
                p.lineTo(w * 0.38f, h * 0.72f)
                p.close()
                canvas.drawPath(p, paint)
            }
            PAUSE -> {
                paint.style = Paint.Style.FILL
                val bw = w * 0.09f
                canvas.drawRoundRect(w * 0.36f, h * 0.28f, w * 0.36f + bw, h * 0.72f, bw / 2, bw / 2, paint)
                canvas.drawRoundRect(w * 0.55f, h * 0.28f, w * 0.55f + bw, h * 0.72f, bw / 2, bw / 2, paint)
            }
            SKIP_PREV, SKIP_NEXT -> {
                paint.style = Paint.Style.FILL
                val dir = if (kind == SKIP_NEXT) 1f else -1f
                val p = android.graphics.Path()
                val x0 = if (dir > 0) w * 0.36f else w * 0.64f
                p.moveTo(x0, h * 0.30f)
                p.lineTo(x0 + dir * w * 0.26f, h * 0.50f)
                p.lineTo(x0, h * 0.70f)
                p.close()
                canvas.drawPath(p, paint)
                val barX = if (dir > 0) w * 0.64f else w * 0.32f
                canvas.drawRoundRect(
                    barX, h * 0.30f, barX + w * 0.06f, h * 0.70f, w * 0.03f, w * 0.03f, paint
                )
            }
        }
    }
}

/** Iconos de la barra inferior dibujados a mano (sin fuentes ni emojis). */
class NavIcon(context: Context, private val kind: Int) : View(context) {

    var tint: Int = Theme.Color.textMid
        set(value) {
            field = value
            invalidate()
        }

    /** El item elegido del dock usa la version rellena de la misma forma. */
    var filled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(24), context.dp(24))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = tint
        paint.style = if (filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        paint.strokeWidth = if (filled) dpx(3.4f) else dpx(1.75f)
        paint.strokeCap = Paint.Cap.ROUND
        when (kind) {
            0 -> { // hoy: anillo con punto
                val r = w * 0.34f
                if (filled) {
                    // Variante rellena: el mismo anillo, ahora macizo y con el hueco del centro.
                    val anillo = android.graphics.Path().apply {
                        fillType = android.graphics.Path.FillType.EVEN_ODD
                        addCircle(w / 2f, h / 2f, r, android.graphics.Path.Direction.CW)
                        addCircle(w / 2f, h / 2f, r * 0.52f, android.graphics.Path.Direction.CW)
                    }
                    paint.style = Paint.Style.FILL
                    canvas.drawPath(anillo, paint)
                } else {
                    canvas.drawCircle(w / 2f, h / 2f, r, paint)
                }
                paint.style = Paint.Style.FILL
                canvas.drawCircle(w / 2f, h / 2f, w * 0.11f, paint)
            }
            1 -> { // avance: barras crecientes
                paint.style = Paint.Style.FILL
                val barW = w * 0.17f
                val gap = w * 0.11f
                val heights = floatArrayOf(h * 0.42f, h * 0.62f, h * 0.82f)
                var x = w * 0.13f
                for (bh in heights) {
                    val r = barW / 2f
                    canvas.drawRoundRect(
                        x, h - h * 0.12f - bh, x + barW, h - h * 0.12f, r, r, paint
                    )
                    x += barW + gap
                }
            }
            else -> { // bloqueo: candado
                val bodyTop = h * 0.44f
                paint.style = Paint.Style.FILL
                canvas.drawRoundRect(
                    w * 0.18f, bodyTop, w * 0.82f, h * 0.88f,
                    w * 0.1f, w * 0.1f, paint
                )
                paint.style = if (filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
                val r = w * 0.22f
                canvas.drawArc(
                    w * 0.5f - r, h * 0.14f, w * 0.5f + r, h * 0.14f + 2 * r,
                    180f, 180f, false, paint
                )
            }
        }
    }
}

/**
 * Clip del personaje en bucle, recortado a los bordes redondeados de la tarjeta.
 * Los videos son verticales 9:16 y van sin audio.
 */
class MascotView(context: Context) : FrameLayout(context) {

    private val texture = TextureView(context)
    /** Foto del primer cuadro, dibujada por la propia vista: se ve si el video no dibuja nada. */
    private var posterBmp: Bitmap? = null
    private var player: MediaPlayer? = null
    private var clipRes = 0
    private var videoW = 0
    private var videoH = 0
    private var wantPlay = false
    /** Ultimo aviso visible: si el video no arranca, se escribe en la tarjeta para poder mandar una foto. */
    private var aviso: String? = null
    private var reintentado = false
    private var vioCuadro = false
    private var clipName = ""
    /** Punto de interes vertical del video: la cara va al 32% del alto, no al medio. */
    private val focusY = 0.32f
    /** Ultima matriz aplicada a la superficie, para dibujar la foto igual que el video. */
    private var lastMatrix: Matrix? = null

    /** En true el cuadro entra completo (con franjas), en vez de llenar recortando. */
    var fit: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            clipToOutline = !value
            requestLayout()
            post { crop() }
        }
    private val perro = Runnable {
        if (!vioCuadro) {
            if (!reintentado) {
                reintentado = true
                // Segundo intento sin recorte de esquinas: en algunos telefonos el recorte
                // redondeado deja la superficie del video sin dibujar.
                clipToOutline = false
                release()
                open()
            } else {
                aviso = "video " + clipName + ": no arranco"
                Log.e("EstudioFocus", "sin cuadro: " + clipName)
                invalidate()
            }
        }
    }

    init {
        // La foto se dibuja en onDraw, debajo del video: si el video dibuja, la tapa.
        setWillNotDraw(false)
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, context.fpx(22))
            }
        }
        clipToOutline = true
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                open()
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                release()
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    /** Pone el clip (res/raw) y su foto de respaldo. Si ya es el mismo, solo asegura que siga corriendo. */
    fun show(id: Int, posterId: Int = 0) {
        wantPlay = true
        if (posterId != 0) {
            posterBmp = BitmapFactory.decodeResource(resources, posterId)
            Log.d("EstudioFocus", "poster id=" + posterId + " bmp=" + (posterBmp?.width ?: -1) + "x" + (posterBmp?.height ?: -1))
            invalidate()
        }
        if (id == clipRes && player != null) {
            try {
                player?.start()
            } catch (e: Exception) {
            }
            return
        }
        clipRes = id
        clipName = try {
            resources.getResourceEntryName(id)
        } catch (e: Exception) {
            "clip"
        }
        aviso = null
        vioCuadro = false
        reintentado = false
        invalidate()
        release()
        if (texture.isAvailable) open()
    }

    fun play() {
        wantPlay = true
        try {
            player?.start()
        } catch (e: Exception) {
        }
    }

    fun pause() {
        wantPlay = false
        try {
            player?.pause()
        } catch (e: Exception) {
        }
    }

    private fun open() {
        val id = clipRes
        if (id == 0 || !texture.isAvailable) return
        try {
            val afd = resources.openRawResourceFd(id) ?: return
            val mp = MediaPlayer()
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setSurface(Surface(texture.surfaceTexture))
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.setOnVideoSizeChangedListener { _, w, h ->
                videoW = w
                videoH = h
                crop()
            }
            mp.setOnPreparedListener {
                Log.d("EstudioFocus", "preparado " + clipName + " " + videoW + "x" + videoH)
                crop()
                if (wantPlay) {
                    try {
                        it.start()
                        Log.d("EstudioFocus", "start " + clipName)
                    } catch (e: Exception) {
                        aviso = "video " + clipName + ": no inicio"
                        invalidate()
                    }
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                aviso = "video " + clipName + ": error " + what + "," + extra
                Log.e("EstudioFocus", "error " + clipName + " what=" + what + " extra=" + extra)
                invalidate()
                true
            }
            mp.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    vioCuadro = true
                    aviso = null
                    invalidate()
                }
                false
            }
            mp.prepareAsync()
            player = mp
            removeCallbacks(perro)
            postDelayed(perro, 3500L)
        } catch (e: Exception) {
            aviso = "video " + clipName + ": " + (e.message ?: "no abre")
            Log.e("EstudioFocus", "excepcion " + clipName + " " + e)
            invalidate()
        }
    }

    /** Dibuja la foto del primer cuadro llenando la tarjeta (recorta los bordes). */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = posterBmp
        if (b != null && width > 0 && height > 0) {
            val m = lastMatrix
            if (m != null) {
                // La foto se dibuja estirada al rect de la vista y se le concatena la misma matriz
                // del video: asi la foto y el primer cuadro coinciden por construccion.
                canvas.save()
                canvas.concat(m)
                canvas.drawBitmap(b, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), null)
                canvas.restore()
            } else {
                canvas.drawBitmap(b, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), null)
            }
        }
        val texto = aviso ?: return
        if (width <= 0 || height <= 0) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Theme.Color.scrim
        val caja = RectF(8f, height - 74f, width - 8f, height - 8f)
        canvas.drawRoundRect(caja, 12f, 12f, p)
        p.color = Theme.Color.white
        p.textSize = 15f
        p.isFakeBoldText = true
        canvas.drawText(texto, caja.left + 8f, caja.centerY() + 5f, p)
    }

    /** Escala el video para llenar la tarjeta sin deformarlo (recorta los bordes). */
    private fun crop() {
        if (videoW <= 0 || videoH <= 0 || width <= 0 || height <= 0) return
        // La superficie del TextureView ya viene escalada al tamano de la vista: aca solo se
        // corrige la diferencia de proporcion. Escalar por el factor de "cover" real ampliaba
        // el cuadro al doble y dejaba la cara fuera de lugar.
        val vista = width.toFloat() / height.toFloat()
        val video = videoW.toFloat() / videoH.toFloat()
        val k = video / vista
        val m = Matrix()
        if (fit) {
            val kf = Math.min(width.toFloat() / videoW, height.toFloat() / videoH)
            m.setScale(kf, kf)
            m.postTranslate((width - videoW * kf) / 2f, (height - videoH * kf) / 2f)
        } else if (k > 1f) {
            m.setScale(k, 1f, width / 2f, height / 2f)
        } else {
            val ky = 1f / k
            m.setScale(1f, ky, width / 2f, height / 2f)
            // El foco es una traslacion en esta misma matriz. focusY es el centro de la banda
            // visible dentro del clip; positivo baja el contenido. Se acota a lo que sobra para
            // que nunca quede un borde vacio.
            val sobra = height * (ky - 1f)
            val t = ((0.5f - focusY) * (height * ky)).coerceIn(-sobra / 2f, sobra / 2f)
            m.postTranslate(0f, t)
        }
        lastMatrix = m
        texture.setTransform(m)
    }

    /**
     * El alto sale del ancho: el video es 9:16 y se muestra completo, sin recortes.
     * Importante: se llama a super.onMeasure para que el TextureView hijo quede medido;
     * si no, el hijo mide 0 y el video nunca tiene superficie donde dibujar.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (fit) {
            // De fondo ocupa lo que le den, sin forzar la proporcion del video.
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (w > 0) (w * 16f / 9f).toInt() else MeasureSpec.getSize(heightMeasureSpec)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        crop()
    }

    private fun release() {
        removeCallbacks(perro)
        try {
            player?.stop()
        } catch (e: Exception) {
        }
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
    }
}
