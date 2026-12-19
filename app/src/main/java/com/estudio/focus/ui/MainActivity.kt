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
import android.util.Log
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
import com.estudio.focus.logic.Semanas
import com.estudio.focus.logic.Status
import com.estudio.focus.logic.StudyCalendar
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course
import com.estudio.focus.model.Levels
import com.estudio.focus.service.BlockerService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var state: AppState
    private lateinit var content: FrameLayout
    private lateinit var navItems: MutableList<LinearLayout>
    /** La vista de arriba de todo: la usan los avisos de sonido y vibracion. */
    private var raiz: View? = null
    private var tab = TAB_HOME

    private var ring: RingView? = null
    private var tvPhase: TextView? = null
    private var tvReloj: TextView? = null
    /** True mientras el onboarding de cuatro pasos esta en pantalla. */
    private var onboardingAbierto = false
    private var tvTitle: TextView? = null
    private var tvSub: TextView? = null
    private var tvDia: TextView? = null
    /** La escena dibujada por codigo, cuando la captura la pide. Null en uso normal. */
    private var escena: HeroScene? = null

    /** El lugar que pidio la captura, o null en uso normal. Con esto puesto la escena no sigue al
     *  itinerario: dibuja lo que pidio el guion. */
    private var escenaPedida: String? = null

    /** La ultima firma de tramo pintada, para volver a pintar cuando el personaje cambia de lugar. */
    private var tramoPintado = ""
    private var dock: SegmentedDock? = null
    private var ficha: ItemSheet? = null
    /** Si el bloqueo estaba activo en el tick anterior: la sesion se avisa cuando pasa a true. */
    private var estabaBloqueado = false
    private var fasePintada: Phase? = null
    /** El escalonado de las tarjetas de la hoja se hace una sola vez, no en cada apertura. */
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
                }
                Intent.ACTION_SCREEN_ON -> {
                    handler.post(ticker)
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

    /**
     * El reloj de la escena, aparte del de 1 s. Solo llama a la escena y se reprograma a 100 ms
     * mientras tenga algo que animar; si no, vuelve a 1 s. El estado, los textos y el anillo se
     * siguen calculando una vez por segundo en [ticker].
     */
    private val escenaTicker = object : Runnable {
        override fun run() {
            val e = escena ?: return
            e.tick(android.os.SystemClock.elapsedRealtime())
            handler.postDelayed(this, if (e.wantsFrames) 100L else 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // El tema de arranque solo pinta la primera ventana; la actividad vuelve al suyo.
        setTheme(R.style.Theme_EstudioFocus)
        window.statusBarColor = Theme.Color.ink0
        window.navigationBarColor = Theme.Color.ink0
        state = Store.load(this)
        Reminders.sync(this)
        Sound.setEnabled(state.soundOn)
        Haptics.setEnabled(state.soundOn)
        Sound.warm(this)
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

        // Para las capturas de los estados vacios: configura el plan sin tocar la pantalla.
        if (intent?.getBooleanExtra("configurar", false) == true && !state.planConfigured) {
            PlanSetupSheet.applyPlan(this, state, state.examMillis)
            state = Store.load(this)
            buildShell()
        }

        intent?.getStringExtra("seed")?.let { kind ->
            Seed.apply(state, kind)
            Store.save(this, state)
        }
        // Para las capturas: deja un ramo concreto como activo, sin tocar la pantalla.
        intent?.getStringExtra("curso")?.let { id ->
            state.activeCourseId = id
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
        // Para las capturas: abrir la ficha del item o la hoja de Ajustes sin tocar la pantalla.
        if (intent?.getBooleanExtra("ficha", false) == true) {
            raiz?.postDelayed({ abrirFicha() }, 700)
        }
        if (intent?.getBooleanExtra("ajustes", false) == true) {
            raiz?.postDelayed({ showSettings() }, 700)
        }
        // El onboarding va antes que la portada, asi la portada queda encima de el.
        abrirOnboardingSiToca()
        // Al final: la capa de la secuencia queda encima de todo lo que ya se armo.
        // Para la grabacion del movimiento se puede forzar con "launch".
        Log.d("EstudioFocus", "actividad: onCreate " + Integer.toHexString(System.identityHashCode(this)))
        if (intent?.getBooleanExtra("launch", false) == true) {
            LaunchSequence.force(this, state)
        } else {
            LaunchSequence.showIfDue(this, state)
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
        if (intent != null && (
                intent.flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT != 0 ||
                    intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0
                )
        ) {
            // El servicio trajo la app adelante: el bloqueo se activo.
            Sound.play(R.raw.sf_lock_on)
            Haptics.lockOn(raiz)
        }
    }

    override fun onResume() {
        super.onResume()
        escena?.setResumed(true)
        if (escena != null) handler.post(escenaTicker)
        sessionVisible = true
        state = Store.load(this)
        selectTab(tab)
        handler.post(ticker)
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
        handler.removeCallbacks(escenaTicker)
        // Freno 2 de los cinco: la app pasa atras y la escena deja de pedir cuadros.
        escena?.setResumed(false)
        try {
            unregisterReceiver(pantalla)
        } catch (e: Exception) {
        }
    }

    private fun tick() {
        val r = ring ?: return
        val st = Schedule.status(state)
        // La hora va en la franja, al lado del anillo chico: adentro de un anillo de 32 dp no
        // entra texto. El "para el descanso" no cabe en una fila con el resto, y el anillo ya lo
        // dice.
        val reloj = anilloGrande(st)
        if (tvReloj?.text?.toString() != reloj) tvReloj?.text = reloj
        tvTitle?.let { it.text = titularCorto(st.title) }
        // El anillo es el tiempo transcurrido del tramo: al empezar la sesion esta vacio y se va
        // llenando. Antes se llenaba al reves y a los diez segundos se veia como terminado.
        r.fraction = if (st.phase == Phase.LIBRE || st.phase == Phase.DOMINGO || st.phase == Phase.FERIADO || st.phase == Phase.EXAMEN) 0f else st.fraction
        // La sesion empieza: suena y vibra una vez, solo en el paso de apagado a encendido.
        if (st.locked && !estabaBloqueado && sessionVisible) {
            Sound.play(R.raw.sf_session_start)
            Haptics.sessionStart(raiz)
        }
        estabaBloqueado = st.locked
        // Con sesión en curso, cada segundo sale una bolita del anillo.
        if (st.locked) r.pulseBall()
        val chip = phaseLabel(st)
        tvPhase?.visibility = if (chip.isEmpty()) View.GONE else View.VISIBLE
        if (tvPhase?.text?.toString() != chip) {
            tvPhase?.text = chip
            tvPhase?.background = outlined(
                Theme.Color.black78, Theme.R.chip, 1, Theme.Color.white20
            )
            tvPhase?.setTextColor(Theme.Color.textHi)
        }
        // El boton grande cambia con el estado: si se quedo con el texto viejo, la pantalla
        // mostraba una cosa y el boton otra.
        val b = primaryBtn
        if (b != null) {
            val sinNada = !st.locked && sinNadaAgendado(st)
            val quiero = when {
                sinNada && st.phase == Phase.EXAMEN -> "Ver mi avance"
                sinNada -> "Ver el plan de mañana"
                st.locked -> "Abrir Gemini"
                else -> "Marcar lo de hoy"
            }
            if (b.text?.toString() != quiero) {
                b.text = quiero
                primaryText = quiero
                b.setOnClickListener {
                    when {
                        sinNada && st.phase == Phase.EXAMEN -> selectTab(TAB_PROGRESS)
                        // Sin lengueta: el plan vive en Bloqueo y marcar abre la ficha.
                        sinNada -> selectTab(TAB_BLOCK)
                        st.locked -> openGemini()
                        else -> abrirFicha()
                    }
                }
            }
            if (st.locked != primaryLocked) {
                primaryLocked = st.locked
                if (st.locked) pulse(b)
            }
        }
        // En Hoy el acento son dos: el anillo y el boton primario. La etiqueta va en text-mid.
        tvPhase?.setTextColor(Theme.Color.textMid)
        tvTitle?.let { it.text = titularCorto(st.title) }
        tvSub?.text = st.subtitle
        tvDia?.text = lineaDelDia()
        // LA ESCENA SIGUE A LA FASE. Se vuelve a pedir solo cuando la fase cambia: en sesion se
        // estudia sentado, en pausa se descansa de pie y de noche se duerme en la cama.
        val clave = if (escenaPedida != null) ""
        else EscenaHoy.clave(st, minutoPedido(), intent?.getStringExtra("forma"))
        if (fasePintada != st.phase || tramoPintado != clave) {
            fasePintada = st.phase
            tramoPintado = clave
            escena?.let { pintarEscena(it, st) }
        }
    }

    /**
     * Pinta la escena con lo que pida la captura o con el tramo que toque.
     *
     * Los extras los usa solo el guion de capturas: "escena" el lugar, "pose" la pose, "hora" el
     * minuto del dia, "ancla" la columna y "forma" la forma del dia. En uso normal no viene
     * ninguno y todo sale del itinerario y del reloj.
     */
    private fun minutoPedido(): Int? =
        intent?.getStringExtra("hora")?.let { Itinerario.minutos(it) }

    private fun pintarEscena(e: HeroScene, st: Status) {
        EscenaHoy.poner(
            e = e,
            st = st,
            lugar = escenaPedida,
            forzada = intent?.getStringExtra("pose"),
            minuto = minutoPedido(),
            anclaPedida = intent?.getStringExtra("ancla")?.toIntOrNull(),
            formaPedida = intent?.getStringExtra("forma")
        )
    }

    /** Domingo, feriado o dia del examen: no hay un solo bloque en todo el dia. */
    private fun sinNadaAgendado(st: Status): Boolean =
        st.phase == Phase.DOMINGO || st.phase == Phase.FERIADO || st.phase == Phase.EXAMEN

    /**
     * EL TITULAR CORTO DE LA FRANJA. "Termina a las 18:30." no entra en la franja a densidad 3 y
     * se cortaba en "Termina a...". La hora sola tampoco sirve: a la izquierda esta el tiempo que
     * queda, y dos horas juntas sin decir que es cada una se leen mal. "hasta 18:30" dice lo mismo
     * con la mitad de las letras.
     */
    private fun titularCorto(titulo: String): String =
        if (titulo.startsWith("Termina a las ")) "hasta " + titulo.removePrefix("Termina a las ").trimEnd('.')
        else titulo.trimEnd('.')

    /**
     * La linea bajo el titulo en Hoy: cuantos lleva hoy, cuantos le tocan hoy y la racha, con la
     * formula que tenia la app en la v54 ("Hoy 3 de 7 · racha 4"), y al final la fecha del
     * examen, que es el ancla de la app. Los "8 ramos" se fueron a Ajustes. En un dia sin cuota
     * queda solo la racha, para no decir "0 de 0".
     */
    private fun lineaDelDia(): String {
        val racha = state.streakDays()
        val rachaTexto = if (racha == 0) "sin racha" else "racha $racha"
        val cuota = cuotaDeHoy()
        val dia = if (cuota > 0) "Hoy ${state.marksToday()} de $cuota · $rachaTexto" else rachaTexto
        return "$dia · Examen ${fechaExamen()}"
    }

    /** "15 de enero", la fecha del examen como se escribe en castellano. */
    private fun fechaExamen(): String =
        SimpleDateFormat("d 'de' MMMM", Locale("es", "CL")).format(Date(state.examMillis))

    /** La cuota congelada de hoy, o cero si hoy no es dia de estudio. */
    private fun cuotaDeHoy(): Int {
        val ahora = System.currentTimeMillis()
        if (!StudyCalendar.isStudyDay(ahora)) return 0
        val c = Calendar.getInstance()
        c.timeInMillis = ahora
        return if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY) state.quotaSaturday
        else state.quotaWeekday
    }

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

    /**
     * La pildora nombra el dia o la fase, nunca la frase: existe cuando el dia tiene nombre o
     * cuando hay sesion, y en un dia de semana libre no aparece. El titular dice el estado.
     */
    private fun phaseLabel(st: Status): String = when {
        st.phase == Phase.DOMINGO -> "DOMINGO"
        st.phase == Phase.FERIADO -> "FERIADO"
        st.phase == Phase.EXAMEN -> "DÍA DEL EXAMEN"
        st.locked || st.phase == Phase.SESION || st.phase == Phase.PRUEBA -> "ESTUDIO"
        else -> ""
    }

    /** El anillo no lleva palabras: la cuenta si hay sesion, el numero del dia si no. */
    private fun anilloGrande(st: Status): String = when {
        sinCuotaHoy(st) -> ""
        st.locked || st.phase == Phase.SESION || st.phase == Phase.PAUSA || st.phase == Phase.PRUEBA -> st.countdown
        else -> "${state.marksToday()}"
    }

    private fun anilloChico(st: Status): String = when {
        sinCuotaHoy(st) -> ""
        st.locked || st.phase == Phase.SESION -> "para el descanso"
        st.phase == Phase.PAUSA -> "de descanso"
        st.phase == Phase.PRUEBA -> "de prueba"
        else -> "de ${cuotaDeHoy()}"
    }

    /** Domingo, feriado y dia del examen no tienen cuota: el anillo queda solo con la pista. */
    private fun sinCuotaHoy(st: Status): Boolean =
        st.phase == Phase.DOMINGO || st.phase == Phase.FERIADO || st.phase == Phase.EXAMEN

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
        // Sin plan configurado no hay dock: tres pestanas vacias son una invitacion a tocar y
        // no encontrar nada.
        if (state.planConfigured) root.addView(buildNav()) else dock = null
        setContentView(root)
        raiz = root
        // Contenedor nuevo: la cache de pantallas de la cascara anterior ya no sirve.
        pantallas.fill(null)
        sellos.fill(Int.MIN_VALUE)
        visible = null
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
            state.marksToday() * 17 +
            (if (state.planConfigured) 0 else 7)
    }

    /**
     * Las tres pantallas se construyen una vez y se cruzan con un fundido de 240 ms. Antes cada
     * cambio hacia removeAllViews(): el arbol se rearmaba, la animacion se cortaba a mitad y el
     * anillo volvia a cero. Ahora la que sale se va con el mismo fundido y recien despues se
     * saca del arbol, asi que nunca hay un cuadro vacio.
     */
    private val pantallas = arrayOfNulls<View>(3)
    private val sellos = IntArray(3) { Int.MIN_VALUE }
    private var visible: View? = null

    private fun selectTab(index: Int) {
        tab = index
        dock?.select(index)
        val stamp = estadoStamp(index)
        val actual = pantallas[index]
        if (actual != null && sellos[index] == stamp && actual.parent === content) {
            mostrar(actual)
            tick()
            return
        }
        val nueva = when {
            !state.planConfigured -> setupScreen()
            index == TAB_PROGRESS -> progressScreen()
            index == TAB_BLOCK -> blockScreen()
            else -> homeScreen()
        }
        pantallas[index] = nueva
        sellos[index] = stamp
        content.addView(nueva)
        mostrar(nueva)
        if (actual != null && actual !== nueva) {
            actual.animate().alpha(0f)
                .setDuration(Theme.Motion.dur(this, Theme.Motion.move))
                .withEndAction {
                    content.removeView(actual)
                    actual.alpha = 1f
                }.start()
        }
        tick()
    }

    /** Cruce de 240 ms: la que entra y la que sale se ven a la vez, nunca hay un cuadro vacio. */
    private fun mostrar(v: View) {
        val dur = Theme.Motion.dur(this, Theme.Motion.move)
        for (i in 0 until content.childCount) {
            val c = content.getChildAt(i)
            if (c === v) {
                if (c.visibility == View.VISIBLE && c.alpha == 1f) continue
                c.visibility = View.VISIBLE
                c.alpha = 0f
                c.animate().alpha(1f).setDuration(dur)
                    .setInterpolator(Theme.Motion.standard()).start()
            } else if (c.visibility == View.VISIBLE) {
                c.animate().alpha(0f).setDuration(dur)
                    .withEndAction { if (c !== v) c.visibility = View.GONE }.start()
            }
        }
        visible = v
    }

    // ---------------------------------------------------------------- recien instalada

    /**
     * Estado 1: la app recien instalada, sin plan configurado. Explica en una linea y lleva a
     * configurar. Sin dock, sin video del personaje y sin tutorial: la marca quieta alcanza.
     */
    private fun setupScreen(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(Theme.Color.ink0) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(32), 0, dp(32), dp(32))
        }
        root.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        // La marca de la app: el anillo de 72 dp con el punto. Es el logo, no un icono nuevo.
        col.addView(ImageView(this).apply {
            setImageResource(R.drawable.launch_mark)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
        })
        col.addView(
            label("EstudioFocus", Theme.Type.title, Theme.Color.textHi, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(24), 0, 0)
            }
        )
        col.addView(
            label(
                "Tu plan hasta el examen, con el teléfono bloqueado mientras estudias.",
                Theme.Type.body, Theme.Color.textMid
            ).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                setPadding(0, dp(Theme.Sp.m), 0, 0)
            }
        )
        col.addView(
            label(
                "${state.courses.size} ramos · ${state.totalItems} ítems",
                Theme.Type.label, Theme.Color.textLo, true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(Theme.Sp.m), 0, 0)
            }
        )

        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        col.addView(
            label("Configurar mi plan", Theme.Type.bodyStrong, Theme.Color.accentInk, true).apply {
                gravity = Gravity.CENTER
                background = pressable(rounded(Theme.accent, Theme.R.button))
                isClickable = true
                pressFeedback(0.97f)
                setOnClickListener {
                    PlanSetupSheet.show(this@MainActivity, state) { examMillis ->
                        PlanSetupSheet.applyPlan(this@MainActivity, state, examMillis)
                        despuesDeConfigurar()
                    }
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
                )
            }
        )
        col.addView(
            label(
                "Dura hasta el examen. Se puede cambiar después.",
                Theme.Type.caption, Theme.Color.textLo
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(Theme.Sp.m), 0, 0)
            }
        )
        return root
    }

    /** Al confirmar el plan la app cae en Hoy, con el heroe y el anillo. */
    private fun despuesDeConfigurar() {
        state = Store.load(this)
        buildShell()
        tab = TAB_HOME
        selectTab(TAB_HOME)
        handler.post(ticker)
    }

    // ---------------------------------------------------------------- home

    private fun homeScreen(): View {
        val st = Schedule.status(state)
        val root = FrameLayout(this)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // El anillo se sale del heroe hacia abajo: nada puede recortarlo.
            clipChildren = false
            setPadding(dp(Theme.Sp.l), dp(Theme.Sp.s), dp(Theme.Sp.l), 0)
        }
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))


        // El heroe absorbe lo que sobra. Sin lengueta no hay nada flotando: alto disponible
        // menos la barra de la app, el anillo visible, los aires, el boton y la fila Siguiente.
        val hero = FrameLayout(this).apply {
            // El video vive adentro del heroe y no puede pintar fuera de su caja: por eso el
            // recorte de hijos queda encendido y el borde redondeado se aplica al heroe entero.
            clipChildren = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, fpx(24))
                }
            }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(480)
            ).apply { topMargin = dp(Theme.Sp.xs) }
        }
        // El heroe es lo que sobra de verdad: alto disponible menos lo que ya miden el resto de
        // los elementos, con el tope de la especificacion (260 a 520). Se recalcula cada vez que
        // cambia un tamano, porque la pantalla se arma antes de estar pegada a la ventana y ahi
        // las alturas todavia valen cero.
        fun ajustarHeroe() {
            if (root.height <= 0 || col.height <= 0 || hero.height <= 0) return
            val otros = col.height - hero.height
            val alto = (root.height - otros).coerceIn(dp(260), dp(520))
            if (hero.layoutParams.height != alto) {
                hero.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, alto
                ).apply { topMargin = dp(Theme.Sp.xs) }
                hero.requestLayout()
            }
        }
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or0, ob0 ->
            if (r - l != or0 - ol || b - t != ob0 - ot) ajustarHeroe()
        }
        col.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or0, ob0 ->
            if (b - t != ob0 - ot) ajustarHeroe()
        }
        hero.post { ajustarHeroe() }
        // EL DIBUJO ES EL UNICO CAMINO. Hasta hoy el heroe era un MascotView con los videos
        // fotograficos y la escena de pixeles solo aparecia cuando la captura pasaba el extra
        // "escena": la app de verdad mostraba el video. Santiago pidio sacarlos de todos lados,
        // asi que ahora el heroe se dibuja siempre con HeroScene y el extra solo elige el lugar
        // y la pose para las capturas, no el dibujo.
        val cualEscena = intent?.getStringExtra("escena")
        escenaPedida = cualEscena
        val nueva = HeroScene(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            clipToOutline = true
        }
        if (cualEscena == "andamio") {
            // EL ANDAMIO. Relleno de EscenaPrueba para medir el lienzo sin depender del dibujo.
            // Se borra cuando el encuadre quede firmado; hasta entonces se queda, con este nombre.
            nueva.setEscena(
                fondo = EscenaPrueba.fondo,
                props = EscenaPrueba.props,
                frente = EscenaPrueba.frente,
                personaje = EscenaPrueba.personaje,
                clima = null,
                ancla = Lienzo.ANCLA_CENTRO,
                poses = 1,
                cicloMs = 4000,
                luz = Luz.DIA
            )
        } else {
            pintarEscena(nueva, st)
        }
        fasePintada = st.phase
        tramoPintado = if (cualEscena != null) "" else
            EscenaHoy.clave(st, minutoPedido(), intent?.getStringExtra("forma"))
        hero.addView(nueva)
        escena = nueva
        handler.post(escenaTicker)

        // La escena toma todo el alto que queda: no hay encabezado arriba ni nada encima del
        // dibujo. Santiago: "quita todo lo de arriba que dice EstudioFocus etc y esa info
        // muevela a otra parte y asi puedes subir".
        col.addView(hero)

        // LA FRANJA, abajo y en una sola fila: el anillo chico, la hora con el descanso, el
        // titulo de la sesion, el nombre del lugar, el boton de terminar sesion y el engranaje.
        val franja = row().apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
            ).apply { topMargin = dp(Theme.Sp.s) }
        }
        ring = RingView(this).apply {
            val size = dp(32)
            layoutParams = LinearLayout.LayoutParams(size, size)
            fraction = 0f
            // A 32 dp no entra texto adentro: la hora va al lado, en la franja.
            bigText = ""
            smallText = ""
            accentStart = if (st.locked) Theme.accent else Theme.stroke
            accentEnd = if (st.locked) Theme.accent else Theme.stroke
        }
        franja.addView(ring)
        tvReloj = label(anilloGrande(st), Theme.T.label, Theme.text, true)
            .apply { setPadding(dp(8), 0, dp(8), 0) }
        franja.addView(tvReloj)
        tvTitle = label(titularCorto(st.title), Theme.T.label, Theme.textDim, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        franja.addView(tvTitle)
        val chip = label(phaseLabel(st), Theme.T.caption, Theme.textDim, true, 0.12f)
        chip.background = outlined(Theme.Color.black78, Theme.R.chip, 1, Theme.Color.white20)
        chip.setPadding(dp(8), dp(4), dp(8), dp(4))
        chip.visibility = if (phaseLabel(st).isEmpty()) View.GONE else View.VISIBLE
        tvPhase = chip
        franja.addView(chip)
        // Con sesion en curso, salir es un toque, y ahora esta en la franja del pie.
        if (st.locked) {
            franja.addView(label("Terminar", Theme.Type.caption, Theme.Color.textHi, true).apply {
                gravity = Gravity.CENTER
                background = pressable(outlined(Theme.Color.white10, Theme.R.chip, 1f, Theme.textDim))
                setPadding(dp(10), 0, dp(10), 0)
                isClickable = true
                setOnClickListener {
                    Sound.play(R.raw.sf_session_end)
                    Haptics.sessionEnd(raiz)
                    DemoLock.end()
                    state.sessionSkippedUntil = Schedule.endOfCurrentWindow(state)
                    Store.save(this@MainActivity, state)
                    selectTab(TAB_HOME)
                }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)
            ).apply { marginStart = dp(6) })
        }
        // El engranaje de Ajustes baja aca: estaba en el encabezado que se fue, y sin el no
        // habria forma de llegar a Ajustes desde Hoy.
        val gearBox = FrameLayout(this).apply {
            background = pressable(rounded(Theme.surfaceHi, Theme.R.chip))
            isClickable = true
            setOnClickListener { showSettings() }
            pressFeedback(0.92f)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(6) }
        }
        gearBox.addView(AppIcon(this, AppIcon.GEAR).apply {
            tint = Theme.textDim
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18)).apply {
                gravity = Gravity.CENTER
            }
        })
        franja.addView(gearBox)
        col.addView(franja)

        // La linea del dia no se pierde: va abajo, chica y en un solo renglon. Lleva la fecha
        // del examen, que era lo unico de arriba que tenia que seguir a la vista en Hoy.
        tvDia = label(lineaDelDia(), Theme.T.caption, Theme.textDim).apply {
            setPadding(0, dp(6), 0, 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        col.addView(tvDia)
        ring?.animateTo(st.fraction)

        col.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20))
        })
        col.addView(primaryAction(st))
        col.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12))
        })
        col.addView(siguienteFila())
        col.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20))
        })
        return root
    }

    /**
     * El relleno de la ficha de un ramo: ink-3 si tiene marca del catalogo, y el tono que sale de
     * su semilla si no, para que dos ramos nuevos se distingan.
     */
    private fun fondoDeRamo(c: Course): Int =
        if (Marks.hasMark(c.id)) Theme.Color.ink3 else Marks.seededFill(c.colorSeed)

    /** La fila Siguiente de Hoy: monograma, ramo, lo que falta y chevron. Sin boton de acento. */
    private fun siguienteFila(): View {
        val c = state.activeCourse() ?: state.courses.firstOrNull()
        val fila = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressable(rounded(Theme.Color.ink2, Theme.R.sheet))
            setPadding(dp(16), 0, dp(12), 0)
            isClickable = true
            setOnClickListener { abrirFicha() }
            pressFeedback(0.97f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72)
            )
        }
        if (c != null) {
            val ficha = FrameLayout(this).apply {
                background = rounded(fondoDeRamo(c), Theme.R.inner)
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            }
            ficha.addView(MarkView(this@MainActivity, c.id, c.name).apply {
                tint = Theme.Color.textHi
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            })
            fila.addView(ficha)
            val info = col().apply {
                setPadding(dp(Theme.Sp.m), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(label(c.name, Theme.Type.headline, Theme.Color.textHi, true))
            info.addView(label("faltan ${c.totalItems - c.hechos}", Theme.Type.body, Theme.Color.textMid))
            fila.addView(info)
            fila.addView(AppIcon(this, AppIcon.CHEVRON).apply {
                sizeDp = 20
                tint = Theme.Color.textMid
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            })
        }
        return fila
    }

    /** El boton grande del inicio: dice y hace lo que toca segun el estado. */
    private fun primaryAction(st: Status): View {
        // Un dia sin nada agendado no lleva boton de acento: un boton que no hace nada es peor
        // que no tener boton. Va un fantasma de 48 dp con la unica salida util.
        if (!st.locked && sinNadaAgendado(st)) {
            val examen = st.phase == Phase.EXAMEN
            val fantasma = label(
                if (examen) "Ver mi avance" else "Ver el plan de mañana",
                Theme.Type.bodyStrong, Theme.Color.textHi, true
            ).apply {
                gravity = Gravity.CENTER
                background = pressable(outlined(Theme.Color.white10, Theme.R.button, 1f, Theme.textDim))
                isClickable = true
                setOnClickListener {
                    // Sin lengueta, el plan de mañana se ve en Bloqueo, que lleva el riel.
                    if (examen) selectTab(TAB_PROGRESS) else selectTab(TAB_BLOCK)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
                ).apply { topMargin = dp(Theme.Sp.m) }
            }
            primaryBtn = fantasma
            primaryText = if (examen) "Ver mi avance" else "Ver el plan de mañana"
            primaryLocked = false
            return fantasma
        }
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
                text = "Marcar lo de hoy"
                action = { abrirFicha() }
            }
        }
        val b = label(text, Theme.Type.bodyStrong, Theme.Color.accentInk, true).apply {
            gravity = Gravity.CENTER
            background = pressable(rounded(Theme.accent, Theme.R.button))
            setPadding(dp(18), 0, dp(18), 0)
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { action() }
            pressFeedback(0.97f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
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
    private fun dayCard(): View {
        val card = card()
        card.addView(label("TU DÍA", Theme.Type.label, Theme.Color.textLo, true, 0.14f))
        val estadoHoy = Schedule.status(state)
        if (sinNadaAgendado(estadoHoy)) {
            // Una sola fila: un domingo no tiene cinco tramos que mostrar.
            val linea = row().apply {
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(Theme.Sp.m) }
            }
            linea.addView(View(this).apply {
                background = rounded(Theme.Color.textMid, 4)
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                    marginEnd = dp(Theme.Sp.m)
                }
            })
            val textos = col().apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textos.addView(label("Hoy no hay bloqueo", Theme.Type.bodyStrong, Theme.Color.textHi, true))
            textos.addView(label(estadoHoy.subtitle, Theme.Type.body, Theme.Color.textMid))
            linea.addView(textos)
            card.addView(linea)
            return card
        }
        val ahora = Schedule.minuteOfDay()
        for (fila in Schedule.dayPlan()) {
            val actual = ahora >= fila.startMinute && ahora < fila.endMinute
            val linea = row().apply {
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
                )
            }
            // El punto del riel: 8 dp, y 10 dp en acento en el tramo que corre ahora.
            linea.addView(View(this).apply {
                background = rounded(
                    if (actual) Theme.Color.accent else Theme.Color.ink4,
                    if (actual) 5 else 4
                )
                layoutParams = LinearLayout.LayoutParams(
                    dp(if (actual) 10 else 8), dp(if (actual) 10 else 8)
                ).apply { marginEnd = dp(Theme.Sp.m) }
            })
            val hora = when {
                fila.finDelDia -> Schedule.hhmm(fila.startMinute)
                fila.startMinute == 0 -> "Hasta las ${Schedule.hhmm(fila.endMinute)}"
                else -> "${Schedule.hhmm(fila.startMinute)}–${Schedule.hhmm(fila.endMinute)}"
            }
            // La columna de hora arranca en 56 dp y crece si la hora necesita mas: nunca se parte.
            linea.addView(
                label(hora, Theme.Type.body, if (actual) Theme.Color.textHi else Theme.Color.textMid, actual).apply {
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(Theme.Sp.m) }
                    minWidth = dp(56)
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
            card.addView(linea)
        }
        return card
    }

    /** Racha: siete barras, la de hoy con contorno, y el valor solo sobre la mas alta. */
    /**
     * SEMANA POR SEMANA: el historico que ya estaba guardado y no se veia.
     *
     * Una fila por semana del plan, de la primera a la que corre, con el promedio por dia de
     * estudio transcurrido. Al tocar una fila se abren los dias de esa semana. La semana en curso
     * va marcada y con el promedio en acento, porque todavia puede cambiar; las cerradas no.
     * Si una semana no tiene dias de estudio transcurridos, el promedio es un guion y no un cero.
     */
    private fun semanaCard(): View {
        val card = card()
        card.addView(label("SEMANA POR SEMANA", Theme.Type.label, Theme.Color.textLo, true, 0.14f))
        val semanas = Semanas.de(state)
        if (semanas.isEmpty()) {
            card.addView(
                label("Todavía no hay días que mostrar.", Theme.T.bodyS, Theme.Color.textMid)
                    .apply { setPadding(0, dp(10), 0, 0) }
            )
            return card
        }
        val rango = SimpleDateFormat("d MMM", Locale("es", "CL"))
        val diaCorto = SimpleDateFormat("EEE d", Locale("es", "CL"))
        for (s in semanas.reversed()) {
            val fila = row().apply {
                setPadding(0, dp(14), 0, dp(2))
                isClickable = true
            }
            val izq = col().apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            izq.addView(label(
                "Semana ${s.numero}" + if (s.enCurso) " · en curso" else "",
                Theme.T.bodyS, Theme.Color.textHi, true
            ))
            izq.addView(label(
                "${rango.format(Date(s.desde))} al ${rango.format(Date(s.hasta))}",
                Theme.Type.caption, Theme.Color.textMid
            ).apply { setPadding(0, dp(2), 0, 0) })
            fila.addView(izq)
            val p = s.promedio
            fila.addView(label(
                if (p == null) "—" else String.format(Locale.US, "%.1f", p),
                Theme.Type.headline,
                if (s.enCurso) Theme.Color.accent else Theme.Color.textHi,
                true
            ))
            card.addView(fila)
            card.addView(label(
                if (p == null) "todavía sin días de estudio"
                else "${s.items} items en ${s.diasDeEstudio} " +
                    (if (s.diasDeEstudio == 1) "día de estudio" else "días de estudio") +
                    " · meta ${s.meta} · ${s.diasConActividad} con actividad",
                Theme.Type.caption, Theme.Color.textMid
            ).apply { setPadding(0, 0, 0, dp(6)) })

            val cuerpo = col().apply {
                visibility = if (s.enCurso) View.VISIBLE else View.GONE
            }
            for (d in s.dias) {
                val filaDia = row().apply { setPadding(dp(2), dp(5), 0, dp(5)) }
                filaDia.addView(
                    label(
                        diaCorto.format(Date(d.millis)),
                        Theme.Type.caption,
                        if (d.esEstudio) Theme.Color.textHi else Theme.Color.textMid
                    ).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                )
                filaDia.addView(label(
                    if (d.items == 0) "sin marcas" else "${d.items} " + (if (d.items == 1) "item" else "items"),
                    Theme.Type.caption,
                    if (d.items > 0) Theme.Color.textHi else Theme.Color.textMid,
                    d.items > 0
                ))
                if (d.esEstudio && d.meta > 0) {
                    filaDia.addView(label("meta ${d.meta}", Theme.Type.caption, Theme.Color.textMid)
                        .apply { setPadding(dp(10), 0, 0, 0) })
                }
                cuerpo.addView(filaDia)
            }
            card.addView(cuerpo)
            fila.setOnClickListener {
                cuerpo.visibility = if (cuerpo.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            card.addView(divider(this))
        }
        return card
    }

    private fun rachaCard(): View {
        val card = card()
        card.addView(label("RACHA", Theme.Type.label, Theme.Color.textLo, true, 0.14f))
        val dias = (6 downTo 0).map { atras ->
            val key = state.dayKey(System.currentTimeMillis() - atras * 86_400_000L)
            key to state.marksOn(key)
        }
        val maximo = (dias.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        val hoyKey = state.dayKey()
        val fila = row().apply {
            gravity = Gravity.BOTTOM
            setPadding(0, dp(Theme.Sp.m), 0, 0)
        }
        for ((idx, par) in dias.withIndex()) {
            val key = par.first
            val valor = par.second
            val atras = 6 - idx
            val esHoy = key == hoyKey
            val columna = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            // El valor se imprime solo sobre la barra mas alta.
            if (valor == maximo && valor > 0) {
                columna.addView(label("$valor", Theme.Type.caption, Theme.Color.textHi, true))
            }
            // Las siete columnas se dibujan siempre, tambien con cero marcas: las vacias en
            // ink-3, y la de hoy con contorno de 1 px en text-lo.
            val alto = dp(6 + (valor * 46) / maximo)
            columna.addView(View(this).apply {
                background = when {
                    esHoy -> outlined(Theme.Color.transparent, 4, 1f, Theme.Color.textLo)
                    valor > 0 -> rounded(Theme.Color.ink4, 4)
                    else -> rounded(Theme.Color.ink3, 4)
                }
                layoutParams = LinearLayout.LayoutParams(dp(24), alto).apply { topMargin = dp(4) }
            })
            // La inicial del dia, debajo de su columna.
            val dia = Calendar.getInstance().apply {
                timeInMillis = System.currentTimeMillis() - atras * 86_400_000L
            }.get(Calendar.DAY_OF_WEEK)
            val inicial = when (dia) {
                Calendar.MONDAY -> "L"
                Calendar.TUESDAY -> "M"
                Calendar.WEDNESDAY -> "M"
                Calendar.THURSDAY -> "J"
                Calendar.FRIDAY -> "V"
                Calendar.SATURDAY -> "S"
                else -> "D"
            }
            columna.addView(
                label(inicial, Theme.Type.label, Theme.Color.textLo, true).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, dp(Theme.Sp.xs), 0, 0)
                }
            )
            fila.addView(columna)
        }
        card.addView(fila)
        val racha = state.streakDays()
        if (racha == 0) {
            // Estado vacio: la cifra manda, y la linea dice como se empieza.
            val cifra = row().apply {
                gravity = Gravity.BOTTOM
                setPadding(0, dp(Theme.Sp.s), 0, 0)
            }
            cifra.addView(number("0", Theme.Type.numeralL, Theme.text))
            cifra.addView(
                label("días", Theme.Type.body, Theme.Color.textMid).apply {
                    setPadding(dp(Theme.Sp.s), 0, 0, dp(4))
                }
            )
            card.addView(cifra)
            card.addView(
                label("El primer ítem de hoy la empieza.", Theme.Type.body, Theme.Color.textMid)
                    .apply { setPadding(0, dp(Theme.Sp.xs), 0, 0) }
            )
        } else {
            card.addView(
                label(
                    if (racha == 1) "1 día seguido." else "$racha días seguidos.",
                    Theme.Type.body, Theme.Color.textMid
                ).apply { setPadding(0, dp(Theme.Sp.m), 0, 0) }
            )
        }
        return card
    }

    /** Nivel: seis segmentos y dos lineas de texto. Sin formula y con XP dos veces como maximo. */
    private fun nivelCard(): View {
        val card = card()
        card.addView(label("NIVEL", Theme.Type.label, Theme.Color.textLo, true, 0.14f))
        val nivel = state.level
        val top = row().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(Theme.Sp.s), 0, 0)
        }
        val cara = ImageView(this).apply {
            setImageResource(mascotaFor(nivel))
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, dp(14).toFloat())
                }
            }
            clipToOutline = true
        }
        top.addView(cara, LinearLayout.LayoutParams(dp(44), dp(44)))
        top.addView(
            label(
                "$nivel de ${Levels.COUNT} · ${state.levelName}",
                Theme.Type.headline, Theme.Color.textHi, true
            ).apply { setPadding(dp(Theme.Sp.m), 0, 0, 0) }
        )
        card.addView(top)
        // Seis segmentos de 4 dp con 4 de separacion, llenos hasta el nivel actual.
        val segmentos = row().apply { setPadding(0, dp(Theme.Sp.m), 0, 0) }
        for (i in 1..Levels.COUNT) {
            val lleno = i < nivel
            val actual = i == nivel
            val pct = if (actual && state.levelXpSpan > 0) {
                (state.xpInLevel.toFloat() / state.levelXpSpan).coerceIn(0f, 1f)
            } else 0f
            val seg = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = rounded(if (lleno) Theme.Color.accent else Theme.Color.ink4, 2)
                layoutParams = LinearLayout.LayoutParams(0, dp(4), 1f).apply {
                    marginEnd = if (i < Levels.COUNT) dp(4) else 0
                }
            }
            // El tramo en curso se llena hasta donde va el XP del nivel: no queda en gris.
            if (actual && pct > 0f) {
                seg.addView(View(this).apply {
                    background = rounded(Theme.Color.accent, 2)
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, pct
                    )
                })
                seg.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - pct
                    )
                })
            }
            segmentos.addView(seg)
        }
        card.addView(segmentos)
        card.addView(
            label(
                if (nivel >= Levels.COUNT) "Plan cerrado: ${state.totalHechos} de ${state.totalItems} ítems."
                else "${state.xpInLevel} de ${state.levelXpSpan} XP en este nivel.",
                Theme.Type.body, Theme.Color.textMid
            ).apply { setPadding(0, dp(Theme.Sp.s), 0, 0) }
        )
        return card
    }

    /** Siguiente: la marca del ramo, lo que falta y el boton que abre la ficha. */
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
                background = rounded(if (d.second > 0) Theme.Color.accent else Theme.Color.white13, 5)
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
            background = if (selected) outlined(Theme.Color.accent13, 18, 1.5f, Theme.Color.accent)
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
        // El total va con su porcentaje, igual que cada ramo: "0 de 172 marcados · 0%".
        val pctTotal = if (state.totalItems == 0) 0
            else Math.round(state.totalHechos * 100f / state.totalItems)
        hero.addView(
            label(
                "${state.totalHechos} de ${state.totalItems} marcados · $pctTotal%",
                Theme.Type.caption, Theme.Color.textMid
            ).apply { setPadding(0, dp(6), 0, 0) }
        )
        col.addView(hero)

        // Las tarjetas que vivian en la hoja de Hoy tienen un solo destino: Racha y Nivel van
        // aca, despues de la barra global.
        col.addView(rachaCard())
        col.addView(nivelCard())
        // El historico va entre las tarjetas de siempre y la lista de ramos: suma sin mover nada.
        col.addView(semanaCard())

        // Lista de filas de 72 dp con hairline entre ellas, sin borde de tarjeta.
        for ((i, c) in state.courses.withIndex()) {
            col.addView(courseRow(c))
            if (i < state.courses.size - 1) col.addView(divider(this))
        }
        return scroll
    }

    private fun courseRow(c: Course): View {
        val fila = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // Fila de lista: 72 dp de alto, sin borde de tarjeta. El separador lo pone la lista.
            background = pressable(rounded(Theme.Color.transparent, 0))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72)
            )
            isClickable = true
            pressFeedback(0.985f)
            setOnClickListener {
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
        val marca = FrameLayout(this).apply {
            background = rounded(fondoDeRamo(c), Theme.R.inner)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            transitionName = "ramo-${c.id}"
        }
        marca.addView(MarkView(this@MainActivity, c.id, c.name).apply {
            tint = Theme.Color.textHi
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        fila.addView(marca)
        val info = col().apply {
            setPadding(dp(Theme.Sp.m), 0, dp(Theme.Sp.m), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        info.addView(label(c.name, Theme.Type.headline, Theme.Color.textHi, true))
        // Sin ayudantias, una sola cifra: la cadena "0 de 0" no aparece en ninguna pantalla.
        info.addView(
            label(
                if (c.totalAyudantias > 0) {
                    "${c.clasesHechas} de ${c.totalClases} clases · " +
                        "${c.ayudantiasHechas} de ${c.totalAyudantias} ayudantías"
                } else {
                    "${c.clasesHechas} de ${c.totalClases} clases"
                },
                Theme.Type.caption, Theme.Color.textMid
            )
        )
        // La barra de 4 dp: dice en que ramo va sin tener que leer ocho porcentajes.
        val barra = BarView(this).apply {
            progress = 0f
            startColor = Theme.Color.accent
            endColor = Theme.Color.accent
        }
        info.addView(barra, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(4)
        ).apply { topMargin = dp(6) })
        barra.post { barra.animateTo(c.pct / 100f) }
        fila.addView(info)
        fila.addView(label("${c.pct}%", Theme.Type.bodyStrong, Theme.Color.textHi, true))
        return fila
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
        // Tu dia vive en Bloqueo, arriba, como el riel de hoy.
        col.addView(dayCard())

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
            if (on) Theme.Color.accentDeep else Theme.Color.danger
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

        val how = card()
        how.addView(HowItWorksSheet.row(this))
        col.addView(how)

        return scroll
    }

    // ---------------------------------------------------------------- helpers

    private fun headerRow(linea: String? = null): View {
        val row = row().apply { setPadding(0, dp(4), 0, dp(18)) }
        val t = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        t.addView(title("EstudioFocus", Theme.T.h1, Theme.text))
        val sub = body(
            linea ?: "Examen 15 de enero · 8 ramos", Theme.textDim, Theme.T.label
        ).apply {
            setPadding(0, dp(2), 0, 0)
            // En un telefono angosto la linea del dia se parte en dos renglones antes que
            // recortar la fecha del examen.
            if (linea != null) maxLines = 2
        }
        // Solo la linea de Hoy se refresca sola: en Avance y Ajustes el texto es fijo.
        if (linea != null) tvDia = sub
        t.addView(sub)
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

    private fun card(): LinearLayout = cardBox(Theme.Sp.xl, Theme.Sp.xl, bottom = Theme.Sp.m)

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

    private fun abrirFicha() {
        val f = ItemSheet(this)
        ficha = f
        f.show(
            onChanged = { nuevo ->
                state = nuevo
                selectTab(TAB_HOME)
            },
            onClosed = { selectTab(TAB_HOME) }
        )
    }

    override fun onBackPressed() {
        // El onboarding intercepta el atras: vuelve un paso y, en el paso 1, deja salir.
        if (OnboardingHost.handleBack()) return
        val f = ficha
        if (f != null && f.isOpen) {
            f.dismiss()
            return
        }
        super.onBackPressed()
    }

    /** El resultado del permiso del calendario, que solo pide el primer paso del onboarding. */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        if (!OnboardingHost.onRequestPermissionsResult(requestCode, grantResults)) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    /**
     * El onboarding se muestra una vez por instalacion: lo dice onboardingDone, no la falta de
     * plan. Si lo ataramos a la falta de plan, cada vez que alguien vacia sus ramos tendria que
     * recorrer los cuatro pasos otra vez.
     */
    private fun abrirOnboardingSiToca() {
        if (state.onboardingDone || onboardingAbierto) return
        onboardingAbierto = true
        OnboardingHost.show(
            this,
            courses = OnboardingCourses::step,
            schedule = OnboardingSchedule::step,
            onConfirm = { r -> cerrarOnboarding(r) }
        )
    }

    /**
     * El cierre, en el orden que fija la nota: primero el borrador al estado (ramos con sus
     * minutos y su semilla, y el horario), despues el cierre que ya existia en PlanSetupSheet
     * (dia de hoy, configurado, cuota congelada y guardado) y al final la marca del onboarding.
     */
    private fun cerrarOnboarding(r: OnboardingResult) {
        onboardingAbierto = false
        aplicarOnboarding(state, r)
        PlanSetupSheet.applyPlan(this, state, r.examMillis)
        state.onboardingDone = true
        Store.save(this, state)
        despuesDeConfigurar()
    }

    private fun showSettings() {
        SettingsSheet.show(this, state) { selectTab(tab) }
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
