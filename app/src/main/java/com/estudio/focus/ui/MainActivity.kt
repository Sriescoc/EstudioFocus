package com.estudio.focus.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Outline
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.estudio.focus.R
import com.estudio.focus.data.Store
import com.estudio.focus.logic.BlockRules
import com.estudio.focus.logic.Pace
import com.estudio.focus.logic.DemoLock
import com.estudio.focus.logic.PaceCalculator
import com.estudio.focus.logic.PaceState
import com.estudio.focus.logic.Phase
import com.estudio.focus.logic.Schedule
import com.estudio.focus.logic.Seed
import com.estudio.focus.logic.Status
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course
import com.estudio.focus.model.Levels
import com.estudio.focus.service.BlockerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var state: AppState
    private lateinit var content: FrameLayout
    private lateinit var navItems: MutableList<LinearLayout>
    private var tab = TAB_HOME

    private var ring: RingView? = null
    private var tvPhase: TextView? = null
    private var tvTitle: TextView? = null
    private var tvSub: TextView? = null
    private var mascot: MascotView? = null
    private var dock: SegmentedDock? = null
    private var sheet: DragSheet? = null
    private var mascotClip = 0
    /** El escalonado de las tarjetas de la hoja se hace una sola vez, no en cada apertura. */
    private var staggered = false
    /** Boton grande del inicio: se reescribe desde tick() cuando cambia el estado. */
    private var primaryBtn: TextView? = null
    private var primaryText = ""
    private var primaryLocked = false

    companion object {
        /** El servicio mira esto para no relanzar la app si ya esta adelante. */
        @Volatile
        var sessionVisible = false
    }


    private val handler = Handler(Looper.getMainLooper())
    /**
     * Con la pantalla apagada no hay nada que dibujar: se cortan el reloj de cada segundo y el
     * video del personaje. Antes el video seguia decodificando con el telefono en el bolsillo.
     */
    private val pantalla = object : BroadcastReceiver() {
        override fun onReceive(c: android.content.Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    handler.removeCallbacks(ticker)
                    mascot?.pause()
                }
                Intent.ACTION_SCREEN_ON -> {
                    handler.post(ticker)
                    mascot?.play()
                }
            }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.Color.ink0
        window.navigationBarColor = Theme.Color.ink0
        state = Store.load(this)
        // Versiones anteriores guardaban la prueba de bloqueo: si quedo algo, se suelta ahora.
        if (state.testLockUntil != 0L) {
            state.testLockUntil = 0L
            Store.save(this, state)
        }
        buildShell()

        if (intent?.getBooleanExtra("testlock", false) == true) {
            DemoLock.start(1)
            Store.save(this, state)
            // La prueba abre su pantalla, igual que si se empezara desde Ajustes.
            openLockScreen()
        }

        intent?.getStringExtra("seed")?.let { kind ->
            Seed.apply(state, kind)
            Store.save(this, state)
        }

        when (intent?.getStringExtra("tab")) {
            "avance" -> tab = TAB_PROGRESS
            "bloqueo" -> tab = TAB_BLOCK
            else -> tab = TAB_HOME
        }
        selectTab(tab)

        if (intent?.getBooleanExtra("lock", false) == true) {
            openLockScreen()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.getBooleanExtra("testlock", false) == true) {
            DemoLock.start(1)
            Store.save(this, state)
            openLockScreen()
        }
        intent?.getStringExtra("seed")?.let { kind ->
            state = Store.load(this)
            Seed.apply(state, kind)
            Store.save(this, state)
            selectTab(TAB_HOME)
        }
        when (intent?.getStringExtra("tab")) {
            "avance" -> selectTab(TAB_PROGRESS)
            "bloqueo" -> selectTab(TAB_BLOCK)
            "hoy" -> selectTab(TAB_HOME)
        }
        if (intent?.getBooleanExtra("lock", false) == true) {
            openLockScreen()
        }
    }

    override fun onResume() {
        super.onResume()
        sessionVisible = true
        state = Store.load(this)
        selectTab(tab)
        handler.post(ticker)
        mascot?.play()
        try {
            registerReceiver(pantalla, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            })
        } catch (e: Exception) {
        }
    }

    override fun onPause() {
        super.onPause()
        sessionVisible = false
        handler.removeCallbacks(ticker)
        mascot?.pause()
        try {
            unregisterReceiver(pantalla)
        } catch (e: Exception) {
        }
    }

    private fun tick() {
        val r = ring ?: return
        val st = Schedule.status(state)
        r.bigText = if (st.phase == Phase.LIBRE || st.phase == Phase.DOMINGO || st.phase == Phase.FERIADO || st.phase == Phase.EXAMEN) "Libre" else st.countdown
        r.smallText = when (st.phase) {
            Phase.SESION -> "para el descanso"
            Phase.PAUSA -> "de descanso"
            Phase.PRUEBA -> "de prueba"
            else -> ""
        }
        // El anillo es el tiempo transcurrido del tramo: al empezar la sesion esta vacio y se va
        // llenando. Antes se llenaba al reves y a los diez segundos se veia como terminado.
        r.fraction = if (st.phase == Phase.LIBRE || st.phase == Phase.DOMINGO || st.phase == Phase.FERIADO || st.phase == Phase.EXAMEN) 1f else st.fraction
        // Con sesión en curso, cada segundo sale una bolita del anillo.
        if (st.locked) r.pulseBall()
        val chip = phaseLabel(st)
        if (tvPhase?.text?.toString() != chip) {
            tvPhase?.text = chip
            tvPhase?.background = outlined(
                0xC8000000.toInt(), Theme.R.chip, 1,
                if (st.locked) Theme.accent else 0x33FFFFFF
            )
            tvPhase?.setTextColor(if (st.locked) Theme.accent else Theme.text)
        }
        // El boton grande cambia con el estado: si se quedo con el texto viejo, la pantalla
        // mostraba una cosa y el boton otra.
        val b = primaryBtn
        if (b != null) {
            val quiero = if (st.locked) "Abrir Gemini" else "Ver el horario de hoy"
            if (b.text?.toString() != quiero) {
                b.text = quiero
                primaryText = quiero
                b.setOnClickListener {
                    if (st.locked) openGemini() else sheet?.open() ?: selectTab(TAB_HOME)
                }
            }
            if (st.locked != primaryLocked) {
                primaryLocked = st.locked
                if (st.locked) pulse(b)
            }
        }
        tvPhase?.setTextColor(if (st.locked) Theme.Color.accent else Theme.Color.textMid)
        tvTitle?.text = st.title
        tvSub?.text = st.subtitle
        mascot?.let { m ->
            val want = clipFor(st)
            if (want != mascotClip) {
                mascotClip = want
                m.show(want, posterFor(want))
            }
        }
    }

    /** Clip del personaje segun el tramo: lo elige MascotClips, igual que en la pantalla de bloqueo. */
    private fun clipFor(st: Status): Int = MascotClips.forStatus(state, st)

    /** Foto de respaldo de cada clip: la tarjeta nunca queda vacia. */
    private fun posterFor(clip: Int): Int = MascotClips.poster(clip)

    /** La mascota de cada nivel: 1 huevo, 2 eclosion, 3 cria, 4 joven, 5 adulto, 6 heroe. */
    private fun mascotaFor(nivel: Int): Int = when (nivel) {
        1 -> R.drawable.mascota_1
        2 -> R.drawable.mascota_2
        3 -> R.drawable.mascota_3
        4 -> R.drawable.mascota_4
        5 -> R.drawable.mascota_5
        else -> R.drawable.mascota_6
    }

    /** Tarjeta del juego: mascota del nivel, XP explicado y racha. Sale de los items marcados. */
    private fun gameCard(): View {
        val card = card()
        val nivel = state.level
        val enNivel = state.xpInLevel
        val paraSubir = state.xpToNext
        val hechos = state.totalHechos
        val total = state.totalItems
        val racha = state.streakDays()

        val top = row()
        val cara = ImageView(this).apply {
            setImageResource(mascotaFor(nivel))
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, dp(18).toFloat())
                }
            }
            clipToOutline = true
        }
        top.addView(cara, LinearLayout.LayoutParams(dp(78), dp(78)))
        val info = col().apply {
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        info.addView(label("NIVEL $nivel DE ${Levels.COUNT} · ${state.levelName.uppercase()}", Theme.Type.headline, Theme.Color.warn, true))
        info.addView(
            label(
                "${state.levelMeaning.replaceFirstChar { it.uppercase() }} · $hechos de $total ítems", Theme.Type.caption, Theme.Color.textHi
            ).apply { setPadding(0, dp(4), 0, 0) }
        )
        info.addView(
            label(
                if (racha > 0) "Racha: $racha " + (if (racha == 1) "día seguido" else "días seguidos")
                else "Sin racha todavía", Theme.Type.caption, if (racha > 0) Theme.Color.warn else Theme.Color.textMid
            ).apply { setPadding(0, dp(3), 0, 0) }
        )
        top.addView(info)
        card.addView(top)

        val bar = BarView(this).apply {
            progress = enNivel.toFloat() / state.levelXpSpan.toFloat()
            startColor = Theme.Color.warn
            endColor = Theme.Color.warn
        }
        card.addView(
            bar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply { topMargin = dp(12) }
        )
        card.addView(
            label(
                if (nivel >= Levels.COUNT)
                    "$enNivel XP en este nivel · te faltan ${total - hechos} ítems para cerrar el plan"
                else
                    "$enNivel de ${state.levelXpSpan} XP en este nivel · te faltan $paraSubir XP para el nivel ${nivel + 1} (${Levels.names[nivel]})", Theme.Type.caption, Theme.Color.textHi
            ).apply { setPadding(0, dp(8), 0, 0) }
        )
        card.addView(
            label(
                "Cada ítem marcado suma 10 XP y tienes ${state.xp} de ${state.xpTotal}. " +
                    "Los ${Levels.COUNT} niveles se reparten parejo sobre los $total ítems: ${state.levelItems} por nivel.", Theme.Type.caption, Theme.Color.textMid
            ).apply { setPadding(0, dp(4), 0, 0) }
        )
        return card
    }

    private fun phaseLabel(st: Status): String = when {
        st.locked -> "ESTUDIO ACTIVO"
        st.phase == Phase.SESION -> "SESIÓN SIN BLOQUEO"
        st.phase == Phase.PAUSA -> "DESCANSO"
        st.phase == Phase.DOMINGO -> "DOMINGO LIBRE"
        st.phase == Phase.FERIADO -> "FERIADO LIBRE"
        st.phase == Phase.EXAMEN -> "DÍA DEL EXAMEN"
        else -> "LIBRE"
    }

    // ---------------------------------------------------------------- shell

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.Color.ink0)
        }
        content = FrameLayout(this)
        content.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        )

        root.addView(content)
        root.addView(buildNav())
        setContentView(root)
        // Arranque: la app entra con un fundido y un desplazamiento corto, no de golpe.
        root.alpha = 0f
        root.translationY = dp(12).toFloat()
        root.animate().alpha(1f).translationY(0f)
            .setDuration(Theme.Motion.dur(this, Theme.Motion.slow))
            .setInterpolator(Theme.Motion.standard())
            .start()
    }

    private fun buildNav(): View {
        navItems = mutableListOf()
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.bgSoft)
        }
        shell.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            setBackgroundColor(Theme.stroke)
        })
        val d = SegmentedDock(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(dp(Theme.Sp.m), dp(Theme.Sp.s), dp(Theme.Sp.m), dp(Theme.Sp.l))
        }
        d.setUp(listOf("Hoy", "Avance", "Bloqueo"), listOf(0, 1, 2)) { selectTab(it) }
        shell.addView(d)
        dock = d
        return shell
    }

    private var builtStamp = 0

    /**
     * Firma barata del estado que se ve en pantalla. Si no cambio nada, volver a pedir la misma
     * pestana no reconstruye la pantalla: antes removeAllViews() borraba todo y cortaba la
     * animacion en curso (era el corte que se veia al tocar el mismo ramo o al abrir una tarjeta).
     */
    private fun estadoStamp(index: Int): Int {
        val st = Schedule.status(state)
        // La fase y el titulo entran en la firma: si cambia el tramo del horario, la pantalla se
        // rearma. Sin esto, volver a la app dos minutos despues dejaba el anillo en sesion y el
        // boton diciendo otra cosa.
        return state.totalHechos * 31 +
            (state.activeCourseId?.hashCode() ?: 0) * 7 +
            (if (state.lockEnabled) 1 else 0) * 13 +
            index * 101 +
            st.phase.ordinal * 1009 +
            st.title.hashCode() * 3 +
            state.marksToday() * 17
    }

    private fun selectTab(index: Int) {
        val stamp = estadoStamp(index)
        if (index == tab && content.childCount == 1 && stamp == builtStamp) {
            dock?.select(index)
            tick()
            return
        }
        tab = index
        builtStamp = stamp
        dock?.select(index)
        content.removeAllViews()
        ring = null
        val screen = when (index) {
            TAB_PROGRESS -> progressScreen()
            TAB_BLOCK -> blockScreen()
            else -> homeScreen()
        }
        content.addView(screen)
        // Cambio de pestana: la pantalla nueva entra con un fundido corto y un desplazamiento minimo.
        screen.enterScreen()
        tick()
    }

    // ---------------------------------------------------------------- home

    private fun homeScreen(): View {
        val st = Schedule.status(state)
        val root = FrameLayout(this)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Theme.Sp.l), dp(Theme.Sp.s), dp(Theme.Sp.l), 0)
        }
        root.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        col.addView(headerRow())

        // El personaje ocupa el alto que sobra de verdad: no se adivina con numeros fijos,
        // asi que la lengueta y los botones nunca lo empujan fuera de la pantalla.
        val hero = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = dp(Theme.Sp.xs) }
        }
        val mascotBox = MascotView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = rounded(Theme.Color.ink3, 24)
        }
        hero.addView(mascotBox)
        mascot = mascotBox
        // Cada vez que se arma la pantalla hay una tarjeta nueva: hay que volver a ponerle el clip.
        mascotClip = 0

        // Velo corto abajo: el reloj tiene que leerse sobre el video.
        hero.addView(View(this).apply {
            background = scrimBox(24)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        })

        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(Theme.Sp.l), 0, dp(Theme.Sp.l), dp(Theme.Sp.l))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        }
        tvPhase = label(phaseLabel(st), Theme.T.caption, if (st.locked) Theme.accent else Theme.text, true, 0.12f)
        tvPhase?.background = outlined(0xC8000000.toInt(), Theme.R.chip, 1, if (st.locked) Theme.accent else 0x33FFFFFF)
        tvPhase?.setPadding(dp(10), dp(5), dp(10), dp(5))
        val chipRow = row()
        chipRow.addView(tvPhase, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        chipRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        overlay.addView(chipRow)

        val ringRow = row().apply { setPadding(0, dp(10), 0, 0) }
        ring = RingView(this).apply {
            val size = dp(108)
            layoutParams = LinearLayout.LayoutParams(size, size)
            fraction = 0f
            bigText = if (st.phase == Phase.LIBRE || st.phase == Phase.DOMINGO || st.phase == Phase.FERIADO || st.phase == Phase.EXAMEN) "Libre" else st.countdown
            smallText = if (st.phase == Phase.SESION) "para el descanso" else if (st.phase == Phase.PAUSA) "de descanso" else ""
            accentStart = if (st.locked) Theme.accent else Theme.stroke
            accentEnd = if (st.locked) Theme.accent else Theme.stroke
        }
        ringRow.addView(ring)
        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Theme.Sp.l), 0, 0, 0)
        }
        tvTitle = label(st.title, Theme.Type.headline, Theme.text, true).apply { maxLines = 2 }
        tvSub = label(st.subtitle, Theme.T.label, Theme.textDim).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        textos.addView(tvTitle)
        textos.addView(tvSub)
        ringRow.addView(textos)
        overlay.addView(ringRow)
        hero.addView(overlay)
        // El arco es el tiempo transcurrido del tramo, no el que falta.
        ring?.animateTo(st.fraction)
        col.addView(hero)

        col.addView(primaryAction(st))
        if (st.locked) {
            col.addView(label("Terminar la sesión", Theme.Type.bodyStrong, Theme.Color.textHi, true).apply {
                gravity = Gravity.CENTER
                background = pressable(outlined(0x1AFFFFFF, Theme.R.button, 1f, Theme.textDim))
                setPadding(dp(14), dp(13), dp(14), dp(13))
                isClickable = true
                setOnClickListener {
                    // Un toque, sin escribir nada: nadie queda encerrado.
                    DemoLock.end()
                    state.sessionSkippedUntil = Schedule.endOfCurrentWindow(state)
                    Store.save(this@MainActivity, state)
                    selectTab(TAB_HOME)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(Theme.Sp.s) }
            })
        }

        // Las tarjetas ya no se apilan en la pantalla: viven en la hoja de abajo.
        val sheetCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Theme.Sp.l), dp(Theme.Sp.xs), dp(Theme.Sp.l), dp(Theme.Sp.xxl))
        }
        val cards = ArrayList<View>()
        val resumen = resumenHoja()
        cards.add(resumen)
        sheetCol.addView(resumen)
        val day = dayCard()
        cards.add(day)
        sheetCol.addView(day)
        val game = gameCard()
        cards.add(game)
        sheetCol.addView(game)
        val today = todayCard()
        cards.add(today)
        sheetCol.addView(today)
        // Ramo del bloque
        val courseCard = card()
        courseCard.addView(label("Ramo de este bloque", Theme.Type.headline, Theme.Color.textHi, true))
        courseCard.addView(
            label("Toca uno para elegirlo. Se usa en la pantalla de bloqueo.", Theme.Type.caption, Theme.Color.textMid)
                .apply { setPadding(0, dp(3), 0, dp(10)) }
        )
        courseCard.addView(courseStrip())
        cards.add(courseCard); sheetCol.addView(courseCard)

        // Resumen
        val sum = card()
        sum.addView(label("Tu avance", Theme.Type.headline, Theme.Color.textHi, true))
        val done = state.totalHechos
        val total = state.totalItems
        sum.addView(
            label("$done de $total ítems marcados entre los 8 ramos", Theme.Type.body, Theme.Color.textMid)
                .apply { setPadding(0, dp(4), 0, dp(10)) }
        )
        val bar = BarView(this).apply { progress = if (total == 0) 0f else done.toFloat() / total }
        sum.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)))
        val goBtn = pillOutline("Ver avance por ramo") { selectTab(TAB_PROGRESS) }
        goBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
        sum.addView(goBtn)
        cards.add(sum); sheetCol.addView(sum)
        val sheet = DragSheet(this)
        this.sheet = sheet
        // Aire abajo igual al alto real de la lengueta: la hoja cerrada nunca puede quedar
        // encima del ultimo boton, y abierta deja el alto que ocupa.
        val aireAbajo = { abierta: Boolean ->
            col.setPadding(
                dp(Theme.Sp.l), dp(Theme.Sp.s), dp(Theme.Sp.l),
                if (abierta) dp(96) else sheet.altoLengueta + dp(Theme.Sp.m)
            )
        }
        aireAbajo(false)
        // Para las capturas y el video: la hoja se abre sola, con su misma animacion.
        if (intent?.getBooleanExtra("sheet", false) == true) {
            sheet.postDelayed({ sheet.open() }, 900)
        }
        sheet.setContent(sheetCol)
        sheet.onOpened = {
            if (!staggered) {
                staggered = true
                staggerIn(cards)
            }
            // La hoja tapa al personaje: el video no tiene para que seguir gastando.
            mascot?.pause()
            aireAbajo(true)
        }
        sheet.onClosed = {
            mascot?.play()
            aireAbajo(false)
        }
        root.addView(sheet, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        return root
    }

    /** El boton grande del inicio: dice y hace lo que toca segun el estado. */
    private fun primaryAction(st: Status): View {
        val text: String
        val action: () -> Unit
        when {
            st.locked -> {
                // El bloqueo es un estado de la app, no otra pantalla: la accion util es Gemini.
                text = "Abrir Gemini"
                action = { openGemini() }
            }
            else -> {
                // El inicio no arranca bloqueos: se arman solos con el horario.
                // La prueba vive en Ajustes, con confirmacion y salida de un toque.
                text = "Ver el horario de hoy"
                action = {
                    val hoja = sheet
                    if (hoja != null) hoja.open() else selectTab(TAB_HOME)
                }
            }
        }
        val b = label(text, Theme.Type.bodyStrong, 0xFF06110F.toInt(), true).apply {
            gravity = Gravity.CENTER
            background = pressable(rounded(Theme.accent, Theme.R.button))
            setPadding(dp(18), dp(16), dp(18), dp(16))
            isClickable = true
            setOnClickListener { action() }
            pressFeedback(0.97f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Theme.Sp.m) }
        }
        primaryBtn = b
        primaryText = text
        primaryLocked = st.locked
        if (st.locked) b.post { pulse(b) }
        return b
    }

    /** Latido suave del boton mientras corre una sesion. */
    private fun pulse(v: View) {
        if (!v.isAttachedToWindow) return
        v.animate().scaleX(1.02f).scaleY(1.02f)
            .setDuration(Theme.Motion.dur(this, Theme.Motion.pulse))
            .setInterpolator(Theme.Motion.pulseCurve())
            .withEndAction {
                if (!v.isAttachedToWindow) return@withEndAction
                v.animate().scaleX(1f).scaleY(1f)
                    .setDuration(Theme.Motion.dur(this, Theme.Motion.pulse))
                    .setInterpolator(Theme.Motion.pulseCurve())
                    .withEndAction { pulse(v) }.start()
            }.start()
    }

    /** Las tres cifras que importan, arriba de la hoja y sin tener que deducirlas. */
    private fun resumenHoja(): View {
        val card = card()
        card.addView(label("HOY, EN NÚMEROS", Theme.Type.label, Theme.Color.accent, true, 0.14f))
        val p = state.pace()
        val hoy = state.marksToday()
        val faltaHoy = (p.todayTarget - hoy).coerceAtLeast(0)
        val pct = if (p.totalItems == 0) 0 else (100 * p.done) / p.totalItems

        val fila = row().apply { setPadding(0, dp(12), 0, dp(2)) }
        fun bloque(valor: String, etiqueta: String, color: Int): View {
            val columna = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            columna.addView(number(valor, Theme.Type.numeralL, color))
            columna.addView(
                label(etiqueta, Theme.Type.caption, Theme.Color.textMid).apply {
                    setPadding(0, dp(2), dp(6), 0)
                    maxLines = 2
                }
            )
            return columna
        }
        fila.addView(bloque("$faltaHoy", if (faltaHoy == 1) "te falta hoy" else "te faltan hoy", Theme.Color.textHi))
        fila.addView(bloque("${p.todayTarget}", "la meta de hoy", Theme.Color.textHi))
        fila.addView(bloque("$pct%", "${p.done} de ${p.totalItems} en total", Theme.Color.accent))
        card.addView(fila)

        val estado = when {
            p.todayTarget == 0 -> "Hoy no toca estudiar."
            faltaHoy == 0 -> "Ya cumpliste lo de hoy."
            hoy == 0 -> "Todavía no marcas nada hoy."
            else -> "Llevas $hoy de ${p.todayTarget}."
        }
        card.addView(label(estado, Theme.Type.caption, Theme.Color.textMid).apply { setPadding(0, dp(6), 0, 0) })
        return card
    }

    private fun dayCard(): View {
        val card = card()
        card.addView(label("TU DÍA", Theme.Type.label, Theme.Color.accent, true, 0.14f))
        card.addView(
            label("El bloqueo se arma solo en los bloques de estudio.", Theme.Type.caption, Theme.Color.textMid)
                .apply { setPadding(0, dp(4), 0, dp(8)) }
        )
        val ahora = Schedule.minuteOfDay()
        for (fila in Schedule.dayPlan()) {
            val actual = ahora >= fila.startMinute && ahora < fila.endMinute
            val linea = row().apply { setPadding(0, dp(6), 0, dp(6)) }
            val hora = when {
                fila.finDelDia -> Schedule.hhmm(fila.startMinute)
                fila.startMinute == 0 -> "Hasta las ${Schedule.hhmm(fila.endMinute)}"
                else -> "${Schedule.hhmm(fila.startMinute)}–${Schedule.hhmm(fila.endMinute)}"
            }
            linea.addView(
                label(hora, Theme.Type.label, if (actual) Theme.Color.textHi else Theme.Color.textMid, true).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(100), ViewGroup.LayoutParams.WRAP_CONTENT)
                }
            )
            val texto = when {
                fila.finDelDia -> "Fin del día"
                fila.estudio -> "Estudio"
                else -> "Libre"
            }
            linea.addView(
                label(texto, Theme.Type.body, if (actual) Theme.Color.textHi else Theme.Color.textMid, actual).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            if (actual) {
                linea.addView(label("AHORA", Theme.Type.label, Theme.Color.accent, true, 0.10f))
            }
            card.addView(linea)
        }
        card.addView(
            label(
                if (Schedule.isSaturday())
                    "El sábado son 4 sesiones de 50 minutos, con descansos de 10."
                else
                    "Son 6 sesiones: cinco de 50 minutos y la última de 30, con descansos de 10.", Theme.Type.caption, Theme.Color.textMid
            )
                .apply { setPadding(0, dp(8), 0, 0) }
        )
        return card
    }

    private fun todayCard(): View {
        val card = card()
        val p = state.pace()
        val hoy = state.marksToday()
        val color = when (p.state) {
            PaceState.DIA_UNO -> Theme.Color.accent
            PaceState.MUY_ATRASADO -> Theme.Color.danger
            PaceState.ATRASADO -> Theme.Color.warn
            PaceState.AL_DIA -> Theme.Color.accent
            PaceState.ADELANTADO -> Theme.Color.accent
            // Ir adelantado tambien es el acento: el ambar queda solo para ir atrasado.
            PaceState.MUY_ADELANTADO -> Theme.Color.accent
        }

        val head = row()
        head.addView(label("HOY", Theme.Type.label, Theme.Color.accent, true, 0.14f))
        head.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val chip = label(p.state.label, Theme.Type.label, color, true, 0.10f).apply {
            background = outlined(0x1AFFFFFF, 30, 1f, color)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        head.addView(chip)
        card.addView(head)

        card.addView(
            label(p.mensaje, Theme.Type.headline, Theme.Color.textHi, true).apply { setPadding(0, dp(9), 0, dp(4)) }
        )
        card.addView(label(p.detalle, Theme.Type.caption, Theme.Color.textMid))

        // La barra es solo de hoy: items marcados hoy sobre lo que toca hoy.
        val hoyFraction = if (p.todayTarget <= 0) 1f else hoy.toFloat() / p.todayTarget.toFloat()
        val bar = BarView(this).apply {
            progress = 0f
            startColor = color
            endColor = Theme.Color.accent
        }
        bar.post { bar.animateTo(hoyFraction) }
        card.addView(
            bar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)).apply { topMargin = dp(10) }
        )
        val exceso = hoy - p.todayTarget
        val lineaHoy = when {
            p.todayTarget <= 0 -> "Hoy llevas $hoy · ya no queda nada por marcar"
            exceso > 0 -> "Llevas $hoy · la meta de hoy es ${p.todayTarget} · ${exceso} de más"
            exceso == 0 -> "Llevas $hoy · la meta de hoy es ${p.todayTarget} · justo en la meta"
            else -> "Llevas $hoy · la meta de hoy es ${p.todayTarget} · te faltan ${-exceso}"
        }
        card.addView(
            label(lineaHoy, Theme.Type.bodyStrong, Theme.Color.textHi, true)
                .apply { setPadding(0, dp(8), 0, 0) }
        )
        val total = label("En total: ${p.done} de ${p.totalItems} ítems marcados", Theme.Type.caption, Theme.Color.textMid)
            .apply { setPadding(0, dp(3), 0, 0) }
        card.addView(total)
        if (p.done > 0) total.post {
            countUp(total, p.done, prefix = "En total: ", suffix = " de ${p.totalItems} ítems marcados", duration = 700)
        }

        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = outlined(0x14FFFFFF, 18, 1f, color)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val verbo = if (p.tomorrowTarget == 1) "te toca" else "te tocan"
        caja.addView(
            label("${p.tomorrowLabel} $verbo ${Pace.items(p.tomorrowTarget)}", Theme.Type.headline, Theme.Color.textHi, true)
        )
        caja.addView(
            label(
                "Así vuelves al promedio del plan. Un día de semana pide ${Pace.items(p.weekdayTarget)} " +
                    "y un sábado ${Pace.items(p.saturdayTarget)}; quedan ${Pace.days(p.daysLeft)} " +
                    "antes del examen del 15 de enero.", Theme.Type.caption, Theme.Color.textMid
            ).apply { setPadding(0, dp(3), 0, 0) }
        )
        card.addView(caja)

        val racha = state.streak()
        card.addView(
            label(
                if (racha > 0) "Racha: ${Pace.days(racha)} marcando ítems" else "Marca algo hoy para empezar la racha", Theme.Type.caption, Theme.Color.textMid
            ).apply { setPadding(0, dp(10), 0, 0) }
        )
        card.addView(weekChart())

        val next = state.nextCourse()
        if (next != null) {
            val nextRow = row().apply { setPadding(0, dp(12), 0, 0) }
            nextRow.addView(label("Sigue con", Theme.Type.caption, Theme.Color.textMid).apply { setPadding(0, 0, dp(8), 0) })
            nextRow.addView(label("${next.shortName} · faltan ${next.faltan}", Theme.Type.bodyStrong, next.accent, true))
            card.addView(nextRow)
        }
        return card
    }

    private fun weekChart(): View {
        val data = state.lastWeek()
        var max = 1
        for (d in data) if (d.second > max) max = d.second
        val host = row().apply { setPadding(0, dp(12), 0, 0) }
        for (d in data) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val alto = (8f + (d.second.toFloat() / max.toFloat()) * 34f).toInt()
            val bar = View(this).apply {
                background = rounded(if (d.second > 0) Theme.Color.accent else 0x22FFFFFF, 5)
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(alto))
            }
            cell.addView(bar)
            cell.addView(
                label(d.first, Theme.Type.label, Theme.Color.textMid, true).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, dp(5), 0, 0)
                }
            )
            host.addView(cell)
        }
        return host
    }

    private fun courseStrip(): View {
        val hsv = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = row()
        for (c in state.courses) {
            row.addView(courseChip(c))
        }
        hsv.addView(row)
        return hsv
    }

    private fun courseChip(c: Course): View {
        val selected = state.activeCourseId == c.id
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(8))
            background = if (selected) outlined(0x228B7BFF, 18, 1.5f, Theme.Color.accent)
            else outlined(Theme.Color.ink3, 18, 1f, Theme.Color.ink4)
            layoutParams = LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(10)
            }
            isClickable = true
            setOnClickListener {
                state.activeCourseId = c.id
                Store.save(this@MainActivity, state)
                selectTab(TAB_HOME)
            }
        }
        val img = Images.cover(this, c.id, 62).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(62))
        }
        chip.addView(img)
        chip.addView(
            label(c.shortName, Theme.Type.label, if (selected) Theme.Color.textHi else Theme.Color.textMid, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(2))
                maxLines = 1
            }
        )
        chip.addView(label("${c.pct}%", Theme.Type.caption, if (selected) Theme.Color.accent else Theme.Color.textMid))
        return chip
    }

    // ---------------------------------------------------------------- avance

    private fun progressScreen(): View {
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Aire abajo para que el dock no corte la ultima tarjeta.
            setPadding(dp(16), dp(18), dp(16), dp(48))
        }
        scroll.addView(col)
        col.addView(headerRow())

        val cd = state.countdown()
        val days = cd.studyDays
        val hero = cardBox(Theme.Sp.xl, Theme.Sp.xl, bottom = Theme.Sp.m)
        hero.addView(section("Días de estudio hasta el examen"))
        val numDias = number(if (days >= 0) "$days" else "—", Theme.Type.numeralL, Theme.text)
            .apply { setPadding(0, dp(6), 0, 0) }
        hero.addView(numDias)
        if (days > 0) numDias.post { countUp(numDias, days) }
        hero.addView(
            body(if (days >= 0) "días antes del examen" else "el examen ya pasó", Theme.textDim, Theme.T.bodyS)
                .apply { setPadding(0, dp(2), 0, 0) }
        )
        hero.addView(
            body(
                "De ${cd.calendarDays} días (hoy al 14 de enero): ${cd.sundays} domingos y ${cd.holidays} feriados no cuentan. El 15 es el examen.",
                Theme.textDim, Theme.T.label
            ).apply { setPadding(0, dp(6), 0, 0) }
        )
        val fmt = SimpleDateFormat("d 'de' MMMM", Locale("es", "CL"))
        hero.addView(
            body("Examen el ${fmt.format(Date(state.examMillis))}", Theme.textDim, Theme.T.label)
                .apply { setPadding(0, dp(2), 0, dp(14)) }
        )
        val faltan = state.totalItems - state.totalHechos
        val ritmo = PaceCalculator.compute(state)
        hero.addView(
            label(
                "Te faltan ${Pace.items(faltan)} · un día de semana pide ${Pace.items(ritmo.weekdayTarget)} " +
                    "y un sábado ${Pace.items(ritmo.saturdayTarget)}",
                Theme.T.bodyS, Theme.text, true
            ).apply { setPadding(0, dp(10), 0, 0) }
        )
        val avance = if (state.totalItems == 0) 0f else state.totalHechos.toFloat() / state.totalItems
        val bar = BarView(this).apply {
            progress = 0f
            startColor = Theme.Color.accent
            endColor = Theme.Color.accent
        }
        bar.post { bar.animateTo(avance) }
        hero.addView(bar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(8)
        ).apply { topMargin = dp(10) })
        hero.addView(
            label("${state.totalHechos} de ${state.totalItems} marcados", Theme.Type.caption, Theme.Color.textMid)
                .apply { setPadding(0, dp(6), 0, 0) }
        )
        col.addView(hero)

        for (c in state.courses) {
            col.addView(courseRow(c))
        }
        return scroll
    }

    private fun courseRow(c: Course): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = pressable(outlined(Theme.surface, Theme.R.card, 1f, Theme.stroke))
            setPadding(dp(Theme.Sp.m), dp(Theme.Sp.m), dp(Theme.Sp.m), dp(Theme.Sp.m))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(Theme.Sp.s) }
            isClickable = true
            pressFeedback(0.985f)
            setOnClickListener {
                // La portada del ramo viaja de la fila a la pantalla del ramo.
                val cover = getChildAt(0)
                val opts = android.app.ActivityOptions.makeSceneTransitionAnimation(
                    this@MainActivity, cover, "ramo-${c.id}"
                )
                startActivity(
                    Intent(this@MainActivity, CourseActivity::class.java).putExtra("courseId", c.id),
                    opts.toBundle()
                )
            }
        }
        val img = Images.cover(this, c.id, 64).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
            transitionName = "ramo-${c.id}"
        }
        card.addView(img)
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = row()
        titleRow.addView(
            label(c.name, Theme.Type.headline, Theme.Color.textHi, true).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        titleRow.addView(label("${c.pct}%", Theme.Type.bodyStrong, c.accent, true))
        info.addView(titleRow)
        info.addView(
            label("${c.clasesHechas}/${c.totalClases} clases · ${c.ayudantiasHechas}/${c.totalAyudantias} ayudantías", Theme.Type.caption, Theme.Color.textMid)
                .apply { setPadding(0, dp(3), 0, dp(8)) }
        )
        info.addView(BarView(this).apply {
            progress = c.pct / 100f
            startColor = c.accent
            endColor = Theme.Color.accent
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)))
        card.addView(info)
        return card
    }

    // ---------------------------------------------------------------- bloqueo

    private fun blockScreen(): View {
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Aire abajo para que el dock no corte la ultima tarjeta.
            setPadding(dp(16), dp(18), dp(16), dp(48))
        }
        scroll.addView(col)
        col.addView(headerRow())

        val on = BlockerService.isEnabled(this)
        val st = Schedule.status(state)

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Superficie solida con borde, como todas las tarjetas: el estado se dice con el
            // acento o con el aviso, no con un degradado.
            background = outlined(
                Theme.Color.ink2, Theme.R.sheet, 1f,
                if (on) Theme.Color.accentDeep else Theme.Color.danger
            )
            setPadding(dp(18), dp(16), dp(18), dp(18))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        statusCard.addView(
            label(
                if (on) "BLOQUEADOR CONECTADO" else "BLOQUEADOR APAGADO", Theme.Type.label, if (on) Theme.Color.accent else Theme.Color.danger, true, 0.12f
            )
        )
        statusCard.addView(
            label(
                if (on) "Las apps distractoras se bloquean solas en cada tramo."
                else "Activa el servicio de accesibilidad o no se bloquea nada.", Theme.Type.headline, Theme.Color.textHi, true
            ).apply { setPadding(0, dp(8), 0, dp(4)) }
        )
        statusCard.addView(
            label(
                if (st.locked) "Ahora mismo: ${st.title} · quedan ${st.countdown}"
                else "Ahora mismo: ${st.title}", Theme.Type.body, Theme.Color.textMid
            )
        )
        val accBtn = pill(
            if (on) "Ver servicio de accesibilidad" else "Activar bloqueador",
            if (on) Theme.Color.accent else Theme.Color.danger,
            if (on) 0xFF1FA890.toInt() else 0xFFC43A50.toInt()
        ) {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "Busca Accesibilidad en Ajustes", Toast.LENGTH_LONG).show()
            }
        }
        accBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) }
        statusCard.addView(accBtn)
        col.addView(statusCard)

        val allow = card()
        allow.addView(label("Siempre permitido", Theme.Type.headline, Theme.Color.textHi, true))
        allow.addView(
            label("Aunque el bloqueo esté activo:", Theme.Type.caption, Theme.Color.textMid)
                .apply { setPadding(0, dp(3), 0, dp(10)) }
        )
        val allowed = listOf(
            "EstudioFocus (esta app)", "Gemini", "Teclado",
            "Teléfono y emergencias", "Reloj y alarmas", "Avisos del sistema"
        )
        for (a in allowed) {
            val rowItem = row().apply { setPadding(0, dp(4), 0, dp(4)) }
            rowItem.addView(AppIcon(this, AppIcon.CHECK).apply {
                tint = Theme.Color.accent
                sizeDp = 16
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply {
                    marginEnd = dp(8); topMargin = dp(2)
                }
            })
            rowItem.addView(label(a, Theme.Type.body, Theme.Color.textHi))
            allow.addView(rowItem)
        }
        allow.addView(divider(this))
        allow.addView(
            label(
                "Todo lo demás se bloquea: Instagram, WhatsApp, YouTube, el navegador, la pantalla de inicio y también Ajustes (para que no puedas apagar el bloqueo en caliente). Abrir una app bloqueada desde el cajón, desde la barra de abajo o volviendo de recientes no sirve: vuelve la pantalla de estudio.", Theme.Type.caption, Theme.Color.textMid
            )
        )
        col.addView(allow)

        val hard = card()
        hard.addView(label("Para que no lo apagues tú", Theme.Type.headline, Theme.Color.textHi, true))
        hard.addView(
            label(
                "· Se arma solo con el horario, no hay que activarlo.\n" +
                    "· Salir de una sesión pide confirmar y escribir ESTUDIAR.\n" +
                    "· Ajustes queda bloqueado durante la sesión.\n" +
                    "· Desactivar el bloqueo automático usa el mismo trámite largo.", Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, dp(8), 0, dp(10)) }
        )
        val toggleBtn = pillOutline(
            if (state.lockEnabled) "Desactivar bloqueo automático" else "Activar bloqueo automático"
        ) {
            ConfirmFlow.run(
                this,
                if (state.lockEnabled) "Desactivar el bloqueo automático" else "Activar el bloqueo automático",
                if (state.lockEnabled) "Durante los tramos de estudio el teléfono queda libre. Se puede volver a activar cuando quieras."
                else "El teléfono se bloqueará solo en cada tramo de estudio."
            ) {
                state.lockEnabled = !state.lockEnabled
                Store.save(this, state)
                selectTab(TAB_BLOCK)
            }
        }
        toggleBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        hard.addView(toggleBtn)
        col.addView(hard)

        val limits = card()
        limits.addView(label("Lo que Android no deja sin permisos especiales", Theme.Type.headline, Theme.Color.textHi, true))
        limits.addView(
            label(
                "Sin ser \"administrador del dispositivo\" (device owner) la app no puede:\n" +
                    "· impedir que te desinstalen la app o la fuercen a cerrarse;\n" +
                    "· volver a encender el servicio de accesibilidad sola si lo apagas desde Ajustes (por eso Ajustes queda bloqueado durante la sesión);\n" +
                    "· sobrevivir al modo seguro ni a un reinicio con el servicio apagado;\n" +
                    "· impedir que bajes la persiana de notificaciones.\n" +
                    "Con device owner sí se puede todo eso, pero hay que configurarlo con el teléfono recién formateado y un cable.", Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, dp(8), 0, 0) }
        )
        col.addView(limits)

        return scroll
    }

    // ---------------------------------------------------------------- helpers

    private fun headerRow(): View {
        val row = row().apply { setPadding(0, dp(4), 0, dp(18)) }
        val t = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        t.addView(title("EstudioFocus", Theme.T.h1, Theme.text))
        t.addView(
            body("Examen 15 de enero · 8 ramos", Theme.textDim, Theme.T.label)
                .apply { setPadding(0, dp(2), 0, 0) }
        )
        row.addView(t)
        val gearBox = FrameLayout(this).apply {
            background = pressable(rounded(Theme.surfaceHi, Theme.R.chip))
            isClickable = true
            setOnClickListener { showSettings() }
            pressFeedback(0.92f)
        }
        gearBox.addView(AppIcon(this, AppIcon.GEAR).apply {
            tint = Theme.textDim
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20)).apply {
                gravity = Gravity.CENTER
            }
        })
        row.addView(gearBox, LinearLayout.LayoutParams(dp(40), dp(40)))
        return row
    }

    private fun card(): LinearLayout = cardBox(Theme.Sp.l, Theme.Sp.xl, bottom = Theme.Sp.m)

    private fun pill(text: String, c1: Int, c2: Int, onClick: () -> Unit): TextView =
        buttonPrimary(text, onClick)

    private fun pillOutline(text: String, onClick: () -> Unit): TextView =
        buttonGhost(text, onClick).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

    private fun openGemini() {
        val pkg = BlockRules.geminiPackage(this)
        if (pkg == null) {
            Toast.makeText(this, "No encontré Gemini instalado en este teléfono.", Toast.LENGTH_LONG).show()
            return
        }
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) {
            Toast.makeText(this, "No pude abrir Gemini.", Toast.LENGTH_LONG).show()
        } else {
            startActivity(i)
        }
    }

    /** Ya no hay pantalla de bloqueo: la app se trae adelante en su estado de sesion. */
    private fun openLockScreen() {
        selectTab(TAB_HOME)
    }

    private fun showSettings() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = outlined(Theme.surface, Theme.R.card, 1f, Theme.stroke)
            setPadding(dp(Theme.Sp.xl), dp(Theme.Sp.xl), dp(Theme.Sp.xl), dp(Theme.Sp.l))
        }
        col.addView(title("Ajustes", Theme.T.h2, Theme.text))
        col.addView(
            body(
                "El examen está fijado el 15 de enero. Todo el avance se mide contra esa fecha.",
                Theme.textDim, Theme.T.bodyS
            ).apply { setPadding(0, dp(6), 0, dp(Theme.Sp.xl)) }
        )
        col.addView(section("Días para el examen"))
        val ed = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(state.daysToExam().toString())
            hint = "Días que faltan"
            setTextColor(Theme.text)
            setHintTextColor(Theme.textFaint)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Theme.accent)
            setPadding(0, dp(Theme.Sp.s), 0, dp(Theme.Sp.s))
        }
        col.addView(ed)
        val actions = row().apply { setPadding(0, dp(Theme.Sp.xl), 0, 0) }
        val dlg = Dialog(this).apply { setContentView(col) }
        val close = buttonGhost("Cerrar") { dlg.dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val save = buttonPrimary("Guardar") {
            val d = ed.text.toString().toIntOrNull()
            if (d != null && d >= 0) {
                state.examMillis = System.currentTimeMillis() + d * 86_400_000L
                Store.save(this, state)
                selectTab(tab)
            }
            dlg.dismiss()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(Theme.Sp.s) }
        }
        actions.addView(close)
        actions.addView(save)
        col.addView(actions)
        dlg.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dlg.show()
    }
}

/** Tramite largo para apagar cosas a mano: dos confirmaciones, palabra escrita y espera. */
object ConfirmFlow {

    fun run(activity: Activity, title: String, message: String, onConfirm: () -> Unit) {
        // Un solo paso: el mensaje, la palabra y el boton. Sin esperas ni dialogos encadenados.
        val ctx = activity
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(20), ctx.dp(8), ctx.dp(20), ctx.dp(4))
        }
        col.addView(ctx.label(message, Theme.Type.body, Theme.Color.textMid))
        col.addView(
            ctx.label("Escribe ESTUDIAR o ELIMINAR para confirmar", Theme.Type.bodyStrong, Theme.Color.textHi, true)
                .apply { setPadding(0, ctx.dp(14), 0, ctx.dp(6)) }
        )
        val ed = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(Theme.Color.textHi)
            hint = "ESTUDIAR"
        }
        col.addView(ed)

        val dialog = AlertDialog.Builder(ctx, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(title)
            .setView(col)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Confirmar", null)
            .create()
        dialog.show()

        fun confirmar(): Boolean {
            if (normalizar(ed.text.toString()) !in setOf("estudiar", "eliminar")) {
                Toast.makeText(ctx, "Escribe ESTUDIAR o ELIMINAR.", Toast.LENGTH_SHORT).show()
                return false
            }
            dialog.dismiss()
            onConfirm()
            return true
        }

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { confirmar() }
        // Con el teclado tambien se confirma, y el campo queda listo para escribir sin tocar nada.
        ed.setOnEditorActionListener { _, _, _ -> confirmar() }
        ed.requestFocus()
    }
}

/** Deja solo letras minusculas: sin acentos, sin mayusculas, sin espacios ni signos. */
private fun normalizar(texto: String): String {
    val sinAcentos = java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
    return sinAcentos.lowercase().replace(Regex("[^a-z]"), "")
}

private const val TAB_HOME = 0
private const val TAB_PROGRESS = 1
private const val TAB_BLOCK = 2
