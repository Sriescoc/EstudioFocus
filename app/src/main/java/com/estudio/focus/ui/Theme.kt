package com.estudio.focus.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Sistema de diseno de EstudioFocus.
 *
 * Reglas: un solo color de acento sobre una paleta oscura de grises calidos; una escala de
 * tipos corta (numeros grandes, etiquetas chicas y calladas); una escala de espaciado de 4;
 * profundidad por capas y contraste (superficie + borde de 1 px), nunca por sombras ni brillos.
 */
object Theme {

    // --- color -------------------------------------------------------------------------
    val bg = 0xFF08080C.toInt()          // fondo de la app
    val bgSoft = 0xFF0D0E14.toInt()      // fondo de barras y hojas
    val surface = 0xFF14151D.toInt()     // tarjetas
    val surfaceHi = 0xFF1C1E28.toInt()   // tarjetas elevadas, campos
    val stroke = 0xFF262834.toInt()      // borde de 1 px
    val strokeSoft = 0x14FFFFFF           // separadores internos
    val text = 0xFFF5F6FA.toInt()
    val textDim = 0xFF9A9DAE.toInt()
    val textFaint = 0xFF6B6E7E.toInt()
    val accent = 0xFF43E0C8.toInt()      // el unico acento
    val accentDeep = 0xFF0F3B36.toInt()  // relleno tenue del acento
    val danger = 0xFFFF5A6E.toInt()

    // --- espaciado ---------------------------------------------------------------------
    object Sp {
        const val xxs = 2
        const val xs = 4
        const val s = 8
        const val m = 12
        const val l = 16
        const val xl = 20
        const val xxl = 28
        const val xxxl = 36
    }

    // --- radios ------------------------------------------------------------------------
    object R {
        const val card = 20
        const val inner = 14
        const val button = 16
        const val chip = 100
    }

    // --- tipos -------------------------------------------------------------------------
    /** Escala de tipos: pocos tamanos, pesos claros. */
    object T {
        const val display = 34f
        const val number = 26f
        const val h1 = 22f
        const val h2 = 17f
        const val body = 14f
        const val bodyS = 13f
        const val label = 12f
        const val caption = 11f
    }
}

/** Texto con la escala del sistema. */
fun Context.title(text: String, size: Float = Theme.T.h1, color: Int = Theme.text): TextView =
    label(text, size, color, true)

fun Context.body(text: String, color: Int = Theme.textDim, size: Float = Theme.T.bodyS): TextView =
    label(text, size, color)

fun Context.section(text: String): TextView =
    label(text.uppercase(), Theme.T.caption, Theme.textFaint, true, 0.10f)

/** Numero grande, ligero, para cifras que importan. */
fun Context.number(text: String, size: Float = Theme.T.display, color: Int = Theme.text): TextView =
    label(text, size, color, false).apply {
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    }

/** Tarjeta: superficie + borde de 1 px, con aire adentro. */
fun Context.cardBox(padH: Int = Theme.Sp.l, padV: Int = Theme.Sp.l, top: Int = 0, bottom: Int = Theme.Sp.m): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = outlined(Theme.surface, Theme.R.card, 1f, Theme.stroke)
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }
    }

/** Boton principal: relleno con el acento y texto oscuro. */
fun Context.buttonPrimary(text: String, onClick: () -> Unit): TextView =
    label(text, Theme.T.bodyS, 0xFF06110F.toInt(), true).apply {
        gravity = android.view.Gravity.CENTER
        background = pressable(rounded(Theme.accent, Theme.R.button))
        setPadding(dp(Theme.Sp.l), dp(13), dp(Theme.Sp.l), dp(13))
        isClickable = true
        setOnClickListener { onClick() }
        pressFeedback()
    }

/** Boton secundario: borde fino, sin relleno. */
fun Context.buttonGhost(text: String, onClick: () -> Unit): TextView =
    label(text, Theme.T.bodyS, Theme.text, true).apply {
        gravity = android.view.Gravity.CENTER
        background = pressable(outlined(0x00000000, Theme.R.button, 1f, Theme.stroke))
        setPadding(dp(Theme.Sp.l), dp(13), dp(Theme.Sp.l), dp(13))
        isClickable = true
        setOnClickListener { onClick() }
        pressFeedback()
    }

/** Etiqueta pequena en pastilla, para estados. */
fun Context.chip(text: String, color: Int = Theme.accent): TextView =
    label(text, Theme.T.caption, color, true, 0.04f).apply {
        background = outlined(0x00000000, Theme.R.chip, 1f, color and 0x66FFFFFF)
        setPadding(dp(10), dp(5), dp(10), dp(5))
    }

/**
 * Respuesta al toque: se achica un poco y da un golpe de vibracion corto.
 * El ripple lo pone el fondo (pressable); esto agrega la escala y el haptico.
 */
fun View.pressFeedback(scale: Float = 0.97f) {
    setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.animate().scaleX(scale).scaleY(scale).setDuration(90)
                    .setInterpolator(DecelerateInterpolator()).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.animate().scaleX(1f).scaleY(1f).setDuration(140)
                    .setInterpolator(DecelerateInterpolator()).start()
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    v.performHapticFeedback(
                        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
                        else HapticFeedbackConstants.VIRTUAL_KEY
                    )
                }
            }
        }
        false
    }
}

/** Entrada suave de una pantalla: aparece y sube unos pixeles. */
fun View.enterScreen(delay: Long = 0L) {
    alpha = 0f
    translationY = context.dp(10).toFloat()
    animate().alpha(1f).translationY(0f).setDuration(220)
        .setStartDelay(delay).setInterpolator(DecelerateInterpolator()).start()
}

/** Contador que sube o baja hasta el numero nuevo en vez de saltar. */
fun TextView.countTo(target: Int, suffix: String = "", duration: Long = 420) {
    val from = (tag as? Int) ?: target
    tag = target
    if (from == target) {
        text = "$target$suffix"
        return
    }
    val anim = android.animation.ValueAnimator.ofInt(from, target)
    anim.duration = duration
    anim.interpolator = DecelerateInterpolator()
    anim.addUpdateListener { a ->
        text = "${a.animatedValue}$suffix"
    }
    anim.start()
}

/** Barra fina de 1 px que se puede usar como separador dentro de una tarjeta. */
fun Context.hairline(top: Int = Theme.Sp.m, bottom: Int = Theme.Sp.m): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }
    setBackgroundColor(Theme.strokeSoft)
}
