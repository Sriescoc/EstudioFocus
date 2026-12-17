package com.estudio.focus.ui

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.estudio.focus.data.Store

/**
 * Deshacer un desmarcado. Aparece solo cuando se desmarca (nunca al marcar), vive 4 segundos
 * y una franja nueva reemplaza a la anterior, que queda confirmada.
 *
 * La franja se cuelga de un FrameLayout que ya existe en cada pantalla, con 8 dp de aire
 * sobre el borde de abajo: en Hoy ese borde es el borde superior del dock.
 */
class UndoBar(
    context: Context,
    message: String,
    private val onUndo: () -> Unit
) : LinearLayout(context) {

    companion object {
        const val HEIGHT_DP = 48
        const val LIFE_MS = 4000L
    }

    private val vencida = Runnable { dismiss() }

    init {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(Theme.Color.ink3, Theme.R.inner)
        setPadding(context.dp(16), 0, context.dp(4), 0)

        val texto = context.label(message, Theme.Type.body, Theme.Color.textMid).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(texto, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // La accion va en text-hi y no en el acento: en Hoy el acento ya lo usan el boton
        // primario y el anillo, y son los dos unicos que el criterio permite por pantalla.
        val accion = context.label("Deshacer", Theme.Type.bodyStrong, Theme.Color.textHi, true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setPadding(context.dp(16), 0, context.dp(16), 0)
            setOnClickListener { undo() }
            pressFeedback(0.95f)
        }
        addView(accion, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT
        ))
    }

    fun attach(host: FrameLayout, bottomMarginPx: Int) {
        host.addView(this, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, context.dp(HEIGHT_DP)
        ).apply {
            gravity = Gravity.BOTTOM
            bottomMargin = bottomMarginPx
            marginStart = context.dp(Theme.Sp.xl)
            marginEnd = context.dp(Theme.Sp.xl)
        })
        alpha = 0f
        translationY = context.dp(Theme.Sp.s).toFloat()
        animate().alpha(1f).translationY(0f)
            .setDuration(Theme.Motion.dur(context, Theme.Motion.enter))
            .setInterpolator(Theme.Motion.standard())
            .start()
        postDelayed(vencida, LIFE_MS)
    }

    private fun undo() {
        removeCallbacks(vencida)
        Undo.forget(this)
        // Deshacer vuelve a marcar: el mismo tick y el mismo CONFIRM del marcar.
        Sound.play(com.estudio.focus.R.raw.sf_mark)
        Haptics.marked(this)
        animate().alpha(0f).translationY(context.dp(Theme.Sp.s).toFloat())
            .setDuration(Theme.Motion.dur(context, Theme.Motion.pressOut))
            .withEndAction { quitar() }.start()
        onUndo()
    }

    /** Se va sola a los 4 segundos: el desmarcado queda firme. */
    fun dismiss() {
        removeCallbacks(vencida)
        Undo.forget(this)
        animate().alpha(0f).translationY(context.dp(Theme.Sp.s).toFloat())
            .setDuration(Theme.Motion.dur(context, Theme.Motion.pressOut))
            .withEndAction { quitar() }.start()
    }

    /** La reemplaza una franja nueva: se va en el acto y el desmarcado anterior queda firme. */
    fun dismissNow() {
        removeCallbacks(vencida)
        Undo.forget(this)
        quitar()
    }

    private fun quitar() {
        (parent as? ViewGroup)?.removeView(this)
    }
}

/**
 * Punto unico del deshacer. Un desmarcado en Curso, en la ficha del item o en Hoy pasa por
 * aca, asi los tres caminos devuelven el item, los conteos y vuelven a guardar igual.
 */
object Undo {

    private var current: UndoBar? = null

    /**
     * Avisa que se acaba de desmarcar el item `n`. `onRestored` se llama cuando el usuario
     * toca Deshacer y el estado ya volvio a estar guardado: la pantalla tiene que recargar
     * el estado y volver a pintar sus numeros.
     */
    fun unmarked(
        host: FrameLayout,
        bottomMarginPx: Int,
        courseId: String,
        ayudantia: Boolean,
        n: Int,
        onRestored: () -> Unit
    ) {
        val ctx = host.context
        current?.dismissNow()
        val mensaje = if (ayudantia) "Desmarcaste la ayudantía $n" else "Desmarcaste la clase $n"
        val bar = UndoBar(ctx, mensaje) {
            val st = Store.load(ctx)
            st.course(courseId)?.let { c ->
                if (ayudantia) c.doneAyudantias.add(n) else c.doneClases.add(n)
                st.addMark(1)
                Store.save(ctx, st)
            }
            onRestored()
        }
        current = bar
        bar.attach(host, bottomMarginPx)
    }

    /** Se va la franja que este mostrando, sin deshacer nada. Se usa al cerrar una hoja. */
    fun dismissCurrent() {
        current?.dismissNow()
    }

    internal fun forget(bar: UndoBar) {
        if (current === bar) current = null
    }
}
