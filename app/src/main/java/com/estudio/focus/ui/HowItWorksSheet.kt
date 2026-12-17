package com.estudio.focus.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Hoja de "Como funciona": el texto largo que hoy vive dentro de la vista de Bloqueo.
 *
 * Es una sola hoja para toda la app: la abren la fila de Bloqueo (B5) y la de Ajustes (S5), asi
 * que no puede haber dos textos distintos contando lo mismo. El texto de abajo es el que estaba
 * en la vista principal, movido tal cual y ordenado en secciones cortas.
 *
 * Uso desde MainActivity:
 *   col.addView(HowItWorksSheet.row(this))   // la fila de 44 dp, dentro de una tarjeta
 * y la fila ya abre la hoja sola.
 */
object HowItWorksSheet {

    /** Fila de 44 dp con el titulo y el chevron. Abre la hoja al tocarla. */
    fun row(activity: Activity): View {
        val ctx = activity
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            minimumHeight = ctx.dp(44)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(44)
            )
            setOnClickListener { show(activity) }
            pressFeedback(0.98f)
        }
        row.addView(
            ctx.label("Cómo funciona", Theme.Type.bodyStrong, Theme.Color.textHi, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(AppIcon(ctx, AppIcon.CHEVRON).apply {
            tint = Theme.Color.textLo
            sizeDp = 20
        })
        return row
    }

    fun show(activity: Activity) {
        var cerrar: (() -> Unit)? = null
        val content = build(activity) { cerrar?.invoke() }
        cerrar = SheetHost.show(activity, content)
    }

    private fun build(activity: Activity, dismiss: () -> Unit): View {
        val ctx = activity
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.l),
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.xxl)
            )
        }

        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            ctx.title("Cómo funciona", Theme.T.h1, Theme.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val close = FrameLayout(ctx).apply {
            isClickable = true
            setOnClickListener { dismiss() }
            pressFeedback(0.92f)
        }
        close.addView(AppIcon(ctx, AppIcon.CLOSE).apply {
            tint = Theme.textDim
            layoutParams = FrameLayout.LayoutParams(ctx.dp(20), ctx.dp(20)).apply {
                gravity = Gravity.CENTER
            }
        })
        head.addView(close, LinearLayout.LayoutParams(ctx.dp(44), ctx.dp(44)))
        col.addView(head)

        seccion(
            ctx, col, "Qué hace",
            "EstudioFocus bloquea las apps que te distraen mientras corre un bloque de estudio y " +
                "te trae de vuelta a la app si abres una. Fuera de los bloques no bloquea nada."
        )
        seccion(
            ctx, col, "Cuándo bloquea",
            "De lunes a viernes hay seis sesiones: cinco de 50 minutos y la última de 30, con " +
                "descansos de 10. El sábado son cuatro de 50. El domingo, los feriados y el día " +
                "del examen no hay bloqueo."
        )
        seccion(
            ctx, col, "Qué se bloquea",
            "Todo lo demás se bloquea: Instagram, WhatsApp, YouTube, el navegador, la pantalla " +
                "de inicio y también Ajustes (para que no puedas apagar el bloqueo en caliente). " +
                "Abrir una app bloqueada desde el cajón, desde la barra de abajo o volviendo de " +
                "recientes no sirve: vuelve la pantalla de estudio."
        )
        seccion(
            ctx, col, "Siempre permitido",
            "EstudioFocus, Gemini, el teclado, el teléfono y las emergencias, el reloj y las " +
                "alarmas, y los avisos del sistema."
        )
        seccion(
            ctx, col, "Cómo se apaga",
            "Salir de una sesión pide confirmar y escribir ESTUDIAR. Desactivar el bloqueo " +
                "automático usa el mismo trámite largo."
        )
        seccion(
            ctx, col, "Lo que Android no deja sin permisos especiales",
            "Sin ser administrador del dispositivo (device owner) la app no puede impedir que te " +
                "desinstalen la app o la fuercen a cerrarse, ni volver a encender el servicio de " +
                "accesibilidad sola si lo apagas desde Ajustes (por eso Ajustes queda bloqueado " +
                "durante la sesión), ni sobrevivir al modo seguro ni a un reinicio con el servicio " +
                "apagado, ni impedir que bajes la persiana de notificaciones. Con device owner sí " +
                "se puede todo eso, pero hay que configurarlo con el teléfono recién formateado y " +
                "un cable."
        )
        seccion(
            ctx, col, "Si cierras la app",
            "El bloqueo lo sostiene el servicio de accesibilidad, así que sigue funcionando con " +
                "la app cerrada. Si lo apagas desde los ajustes del teléfono, la app no puede " +
                "volver a encenderlo sola."
        )

        return col
    }

    private fun seccion(ctx: Activity, col: LinearLayout, titulo: String, texto: String) {
        col.addView(
            ctx.section(titulo).apply {
                setPadding(0, ctx.dp(Theme.Sp.xl), 0, ctx.dp(Theme.Sp.s))
            }
        )
        col.addView(
            ctx.label(texto, Theme.Type.body, Theme.Color.textMid).apply {
                setLineSpacing(ctx.fpx(Theme.Sp.xs), 1f)
            }
        )
    }
}
