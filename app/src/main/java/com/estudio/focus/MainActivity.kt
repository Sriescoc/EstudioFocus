package com.estudio.focus

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.estudio.focus.data.StudyRepository
import com.estudio.focus.logic.CoachAnalyzer
import com.estudio.focus.logic.ScheduleManager
import com.estudio.focus.logic.WindowMode
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course
import com.estudio.focus.model.Difficulty
import com.estudio.focus.model.MacroBlockType
import com.estudio.focus.model.YieldLevel
import com.estudio.focus.service.FocusBlockerAccessibilityService

class MainActivity : AppCompatActivity() {

    private lateinit var repo: StudyRepository
    private lateinit var state: AppState

    private lateinit var statusCard: LinearLayout
    private lateinit var tvStatusTitle: TextView
    private lateinit var tvStatusSubtitle: TextView
    private lateinit var btnAccessibilityStatus: Button
    private lateinit var btnTestLock: Button
    private lateinit var btnToggleLock: Button

    private lateinit var tvCoachAdvice: TextView
    private lateinit var btnEditDays: Button

    private lateinit var tvActiveBlockHeader: TextView
    private lateinit var btnSelectCourse: Button
    private lateinit var cbClasses: CheckBox
    private lateinit var cbAyudantias: CheckBox
    private lateinit var cbEjercicios: CheckBox
    private lateinit var btnFinishBlock: Button

    private lateinit var coursesContainer: LinearLayout
    private lateinit var logsContainer: LinearLayout

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refreshLiveClockUI()
            handler.postDelayed(this, 5000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = StudyRepository(this)
        state = repo.loadState()

        buildUI()
        handleBlockedIntent(intent)
        refreshAllUI()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleBlockedIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshAllUI()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun handleBlockedIntent(intent: Intent?) {
        val blockedPkg = intent?.getStringExtra("BLOCKED_APP_ATTEMPT")
        if (!blockedPkg.isNullOrBlank()) {
            Toast.makeText(
                this,
                "Teléfono bloqueado en sesión de estudio. Espera tu Mini-Break de 10 min.",
                Toast.LENGTH_LONG
            ).show()
            intent.removeExtra("BLOCKED_APP_ATTEMPT")
        }
    }

    private fun buildUI() {
        val rootScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F1F5F9"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        rootScroll.addView(root)

        // Header Row
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val tvAppTitle = TextView(this).apply {
            text = "EstudioFocus · Plan & Bloqueo"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnBackup = Button(this).apply {
            text = "Respaldo"
            textSize = 12f
            setOnClickListener { showBackupDialog() }
        }
        headerRow.addView(tvAppTitle)
        headerRow.addView(btnBackup)
        root.addView(headerRow)

        // 1. Live Status & Blocker Card
        statusCard = createCard(Color.parseColor("#1E3A8A"))
        tvStatusTitle = TextView(this).apply {
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        tvStatusSubtitle = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, dp(4), 0, dp(10))
        }
        val lockControlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnAccessibilityStatus = Button(this).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        btnToggleLock = Button(this).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                state.lockEnabled = !state.lockEnabled
                repo.saveState(state)
                refreshLiveClockUI()
            }
        }
        btnTestLock = Button(this).apply {
            text = "Probar 1m"
            textSize = 11f
            setOnClickListener {
                state.testLockUntilMillis = System.currentTimeMillis() + 60_000L
                repo.saveState(state)
                refreshLiveClockUI()
                Toast.makeText(this@MainActivity, "Bloqueo de prueba activo por 60 segundos.", Toast.LENGTH_SHORT).show()
            }
        }
        lockControlsRow.addView(btnAccessibilityStatus)
        lockControlsRow.addView(btnToggleLock)
        lockControlsRow.addView(btnTestLock)

        statusCard.addView(tvStatusTitle)
        statusCard.addView(tvStatusSubtitle)
        statusCard.addView(lockControlsRow)
        root.addView(statusCard)

        // 2. Active Macro-Block Card (1 single subject per Macro-Block + sections)
        val blockCard = createCard(Color.WHITE)
        tvActiveBlockHeader = TextView(this).apply {
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
        }
        val tvBlockHint = TextView(this).apply {
            text = "1 sola materia entera por Macro-Bloque (Mañana 10:30–13:20 / Tarde 16:00–17:50). Marca qué secciones estás trabajando:"
            textSize = 12f
            setTextColor(Color.parseColor("#475569"))
            setPadding(0, dp(4), 0, dp(8))
        }
        btnSelectCourse = Button(this).apply {
            text = "Seleccionar Materia del Macro-Bloque"
            setOnClickListener { showSelectCourseDialog() }
        }

        val checksRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(6))
        }
        cbClasses = CheckBox(this).apply {
            text = "Clases"
            isChecked = state.selClasses
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnCheckedChangeListener { _, isChecked ->
                state.selClasses = isChecked
                repo.saveState(state)
            }
        }
        cbAyudantias = CheckBox(this).apply {
            text = "Ayudantías"
            isChecked = state.selAyudantias
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnCheckedChangeListener { _, isChecked ->
                state.selAyudantias = isChecked
                repo.saveState(state)
            }
        }
        cbEjercicios = CheckBox(this).apply {
            text = "Ejercicios"
            isChecked = state.selEjercicios
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnCheckedChangeListener { _, isChecked ->
                state.selEjercicios = isChecked
                repo.saveState(state)
            }
        }
        checksRow.addView(cbClasses)
        checksRow.addView(cbAyudantias)
        checksRow.addView(cbEjercicios)

        btnFinishBlock = Button(this).apply {
            text = "Cerrar Macro-Bloque y Registrar Avance"
            setBackgroundColor(Color.parseColor("#0F766E"))
            setTextColor(Color.WHITE)
            setOnClickListener { showLogProgressDialog() }
        }

        blockCard.addView(tvActiveBlockHeader)
        blockCard.addView(tvBlockHint)
        blockCard.addView(btnSelectCourse)
        blockCard.addView(checksRow)
        blockCard.addView(btnFinishBlock)
        root.addView(blockCard)

        // 3. Coach Card ("¿Cómo voy?")
        val coachCard = createCard(Color.parseColor("#EFF6FF"))
        val coachHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tvCoachTitle = TextView(this).apply {
            text = "¿Cómo voy? · Diagnóstico y Ritmo"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#1E3A8A"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnEditDays = Button(this).apply {
            textSize = 11f
            setOnClickListener { showEditStudyDaysDialog() }
        }
        coachHeaderRow.addView(tvCoachTitle)
        coachHeaderRow.addView(btnEditDays)

        tvCoachAdvice = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#1E293B"))
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1.1f)
        }
        coachCard.addView(coachHeaderRow)
        coachCard.addView(tvCoachAdvice)
        root.addView(coachCard)

        // 4. Courses Section Header
        val tvCoursesHeader = TextView(this).apply {
            text = "Tus 8 Materias (Toca dificultad para cambiar · Toca % para calibrar)"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(tvCoursesHeader)

        coursesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(coursesContainer)

        // 5. Recent Logs Section
        val tvLogsHeader = TextView(this).apply {
            text = "Últimos Macro-Bloques Registrados"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, dp(12), 0, dp(8))
        }
        root.addView(tvLogsHeader)

        logsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(logsContainer)

        setContentView(rootScroll)
    }

    private fun refreshAllUI() {
        refreshLiveClockUI()

        val status = ScheduleManager.getStatus(
            lockEnabled = state.lockEnabled,
            testLockUntilMillis = state.testLockUntilMillis
        )
        val activeCourse = state.courses.find { it.id == state.activeCourseId }
        val activeSlotLabel = status.currentMacroBlock?.label ?: "Bloque Libre / Selección Manual"
        tvActiveBlockHeader.text = activeSlotLabel
        btnSelectCourse.text = if (activeCourse != null) {
            "Materia activa: ${activeCourse.name} (${activeCourse.difficulty.label})"
        } else {
            "Elegir materia para este Macro-Bloque"
        }

        btnEditDays.text = "Plan: ${state.totalStudyDaysPlanned} días"
        tvCoachAdvice.text = CoachAnalyzer.buildAdvice(state, status.currentMacroBlock)

        renderCourses()
        renderLogs()
    }

    private fun refreshLiveClockUI() {
        val status = ScheduleManager.getStatus(
            lockEnabled = state.lockEnabled,
            testLockUntilMillis = state.testLockUntilMillis
        )
        tvStatusTitle.text = status.title
        tvStatusSubtitle.text = status.subtitle

        val bgColor = when (status.mode) {
            WindowMode.FOCUS_LOCKED -> Color.parseColor("#991B1B")
            WindowMode.MINI_BREAK_UNLOCKED -> Color.parseColor("#065F46")
            WindowMode.REVIEW_CIERRE -> Color.parseColor("#1E40AF")
            WindowMode.FREE_UNLOCKED, WindowMode.SUNDAY_OFF -> Color.parseColor("#1E293B")
        }
        (statusCard.background as? GradientDrawable)?.setColor(bgColor)

        val serviceReady = FocusBlockerAccessibilityService.isServiceEnabled(this)
        btnAccessibilityStatus.text = if (serviceReady) "Permiso Bloqueo: OK" else "Activar Bloqueo"
        btnToggleLock.text = if (state.lockEnabled) "Auto-Bloqueo: ON" else "Auto-Bloqueo: OFF"
    }

    private fun renderCourses() {
        coursesContainer.removeAllViews()
        for (course in state.courses) {
            val card = createCard(Color.WHITE)

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val tvName = TextView(this).apply {
                text = course.name
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0F172A"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnDiff = Button(this).apply {
                text = course.difficulty.label
                textSize = 11f
                val badgeColor = when (course.difficulty) {
                    Difficulty.ALTA -> Color.parseColor("#FEE2E2")
                    Difficulty.MEDIA -> Color.parseColor("#FEF3C7")
                    Difficulty.BAJA -> Color.parseColor("#DCFCE7")
                }
                setBackgroundColor(badgeColor)
                setTextColor(Color.parseColor("#0F172A"))
                setOnClickListener {
                    course.difficulty = course.difficulty.next()
                    repo.saveState(state)
                    refreshAllUI()
                }
            }
            topRow.addView(tvName)
            topRow.addView(btnDiff)

            val pct = course.computedEstimatedPercent()
            val overrideTag = if (course.manualOverridePercent != null) " (ajustado manual)" else " (estimado)"
            val pctRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            val tvPct = TextView(this).apply {
                text = "Avance: $pct%$overrideTag"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1E3A8A"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnCalibrate = Button(this).apply {
                text = "Calibrar %"
                textSize = 11f
                setOnClickListener { showCalibratePercentDialog(course) }
            }
            pctRow.addView(tvPct)
            pctRow.addView(btnCalibrate)

            val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = pct
            }

            val tvCounts = TextView(this).apply {
                text = "Clases: ${course.completedClasses}/${course.totalClasses}   ·   " +
                    "Ayudantías: ${course.completedAyudantias}/${course.totalAyudantias}   ·   " +
                    "Práctica: ${course.completedEjercicios}/${course.totalEjercicios}"
                textSize = 12f
                setTextColor(Color.parseColor("#334155"))
                setPadding(0, dp(6), 0, dp(2))
            }
            val tvDetail = TextView(this).apply {
                text = "Canvas: ${course.canvasDetail} (${course.rawBlocksCount} bloques)"
                textSize = 11f
                setTextColor(Color.parseColor("#64748B"))
            }

            card.addView(topRow)
            card.addView(pctRow)
            card.addView(progressBar)
            card.addView(tvCounts)
            card.addView(tvDetail)
            coursesContainer.addView(card)
        }
    }

    private fun renderLogs() {
        logsContainer.removeAllViews()
        val recent = state.logs.take(8)
        if (recent.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Aún no has cerrado ningún Macro-Bloque. Selecciona una materia arriba y registra tu primera sesión."
                textSize = 12f
                setTextColor(Color.parseColor("#64748B"))
            }
            logsContainer.addView(emptyTv)
            return
        }
        for (log in recent) {
            val card = createCard(Color.WHITE)
            val sections = mutableListOf<String>()
            if (log.studiedClasses) sections.add("Clases +${log.classesDelta}")
            if (log.studiedAyudantias) sections.add("Ayudantías +${log.ayudantiasDelta}")
            if (log.studiedEjercicios) sections.add("Ejercicios +${log.ejerciciosDelta}")

            val tvTop = TextView(this).apply {
                text = "${log.dateKey} · ${log.macroBlock.name} → ${log.courseName}"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0F172A"))
            }
            val tvSub = TextView(this).apply {
                text = "Secciones: ${sections.joinToString(", ")} | Rendimiento: ${log.yieldLevel.label}" +
                    if (log.note.isNotBlank()) "\nNota: ${log.note}" else ""
                textSize = 12f
                setTextColor(Color.parseColor("#475569"))
                setPadding(0, dp(3), 0, 0)
            }
            card.addView(tvTop)
            card.addView(tvSub)
            logsContainer.addView(card)
        }
    }

    private fun showSelectCourseDialog() {
        val status = ScheduleManager.getStatus(
            lockEnabled = state.lockEnabled,
            testLockUntilMillis = state.testLockUntilMillis
        )
        val sortedCourses = when (status.currentMacroBlock) {
            MacroBlockType.MANANA -> state.courses.sortedWith(
                compareBy<Course> { it.difficulty.ordinal }.thenBy { it.computedEstimatedPercent() }
            )
            MacroBlockType.TARDE -> state.courses.sortedWith(
                compareByDescending<Course> { it.difficulty.ordinal }.thenBy { it.computedEstimatedPercent() }
            )
            null -> state.courses
        }

        val labels = sortedCourses.map {
            "${it.name} [${it.difficulty.label} · ${it.computedEstimatedPercent()}%]"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(
                if (status.currentMacroBlock == MacroBlockType.MANANA)
                    "Elige Materia Mañana (Pesadas arriba)"
                else
                    "Elige Materia para el Macro-Bloque"
            )
            .setItems(labels) { _, which ->
                val chosen = sortedCourses[which]
                state.activeCourseId = chosen.id
                state.activeBlockDateKey = ScheduleManager.todayKey()
                state.activeBlockType = status.currentMacroBlock ?: MacroBlockType.MANANA
                if (chosen.totalAyudantias == 0) {
                    state.selAyudantias = false
                    cbAyudantias.isChecked = false
                }
                repo.saveState(state)
                refreshAllUI()
            }
            .show()
    }

    private fun showLogProgressDialog() {
        val course = state.courses.find { it.id == state.activeCourseId } ?: state.courses.first()
        val status = ScheduleManager.getStatus(
            lockEnabled = state.lockEnabled,
            testLockUntilMillis = state.testLockUntilMillis
        )
        var selectedMacro = status.currentMacroBlock ?: MacroBlockType.MANANA
        var selectedYield = YieldLevel.NORMAL

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        val tvCourse = TextView(this).apply {
            text = "Materia: ${course.name}"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        }
        layout.addView(tvCourse)

        val btnMacroToggle = Button(this).apply {
            text = "Bloque: ${selectedMacro.label}"
            setOnClickListener {
                selectedMacro = if (selectedMacro == MacroBlockType.MANANA) MacroBlockType.TARDE else MacroBlockType.MANANA
                text = "Bloque: ${selectedMacro.label}"
            }
        }
        layout.addView(btnMacroToggle)

        val etClasses = EditText(this).apply {
            hint = "Clases avanzadas hoy (Actual: ${course.completedClasses}/${course.totalClasses})"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(if (state.selClasses) "1" else "0")
        }
        val etAyudantias = EditText(this).apply {
            hint = "Ayudantías resueltas hoy (Actual: ${course.completedAyudantias}/${course.totalAyudantias})"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(if (state.selAyudantias && course.totalAyudantias > 0) "1" else "0")
        }
        val etEjercicios = EditText(this).apply {
            hint = "Ejercicios / ítems hechos hoy (Actual: ${course.completedEjercicios}/${course.totalEjercicios})"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(if (state.selEjercicios) "2" else "0")
        }
        layout.addView(etClasses)
        if (course.totalAyudantias > 0) layout.addView(etAyudantias)
        layout.addView(etEjercicios)

        val tvYieldLabel = TextView(this).apply {
            text = "¿Cuánto te cundió el estudio en este bloque?"
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(4))
        }
        layout.addView(tvYieldLabel)

        val btnYield = Button(this).apply {
            text = selectedYield.label
            setOnClickListener {
                val levels = YieldLevel.values()
                val nextIdx = (levels.indexOf(selectedYield) + 1) % levels.size
                selectedYield = levels[nextIdx]
                text = selectedYield.label
            }
        }
        layout.addView(btnYield)

        val etNote = EditText(this).apply {
            hint = "Nota rápida o duda pendiente (opcional)"
        }
        layout.addView(etNote)

        AlertDialog.Builder(this)
            .setTitle("Cerrar Macro-Bloque")
            .setView(layout)
            .setPositiveButton("Guardar Avance") { _, _ ->
                val cDelta = etClasses.text.toString().toIntOrNull() ?: 0
                val aDelta = etAyudantias.text.toString().toIntOrNull() ?: 0
                val eDelta = etEjercicios.text.toString().toIntOrNull() ?: 0
                repo.recordSession(
                    state = state,
                    courseId = course.id,
                    macroBlock = selectedMacro,
                    studiedClasses = state.selClasses || cDelta > 0,
                    studiedAyudantias = state.selAyudantias || aDelta > 0,
                    studiedEjercicios = state.selEjercicios || eDelta > 0,
                    classesDelta = cDelta,
                    ayudantiasDelta = aDelta,
                    ejerciciosDelta = eDelta,
                    yieldLevel = selectedYield,
                    note = etNote.text.toString()
                )
                refreshAllUI()
                Toast.makeText(this, "Avance guardado en ${course.name}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showCalibratePercentDialog(course: Course) {
        val current = course.computedEstimatedPercent()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }
        val tvVal = TextView(this).apply {
            text = "Porcentaje real estimado: $current%"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        val seek = SeekBar(this).apply {
            max = 100
            progress = current
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    tvVal.text = "Porcentaje real estimado: $p%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        layout.addView(tvVal)
        layout.addView(seek)

        AlertDialog.Builder(this)
            .setTitle("Calibrar ${course.name}")
            .setView(layout)
            .setPositiveButton("Fijar %") { _, _ ->
                course.manualOverridePercent = seek.progress
                repo.saveState(state)
                refreshAllUI()
            }
            .setNeutralButton("Volver a Automático") { _, _ ->
                course.manualOverridePercent = null
                repo.saveState(state)
                refreshAllUI()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showEditStudyDaysDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(state.totalStudyDaysPlanned.toString())
        }
        AlertDialog.Builder(this)
            .setTitle("Días totales de estudio disponibles")
            .setMessage("Define cuántos días hábiles tienes para cubrir tus 8 ramos y recalcular el ritmo sugerido:")
            .setView(input)
            .setPositiveButton("Actualizar") { _, _ ->
                val days = input.text.toString().toIntOrNull()
                if (days != null && days > 0) {
                    state.totalStudyDaysPlanned = days
                    repo.saveState(state)
                    refreshAllUI()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showBackupDialog() {
        val options = arrayOf("Copiar respaldo JSON al portapapeles", "Restaurar desde JSON pegado")
        AlertDialog.Builder(this)
            .setTitle("Respaldo de progreso")
            .setItems(options) { _, which ->
                if (which == 0) {
                    val json = repo.exportJson(state)
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("EstudioFocusBackup", json))
                    Toast.makeText(this, "Respaldo JSON copiado al portapapeles.", Toast.LENGTH_LONG).show()
                } else {
                    val et = EditText(this).apply { hint = "Pega aquí el respaldo JSON" }
                    AlertDialog.Builder(this)
                        .setTitle("Restaurar respaldo")
                        .setView(et)
                        .setPositiveButton("Restaurar") { _, _ ->
                            val restored = repo.importJson(et.text.toString())
                            if (restored != null) {
                                state = restored
                                refreshAllUI()
                                Toast.makeText(this, "Progreso restaurado.", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this, "JSON inválido.", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("Cancelar", null)
                        .show()
                }
            }
            .show()
    }

    private fun createCard(bgColor: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            elevation = dp(2).toFloat()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
