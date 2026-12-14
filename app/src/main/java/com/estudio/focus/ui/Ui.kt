package com.estudio.focus.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Paleta del tema oscuro de estudio. */
object Pal {
    val bg = 0xFF08080F.toInt()
    val bgTop = 0xFF101024.toInt()
    val bgBottom = 0xFF07070D.toInt()
    val surface = 0xFF16162A.toInt()
    val surfaceHi = 0xFF1E1E36.toInt()
    val stroke = 0xFF2B2B48.toInt()
    val text = 0xFFF4F4FB.toInt()
    val textDim = 0xFF9E9EC2.toInt()
    val violet = 0xFF8B7BFF.toInt()
    val mint = 0xFF43E0C8.toInt()
    val amber = 0xFFFFC94D.toInt()
    val pink = 0xFFFF6B9A.toInt()
    val danger = 0xFFFF5A6E.toInt()
}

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

fun gradientBox(
    c1: Int,
    c2: Int,
    radius: Number,
    orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR
): GradientDrawable = GradientDrawable(orientation, intArrayOf(c1, c2)).apply {
    cornerRadius = dpx(radius)
}

fun pressable(content: GradientDrawable, rippleColor: Int = 0x33FFFFFF): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(rippleColor), content, null)

fun Context.label(
    text: String,
    sizeSp: Number,
    color: Int = Pal.text,
    bold: Boolean = false,
    letterSpacing: Float = 0f
): TextView = TextView(this).apply {
    this.text = text
    setTextColor(color)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
    typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD)
    else Typeface.create("sans-serif", Typeface.NORMAL)
    if (letterSpacing != 0f) this.letterSpacing = letterSpacing
    includeFontPadding = false
}

fun Context.number(text: String, sizeSp: Number, color: Int = Pal.text): TextView =
    label(text, sizeSp, color, true).apply {
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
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
    animate().alpha(1f).translationY(0f).setDuration(320).setStartDelay(delay).start()
}

/** Anillo de cuenta regresiva dibujado a mano (sin dependencias). */
class RingView(context: Context) : View(context) {

    var fraction = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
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

    var accentStart: Int = Pal.violet
    var accentEnd: Int = Pal.mint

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
        bgPaint.color = 0x1FFFFFFF
        canvas.drawCircle(cx, cy, radius, bgPaint)

        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        arcPaint.style = Paint.Style.STROKE
        arcPaint.strokeWidth = stroke
        arcPaint.strokeCap = Paint.Cap.ROUND
        arcPaint.shader = LinearGradient(
            cx - radius, cy - radius, cx + radius, cy + radius,
            intArrayOf(accentStart, accentEnd), null, Shader.TileMode.CLAMP
        )
        canvas.drawArc(rect, -90f, 360f * fraction, false, arcPaint)

        bigPaint.color = Pal.text
        bigPaint.textAlign = Paint.Align.CENTER
        bigPaint.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        bigPaint.textSize = size * 0.20f
        val hasSmall = smallText.isNotEmpty()
        val bigY = cy + if (hasSmall) -size * 0.02f else bigPaint.textSize * 0.34f
        canvas.drawText(bigText, cx, bigY + bigPaint.textSize * 0.34f, bigPaint)

        if (hasSmall) {
            smallPaint.color = Pal.textDim
            smallPaint.textAlign = Paint.Align.CENTER
            smallPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            smallPaint.textSize = size * 0.075f
            canvas.drawText(smallText, cx, bigY + bigPaint.textSize * 0.34f + smallPaint.textSize * 1.6f, smallPaint)
        }
    }
}

/** Barra de avance redondeada con degradado. */
class BarView(context: Context) : View(context) {

    var progress = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var startColor: Int = Pal.violet
    var endColor: Int = Pal.mint
    var trackColor: Int = 0x22FFFFFF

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
            paint.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, startColor, endColor, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(RectF(0f, 0f, maxOf(w, h), h), r, r, paint)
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

    fun cover(ctx: Context, id: String, heightDp: Int): ImageView = ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(heightDp))
        val bmp = course(ctx, id)
        if (bmp != null) {
            setImageBitmap(bmp)
        } else {
            setBackgroundColor(Pal.surfaceHi)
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
    setBackgroundColor(0x1AFFFFFF)
}

fun FrameLayout.screen(): FrameLayout = this
