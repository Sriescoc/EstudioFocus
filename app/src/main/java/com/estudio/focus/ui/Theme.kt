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

    // =====================================================================================
    // Tokens. Estos son los nombres y los valores del sistema de diseno; el resto del codigo
    // sigue usando los alias de abajo, asi que este cambio no mueve un pixel.
    // =====================================================================================

    /** Un acento y siete neutros. Sin degradados: el color no se mezcla, se elige. */
    object Color {
        const val ink0 = 0xFF08080C.toInt()      // fondo de la app
        const val ink1 = 0xFF0D0E14.toInt()      // barras, hojas, dock
        const val ink2 = 0xFF14151D.toInt()      // tarjetas
        const val ink3 = 0xFF1C1E28.toInt()      // tarjetas elevadas, campos
        const val ink4 = 0xFF262834.toInt()      // borde de 1 px
        const val textHi = 0xFFF5F6FA.toInt()
        const val textMid = 0xFF9A9DAE.toInt()
        const val textLo = 0xFF8A8F9E.toInt()
        const val accent = 0xFF43E0C8.toInt()    // el unico acento
        const val accentInk = 0xFF06110F.toInt() // texto sobre el acento
        const val accentDeep = 0xFF0F3B36.toInt()
        /**
         * El acento al 35% sobre ink-0: el mismo relleno apagado que dejaba el alfa 0,35 en la
         * vista entera. Va como color para poder apagar el relleno sin apagar la etiqueta, que
         * con el alfa se quedaba en 1,33:1 contra el relleno.
         */
        const val accentDim = 0xFF1D544E.toInt()
        const val warn = 0xFFFFB86B.toInt()      // atrasado / aviso (ambar, no azul)
        const val danger = 0xFFFF5A6E.toInt()
        const val hairline = 0x14FFFFFF           // separador interno
        // Velos y tintes con nombre: ningun hex suelto fuera de este archivo.
        const val white8 = 0x14FFFFFF
        const val white10 = 0x1AFFFFFF
        const val white12 = 0x1FFFFFFF
        const val white13 = 0x22FFFFFF
        const val white20 = 0x33FFFFFF
        const val white31 = 0x4DFFFFFF
        const val black14 = 0x24000000
        const val black18 = 0x2E000000
        const val black50 = 0x80000000.toInt()
        const val black66 = 0xA8000000.toInt()
        const val black78 = 0xC8000000.toInt()
        const val scrim = 0xCC000000.toInt()
        const val handle = 0x4DFFFFFF
        const val accent8 = 0x1443E0C8
        const val accent13 = 0x2243E0C8
        const val accentTint = 0x1F43E0C0
        const val transparent = 0x00000000
        const val white = 0xFFFFFFFF.toInt()
    }

    /** Nueve estilos de tipo. Son los unicos tamanos de la app: nada bajo 11 ni sobre 44. */
    object Type {
        const val numeralXl = 44f   // la cifra que manda en la pantalla
        const val numeralL = 32f    // cifras grandes de tarjeta
        const val numeralM = 26f    // cifras medianas
        const val title = 20f       // titulo de pantalla, 700
        const val headline = 16f    // titulo de tarjeta, 600
        const val bodyStrong = 14f  // texto con peso, 600
        const val body = 14f        // texto corrido, 400
        const val label = 12f       // etiqueta de seccion, 600, tracking 0.06
        const val caption = 11f     // lo mas chico permitido, 500
    }

    object Space {
        const val xxs = 2
        const val xs = 4
        const val s = 8
        const val m = 12
        const val l = 16
        const val xl = 20
        const val xxl = 28
        const val xxxl = 36
    }

    object Radius {
        const val card = 20
        const val sheet = 24
        const val inner = 14
        const val button = 16
        const val chip = 100
    }

    /**
     * Duraciones y curvas. Ninguna animacion usa un numero suelto: todo sale de aca.
     * scale() devuelve 0 cuando el telefono tiene las animaciones apagadas.
     */
    object Motion {
        const val fast = 120
        const val base = 180
        const val slow = 260
        const val sheetSettle = 260
        const val stagger = 40
        // Duraciones nombradas: ninguna animacion usa un numero suelto.
        const val press = 90
        const val pressOut = 140
        const val enter = 220
        const val move = 240            // cruce entre pestanas
        const val enterLong = 320
        const val count = 420
        const val countLong = 760
        const val ring = 500
        const val bar = 800
        const val pulse = 900
        const val staggerBase = 60
        const val staggerStep = 55

        fun standard(): android.view.animation.Interpolator =
            android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)

        fun enter(): android.view.animation.Interpolator =
            android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)

        fun exit(): android.view.animation.Interpolator =
            android.view.animation.PathInterpolator(0.4f, 0f, 1f, 1f)

        /** Curva del pulso largo del anillo: antes AccelerateDecelerate, ahora un token. */
        fun pulseCurve(): android.view.animation.Interpolator =
            android.view.animation.PathInterpolator(0.4f, 0f, 0.6f, 1f)

        /** Frenada un poco mas marcada para los numeros: antes DecelerateInterpolator(1.7). */
        fun overshoot(): android.view.animation.Interpolator =
            android.view.animation.DecelerateInterpolator(1.7f)

        /** 1 con animaciones normales, 0 si el sistema las tiene apagadas. */
        fun scale(context: Context): Float = try {
            val v = android.provider.Settings.Global.getFloat(
                context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            )
            if (v <= 0f) 0f else 1f
        } catch (e: Exception) {
            1f
        }

        fun dur(context: Context, ms: Int): Long = (ms * scale(context)).toLong()
    }

    // --- alias: los nombres de antes siguen funcionando y apuntan a los tokens ------------
    val bg = Color.ink0
    val bgSoft = Color.ink1
    val surface = Color.ink2
    val surfaceHi = Color.ink3
    val stroke = Color.ink4
    val strokeSoft = Color.hairline
    val text = Color.textHi
    val textDim = Color.textMid
    val textFaint = Color.textLo
    val accent = Color.accent
    val accentDeep = Color.accentDeep
    val danger = Color.danger

    object Sp {
        const val xxs = Space.xxs
        const val xs = Space.xs
        const val s = Space.s
        const val m = Space.m
        const val l = Space.l
        const val xl = Space.xl
        const val xxl = Space.xxl
        const val xxxl = Space.xxxl
    }

    object R {
        const val card = Radius.card
        const val sheet = Radius.sheet
        const val inner = Radius.inner
        const val button = Radius.button
        const val chip = Radius.chip
    }

    object T {
        const val display = Type.numeralM
        const val number = Type.numeralM
        const val h1 = Type.title
        const val h2 = Type.headline
        const val body = Type.body
        const val bodyS = Type.bodyStrong
        const val label = Type.label
        const val caption = Type.caption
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
fun Context.number(text: String, size: Float = Theme.T.display, color: Int = Theme.text): TextView {
    val ctx = this
    return label(text, size, color, false).apply {
        typeface = Fuente.de(ctx, 500)
    }
}

/** Tarjeta: superficie + borde de 1 px, con aire adentro. */
fun Context.cardBox(padH: Int = Theme.Sp.l, padV: Int = Theme.Sp.l, top: Int = 0, bottom: Int = Theme.Sp.m): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = outlined(Theme.surface, Theme.R.card, 1f, Theme.Color.white8)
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
    // 16 y no 14: a 14 la etiqueta de un boton de 56 dp se lee como rotulo de tarjeta.
    label(text, 16f, 0xFF06110F.toInt(), true).apply {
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
                v.animate().scaleX(scale).scaleY(scale)
                    .setDuration(Theme.Motion.dur(v.context, Theme.Motion.press))
                    .setInterpolator(Theme.Motion.standard()).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.animate().scaleX(1f).scaleY(1f)
                    .setDuration(Theme.Motion.dur(v.context, Theme.Motion.pressOut))
                    .setInterpolator(Theme.Motion.standard()).start()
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
    animate().alpha(1f).translationY(0f).setDuration(Theme.Motion.dur(context, Theme.Motion.enter))
        .setStartDelay(delay).setInterpolator(Theme.Motion.standard()).start()
}

/** Contador que sube o baja hasta el numero nuevo en vez de saltar. */
fun TextView.countTo(target: Int, suffix: String = "", duration: Long = -1L) {
    val from = (tag as? Int) ?: target
    tag = target
    if (from == target) {
        text = "$target$suffix"
        return
    }
    val anim = android.animation.ValueAnimator.ofInt(from, target)
    anim.duration = if (duration > 0) duration else Theme.Motion.dur(context, Theme.Motion.count)
    anim.interpolator = Theme.Motion.standard()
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
