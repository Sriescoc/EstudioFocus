package com.estudio.focus.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.estudio.focus.data.Store
import com.estudio.focus.model.AppState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Hoja de Ajustes, punto por punto de la seccion 8 del documento de P2.
 *
 * Es una hoja dentro de la ventana de MainActivity (no un AlertDialog y no una actividad nueva):
 * se monta sobre el decor de la actividad, con velo, y se cierra tocando fuera o con la X.
 * El estado sale de AppState y se guarda con Store.save: no hay una copia paralela de nada.
 *
 * No toca Theme.kt ni Ui.kt: usa los tokens y los widgets que ya existen, y solo agrega lo que
 * no habia (una fila con interruptor, la X de cerrar y el boton en danger).
 */
object SettingsSheet {

    private val fechaLarga: SimpleDateFormat =
        SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CL"))

    /**
     * Abre la hoja sobre la actividad.
     * [onChanged] se llama cuando cambio algo que la pantalla de atras tiene que volver a pintar.
     */
    fun show(activity: Activity, state: AppState, onChanged: () -> Unit) {
        var cerrar: (() -> Unit)? = null
        val content = build(activity, state, onChanged) { cerrar?.invoke() }
        cerrar = SheetHost.show(activity, content)
    }

    private fun build(
        activity: Activity,
        state: AppState,
        onChanged: () -> Unit,
        dismiss: () -> Unit
    ): View {
        val ctx = activity
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.l),
                ctx.dp(Theme.Sp.xl), ctx.dp(Theme.Sp.xxl)
            )
        }

        // ---- Encabezado: titulo y X de 44 dp ------------------------------------------------
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            ctx.title("Ajustes", Theme.T.h1, Theme.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val close = FrameLayout(ctx).apply {
            isClickable = true
            setOnClickListener { dismiss() }
            pressFeedback(0.92f)
        }
        close.addView(
            AppIcon(ctx, AppIcon.CLOSE).apply {
                tint = Theme.textDim
                layoutParams = FrameLayout.LayoutParams(ctx.dp(20), ctx.dp(20)).apply {
                    gravity = Gravity.CENTER
                }
            }
        )
        head.addView(close, LinearLayout.LayoutParams(ctx.dp(44), ctx.dp(44)))
        col.addView(head)

        // ---- S2 y S3: fecha del examen ------------------------------------------------------
        col.addView(
            ctx.section("Examen").apply {
                setPadding(0, ctx.dp(Theme.Sp.l), 0, ctx.dp(Theme.Sp.s))
            }
        )
        val examCard = ctx.cardBox(Theme.Sp.l, Theme.Sp.l, bottom = 0)
        val examRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            minimumHeight = ctx.dp(44)
        }
        val examTexts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        examTexts.addView(ctx.label("Fecha del examen", Theme.Type.bodyStrong, Theme.Color.textHi, true))
        val examValue = ctx.label(
            fechaLarga.format(Date(state.examMillis)), Theme.Type.body, Theme.Color.textMid
        ).apply { setPadding(0, ctx.dp(Theme.Sp.xxs), 0, 0) }
        examTexts.addView(examValue)
        examRow.addView(
            examTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        examRow.addView(AppIcon(ctx, AppIcon.CHEVRON).apply {
            tint = Theme.Color.textLo
            sizeDp = 20
        })
        examRow.setOnClickListener { pickExamDate(activity, state, examValue, onChanged) }
        examCard.addView(examRow)
        col.addView(examCard)

        // ---- S4: los dos recordatorios, apagados por defecto --------------------------------
        col.addView(
            ctx.section("Recordatorios").apply {
                setPadding(0, ctx.dp(Theme.Sp.xl), 0, ctx.dp(Theme.Sp.s))
            }
        )
        val remCard = ctx.cardBox(Theme.Sp.l, Theme.Sp.s, bottom = 0)
        val nota = ctx.label("", Theme.Type.caption, Theme.Color.danger).apply {
            visibility = View.GONE
            setPadding(0, ctx.dp(Theme.Sp.s), 0, 0)
        }
        remCard.addView(
            switchRow(
                activity, nota, Reminders.BLOCK_START,
                "Al empezar cada bloque",
                "Un aviso cuando arranca cada bloque de estudio del día."
            )
        )
        remCard.addView(ctx.hairline(Theme.Sp.s, Theme.Sp.s))
        remCard.addView(
            switchRow(
                activity, nota, Reminders.DAY_CLOSE,
                "Al cerrar el día",
                "Un aviso al final del día, solo si te falta marcar algo."
            )
        )
        remCard.addView(nota)
        col.addView(remCard)

        // ---- Sonido y vibracion: un solo interruptor para las dos cosas, apagado por defecto --
        // El campo es soundOn en state_v2 (aditivo, default false). Al encender o apagar se
        // avisa a Sound en el acto; el resto de los disparos los pone el primero.
        col.addView(
            ctx.section("Sonido").apply {
                setPadding(0, ctx.dp(Theme.Sp.xl), 0, ctx.dp(Theme.Sp.s))
            }
        )
        val soundCard = ctx.cardBox(Theme.Sp.l, Theme.Sp.s, bottom = 0)
        val soundRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            minimumHeight = ctx.dp(48)
            setPadding(0, ctx.dp(Theme.Sp.s), 0, ctx.dp(Theme.Sp.s))
        }
        val soundTexts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        soundTexts.addView(
            ctx.label("Sonido y vibración", Theme.Type.bodyStrong, Theme.Color.textHi, true)
        )
        soundTexts.addView(
            ctx.label(
                "Suena solo con el timbre del teléfono en Normal.",
                Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, ctx.dp(Theme.Sp.xxs), 0, 0) }
        )
        soundRow.addView(
            soundTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = ctx.dp(Theme.Sp.m) }
        )
        val soundSwitch = SwitchTrack(ctx).apply { setChecked(state.soundOn, false) }
        soundRow.addView(soundSwitch)
        soundRow.setOnClickListener {
            val encender = !state.soundOn
            state.soundOn = encender
            Store.save(ctx, state)
            Sound.setEnabled(encender)
            Haptics.setEnabled(encender)
            soundSwitch.setChecked(encender)
        }
        soundCard.addView(soundRow)
        col.addView(soundCard)

        // ---- S5: la misma hoja de "Como funciona" que en Bloqueo ----------------------------
        col.addView(
            ctx.section("La app").apply {
                setPadding(0, ctx.dp(Theme.Sp.xl), 0, ctx.dp(Theme.Sp.s))
            }
        )
        val howCard = ctx.cardBox(Theme.Sp.l, Theme.Sp.xs, bottom = 0)
        howCard.addView(HowItWorksSheet.row(activity))
        col.addView(howCard)

        // ---- S6: reiniciar el plan, en danger y con la palabra ------------------------------
        col.addView(
            ctx.section("El plan").apply {
                setPadding(0, ctx.dp(Theme.Sp.xl), 0, ctx.dp(Theme.Sp.s))
            }
        )
        val resetCard = ctx.cardBox(Theme.Sp.l, Theme.Sp.l, bottom = 0)
        val marcas = state.totalHechos
        val racha = state.streakDays()
        val reset = ctx.label("Reiniciar el plan", Theme.Type.bodyStrong, Theme.Color.danger, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = ctx.dp(48)
            isClickable = true
            background = pressable(
                outlined(Color.TRANSPARENT, Theme.R.button, 1f, Theme.Color.danger)
            )
            pressFeedback()
            setOnClickListener {
                ConfirmFlow.run(
                    activity,
                    "Reiniciar el plan",
                    mensajeDeBorrado(marcas, racha)
                ) {
                    reiniciarPlan(activity, state)
                    onChanged()
                    dismiss()
                }
            }
        }
        resetCard.addView(reset)
        col.addView(resetCard)

        // ---- S7: version ----------------------------------------------------------------
        col.addView(
            ctx.label("Versión ${versionName(activity)}", Theme.Type.caption, Theme.Color.textLo)
                .apply { setPadding(0, ctx.dp(Theme.Sp.xl), 0, 0) }
        )

        return col
    }

    /** Una fila con su interruptor. Toda la fila es la zona de toque, no solo el interruptor. */
    private fun switchRow(
        activity: Activity,
        nota: TextView,
        kind: String,
        titulo: String,
        detalle: String
    ): View {
        val ctx = activity
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            minimumHeight = ctx.dp(48)
            setPadding(0, ctx.dp(Theme.Sp.s), 0, ctx.dp(Theme.Sp.s))
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(ctx.label(titulo, Theme.Type.bodyStrong, Theme.Color.textHi, true))
        texts.addView(
            ctx.label(detalle, Theme.Type.caption, Theme.Color.textMid)
                .apply { setPadding(0, ctx.dp(Theme.Sp.xxs), 0, 0) }
        )
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = ctx.dp(Theme.Sp.m) }
        )
        val sw = SwitchTrack(ctx).apply { setChecked(Reminders.isOn(ctx, kind), false) }
        row.addView(sw)
        row.setOnClickListener {
            val quiere = !Reminders.isOn(ctx, kind)
            Reminders.setOn(ctx, kind, quiere) { quedoEncendido ->
                sw.setChecked(quedoEncendido)
                if (quiere && !quedoEncendido) {
                    nota.text = "Sin el permiso de avisos no puedo avisarte. El recordatorio queda apagado."
                    nota.visibility = View.VISIBLE
                } else {
                    nota.visibility = View.GONE
                }
            }
        }
        return row
    }

    /** S2: al tocar abre el calendario del sistema. S3: la fecha se guarda con la hora 09:00. */
    private fun pickExamDate(
        activity: Activity,
        state: AppState,
        value: TextView,
        onChanged: () -> Unit
    ) {
        val cal = Calendar.getInstance().apply { timeInMillis = state.examMillis }
        val picker = DatePickerDialog(activity, { _, year, month, day ->
            val nuevo = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            state.examMillis = nuevo.timeInMillis
            Store.save(activity, state)
            value.text = fechaLarga.format(Date(state.examMillis))
            onChanged()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
        picker.show()
    }

    /** S6: la segunda linea dice que se borra, con las cifras reales del estado. */
    private fun mensajeDeBorrado(marcas: Int, racha: Int): String {
        val rachaTexto = if (racha == 1) "1 día" else "$racha días"
        return if (marcas <= 0) {
            "Se borra el avance de los ocho ramos y el plan vuelve a empezar hoy. La racha queda en cero."
        } else {
            "Se borran las $marcas marcas y la racha de $rachaTexto. El plan vuelve a empezar hoy y la meta se reparte de nuevo."
        }
    }

    /**
     * Deja el plan como el primer dia: sin marcas, sin libro por dia y sin cuota congelada.
     * Se congela de nuevo al final para que la meta de hoy no quede en cero.
     */
    private fun reiniciarPlan(activity: Activity, state: AppState) {
        for (c in state.courses) {
            c.doneClases.clear()
            c.doneAyudantias.clear()
            c.lastStudied = 0L
        }
        state.marksByDay.clear()
        state.planStartMillis = 0L
        state.quotaWeekday = 0
        state.quotaSaturday = 0
        state.quotaFrozen = false
        state.sessionSkippedUntil = 0L
        state.testLockUntil = 0L
        state.freezeQuota()
        Store.save(activity, state)
    }

    @Suppress("DEPRECATION")
    private fun versionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }
}

/**
 * Interruptor dibujado a mano: 44 x 26 dp, pista ink-4 apagada y acento encendida, perilla
 * que se mueve en [Theme.Motion.base]. No es clickeable por si solo: la zona de toque es la fila.
 */
internal class SwitchTrack(context: Context) : View(context) {

    private var encendido = false
    private var t = 0f
    private var anim: android.animation.ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setChecked(value: Boolean, animate: Boolean = true) {
        if (encendido == value && anim == null) {
            t = if (value) 1f else 0f
            invalidate()
            return
        }
        encendido = value
        val destino = if (value) 1f else 0f
        anim?.cancel()
        anim = null
        if (!animate || Theme.Motion.scale(context) == 0f) {
            t = destino
            invalidate()
            return
        }
        anim = android.animation.ValueAnimator.ofFloat(t, destino).apply {
            duration = Theme.Motion.dur(context, Theme.Motion.base)
            interpolator = Theme.Motion.standard()
            addUpdateListener { a ->
                t = a.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(44), context.dp(26))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        paint.style = Paint.Style.FILL
        paint.color = if (t > 0.5f) Theme.Color.accent else Theme.Color.ink4
        canvas.drawRoundRect(0f, 0f, w, h, r, r, paint)
        val pad = context.dp(3).toFloat()
        val knob = r - pad
        val cx = pad + knob + (w - pad * 2f - knob * 2f) * t
        paint.color = if (t > 0.5f) Theme.Color.accentInk else Theme.Color.textMid
        canvas.drawCircle(cx, h / 2f, knob, paint)
    }
}

/**
 * Monta una hoja inferior sobre la ventana de la actividad y devuelve la funcion para cerrarla.
 * El velo es ink-0 con alfa, y la hoja entra desde abajo con los tokens de movimiento.
 */
internal object SheetHost {

    fun show(activity: Activity, content: View): () -> Unit {
        val parent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return {}
        val host = FrameLayout(activity)

        val scrim = View(activity).apply {
            setBackgroundColor(Theme.Color.ink0)
            alpha = 0f
            isClickable = true
        }
        host.addView(
            scrim,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedTop(activity, Theme.Color.ink1, Theme.R.sheet)
        }
        val scroll = ScrollView(activity).apply { isVerticalScrollBarEnabled = false }
        scroll.addView(content)
        sheet.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        host.addView(
            sheet,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.BOTTOM }
        )
        parent.addView(
            host,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        var cerrada = false
        val cerrar: () -> Unit = {
            if (!cerrada) {
                cerrada = true
                scrim.animate().alpha(0f)
                    .setDuration(Theme.Motion.dur(activity, Theme.Motion.base)).start()
                sheet.animate().translationY(sheet.height.toFloat())
                    .setDuration(Theme.Motion.dur(activity, Theme.Motion.base))
                    .setInterpolator(Theme.Motion.exit())
                    .withEndAction { (host.parent as? ViewGroup)?.removeView(host) }
                    .start()
            }
        }
        scrim.setOnClickListener { cerrar() }

        sheet.post {
            val maxAlto = (activity.resources.displayMetrics.heightPixels * 0.86f).toInt()
            if (sheet.height > maxAlto) {
                val lp = sheet.layoutParams as FrameLayout.LayoutParams
                lp.height = maxAlto
                sheet.layoutParams = lp
                sheet.requestLayout()
            }
            sheet.translationY = sheet.height.toFloat()
            sheet.animate().translationY(0f)
                .setDuration(Theme.Motion.dur(activity, Theme.Motion.sheetSettle))
                .setInterpolator(Theme.Motion.enter()).start()
            scrim.animate().alpha(0.6f)
                .setDuration(Theme.Motion.dur(activity, Theme.Motion.sheetSettle)).start()
        }
        return cerrar
    }

    /** Esquinas de arriba redondeadas y de abajo rectas: es una hoja, no una tarjeta. */
    private fun roundedTop(ctx: Context, fill: Int, radius: Number): GradientDrawable {
        val r = ctx.fpx(radius)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
    }
}
