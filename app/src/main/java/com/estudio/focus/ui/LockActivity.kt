package com.estudio.focus.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.estudio.focus.data.Store
import com.estudio.focus.logic.BlockRules
import com.estudio.focus.logic.DemoLock
import com.estudio.focus.logic.Phase
import com.estudio.focus.logic.Schedule
import com.estudio.focus.logic.Status
import com.estudio.focus.model.AppState
import com.estudio.focus.service.NowPlaying

/**
 * Pantalla de bloqueo de estudio: solo cuenta regresiva, controles de musica y Gemini.
 */
class LockActivity : Activity() {

    private lateinit var state: AppState
    private var preview = false
    private var ring: RingView? = null
    private var tvRamo: TextView? = null
    private var tvTrack: TextView? = null
    private var btnPlay: FrameLayout? = null
    private var tvBlocked: TextView? = null
    private var blockedPkg: String? = null
    private var escena: HeroScene? = null
    private var fasePintada: com.estudio.focus.logic.Phase? = null
    private var fallbackEnd = 0L

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.Color.ink0
        window.navigationBarColor = Theme.Color.ink0
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        state = Store.load(this)
        preview = intent?.getBooleanExtra("preview", false) ?: false
        blockedPkg = intent?.getStringExtra("blocked")
        fallbackEnd = System.currentTimeMillis() + 25 * 60_000L
        setContentView(build())
    }

    override fun onResume() {
        super.onResume()
        isShowing = true
        state = Store.load(this)
        escena?.setResumed(true)
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        isShowing = false
        // La escena deja de pedir cuadros con la pantalla apagada o en segundo plano.
        escena?.setResumed(false)
        handler.removeCallbacks(ticker)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        blockedPkg = intent?.getStringExtra("blocked")
        updateBlockedLabel()
    }

    private fun updateBlockedLabel() {
        val tv = tvBlocked ?: return
        val pkg = blockedPkg
        if (preview || pkg.isNullOrBlank()) {
            tv.visibility = View.GONE
            return
        }
        val name = BlockRules.label(this, pkg)
        tv.text = if (name != null) "Se bloqueó: $name" else "Se bloqueó una app"
        tv.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        super.onDestroy()
        isShowing = false
    }

    @Deprecated("La pantalla de bloqueo no se cierra con atras")
    override fun onBackPressed() {
        if (preview) {
            finish()
        } else {
            handler.postDelayed({
                android.widget.Toast.makeText(
                    this, "Estás en una sesión de estudio.", android.widget.Toast.LENGTH_SHORT
                ).show()
            }, 10)
        }
    }

    private fun refresh() {
        val st = Schedule.status(state)
        // La misma escena que Hoy, sin videos: se vuelve a pintar solo cuando cambia la fase.
        if (fasePintada != st.phase) {
            fasePintada = st.phase
            escena?.let { EscenaHoy.poner(it, st, null, null) }
        }
        val r = ring ?: return

        if (preview) {
            // La vista previa muestra un ejemplo fijo de una sesion, no la hora real.
            r.bigText = "12:34"
            r.smallText = "para el descanso"
            r.fraction = 12.57f / 45f
        } else {
            // Cuenta el tiempo real del tramo en el que esta: sesion o descanso.
            val left = (st.secondsLeft * 1000L).coerceAtLeast(0L)
            val total = if (st.totalSeconds > 0L) st.totalSeconds * 1000L else 45 * 60_000L
            val secs = left / 1000L
            r.bigText = String.format(
                "%02d:%02d", (secs / 60).coerceAtLeast(0), (secs % 60).coerceAtLeast(0)
            )
            r.smallText = when (st.phase) {
                Phase.SESION -> "para el descanso"
                Phase.PAUSA -> "de descanso"
                else -> ""
            }
            r.fraction = (left.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
        tvRamo?.text = state.activeCourse()?.name ?: "Elige un ramo"

        val track = NowPlaying.read(this)
        if (track != null && track.title != null) {
            tvTrack?.text = if (track.artist.isNullOrBlank()) track.title else "${track.title} · ${track.artist}"
        } else {
            tvTrack?.text = if (track == null) "Música del teléfono" else "Música"
        }
        (btnPlay?.getChildAt(0) as? AppIcon)?.kind = if (track?.playing == true) AppIcon.PAUSE else AppIcon.PLAY

        if (!preview && !st.locked) {
            finish()
        }
    }

    private fun build(): View {
        val root = FrameLayout(this)
        root.setBackgroundColor(Theme.bg)

        // El personaje va de fondo, dibujado por codigo y no con los videos: es la misma escena y
        // el mismo paso que Hoy, para que la altura se pueda comparar entre las dos pantallas.
        val personaje = HeroScene(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            clipToOutline = true
        }
        EscenaHoy.poner(personaje, com.estudio.focus.logic.Schedule.status(com.estudio.focus.data.Store.load(this)), null, null)
        personaje.setResumed(true)
        escena = personaje
        root.addView(personaje)
        // Velo parejo y otro que cierra abajo: el anillo y el reloj se leen sobre cualquier cuadro.
        root.addView(View(this).apply {
            setBackgroundColor(Theme.Color.black14)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        root.addView(View(this).apply {
            // Velo suave: el personaje se tiene que ver, no solo intuirse.
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Theme.Color.transparent, Theme.Color.black18, Theme.Color.black66)
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        })

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Theme.Color.transparent)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), if (preview || DemoLock.active()) dp(88) else dp(38), dp(22), dp(26))
        }
        scroll.addView(col)

        val head = row().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        head.addView(label("ESTUDIOFOCUS", Theme.Type.label, Theme.Color.accent, true, 0.18f))
        head.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        head.addView(label(if (preview) "VISTA PREVIA" else "SESIÓN ACTIVA", Theme.Type.label, Theme.Color.textMid, true, 0.1f))
        col.addView(head)

        if (preview) {
            val aviso = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = outlined(Theme.Color.accent8, Theme.R.inner, 1f, Theme.accent)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            aviso.addView(label("ESTO ES UN EJEMPLO", Theme.T.caption, Theme.accent, true, 0.10f))
            aviso.addView(
                label("Así se ve el teléfono durante una sesión de estudio. No es una sesión real.", Theme.Type.caption, Theme.Color.textMid)
                    .apply { setPadding(0, dp(4), 0, 0) }
            )
            col.addView(aviso)
        }

        col.addView(
            title("Teléfono bloqueado", 26f, Theme.text).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(6), 0, dp(4))
            }
        )
        tvRamo = label(state.activeCourse()?.name ?: "Elige un ramo", Theme.T.bodyS, Theme.accent, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        col.addView(tvRamo)

        tvBlocked = label("", Theme.Type.label, Theme.Color.warn, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, 0)
            visibility = View.GONE
        }
        col.addView(tvBlocked)
        updateBlockedLabel()

        val r = RingView(this).apply {
            val size = dp(240)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(18)
            }
            accentStart = Theme.accent
            accentEnd = Theme.accent
        }
        ring = r
        col.addView(r)

        // Reproductor
        val player = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = outlined(Theme.surface, Theme.R.card, 1f, Theme.stroke)
            setPadding(dp(16), dp(14), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18) }
        }
        tvTrack = label("Música", Theme.Type.bodyStrong, Theme.Color.textMid, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            maxLines = 1
        }
        player.addView(tvTrack)

        val controls = row().apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        val prev = mediaButton(AppIcon.SKIP_PREV) { mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        val play = mediaButton(AppIcon.PLAY) { mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        btnPlay = play
        val next = mediaButton(AppIcon.SKIP_NEXT) { mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }
        controls.addView(prev)
        controls.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(18), 1) })
        controls.addView(play)
        controls.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(18), 1) })
        controls.addView(next)
        player.addView(controls)
        col.addView(player)

        // Gemini
        val gemini = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = pressable(rounded(Theme.accent, Theme.R.button))
            setPadding(dp(18), dp(16), dp(18), dp(16))
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Theme.Sp.m) }
            pressFeedback(0.98f)
            setOnClickListener { openGemini() }
        }
        gemini.addView(label("Abrir Gemini", Theme.T.bodyS, Theme.Color.accentInk, true))
        col.addView(gemini)

        val note = label(
            if (preview) "La cuenta de arriba es de ejemplo. En una sesión real baja sola."
            else "Solo Gemini y esta app. El resto está bloqueado, también la pantalla de inicio.", Theme.Type.caption, Theme.Color.textMid
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(14), 0, dp(4))
        }
        col.addView(note)

        val exit = label(if (preview) "Cerrar" else "Salir de la sesión", Theme.Type.bodyStrong, Theme.Color.textHi, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = pressable(outlined(Theme.Color.white10, Theme.R.button, 1f, Theme.Color.textMid))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Theme.Sp.s) }
            setOnClickListener {
                if (preview) {
                    finish()
                } else {
                    ConfirmFlow.run(
                        this@LockActivity,
                        "Terminar la sesión antes",
                        "Se suelta el bloqueo hasta el final de este tramo. ¿Seguro?",
                    ) {
                        // Si lo que corre es la prueba, se apaga de verdad: si no, vuelve sola.
                        DemoLock.end()
                        state.sessionSkippedUntil = Schedule.endOfCurrentWindow(state)
                        Store.save(this@LockActivity, state)
                        finish()
                    }
                }
            }
        }
        col.addView(exit)

        root.addView(scroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Salida de la prueba: siempre a la vista, un solo toque, sin escribir nada.
        if (preview || DemoLock.active()) {
            root.addView(label(
                if (DemoLock.active()) "Salir de la prueba" else "Cerrar la vista previa", Theme.Type.headline, Theme.Color.accentInk, true
            ).apply {
                gravity = Gravity.CENTER
                background = pressable(rounded(Theme.accent, Theme.R.button))
                setPadding(dp(18), dp(15), dp(18), dp(15))
                isClickable = true
                setOnClickListener {
                    DemoLock.end()
                    finish()
                }
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.TOP
                    setMargins(dp(16), dp(14), dp(16), 0)
                }
            })
        }
        return root
    }

    private fun mediaButton(icon: Int, onClick: () -> Unit): FrameLayout {
        val box = FrameLayout(this).apply {
            background = pressable(rounded(Theme.surfaceHi, Theme.R.chip))
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
            pressFeedback(0.92f)
            setOnClickListener { onClick() }
        }
        box.addView(AppIcon(this, icon).apply {
            tint = Theme.text
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22)).apply { gravity = Gravity.CENTER }
        })
        return box
    }

    private fun mediaKey(code: Int) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            handler.postDelayed({ refresh() }, 350L)
        } catch (e: Exception) {
        }
    }

    private fun openGemini() {
        val pkg = BlockRules.geminiPackage(this)
        if (pkg == null) {
            android.widget.Toast.makeText(this, "No encontré Gemini instalado.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) startActivity(i)
    }

    companion object {
        @Volatile
        var isShowing = false
    }
}
