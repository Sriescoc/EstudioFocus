package com.estudio.focus.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import com.estudio.focus.data.Store
import com.estudio.focus.logic.BlockRules
import com.estudio.focus.logic.Schedule
import com.estudio.focus.ui.MainActivity

/**
 * Bloqueador con dos redes: escucha los cambios de ventana y ademas revisa cada 600 ms cual es
 * la app de adelante.
 *
 * La v2 solo escuchaba el primer cambio de ventana y ademas se quedaba pegada con una bandera
 * (isShowing) que nunca se apagaba: la primera vez bloqueaba y despues dejaba pasar todo.
 * Ahora la decision no depende de ninguna bandera de estado, se toma mirando siempre la app que
 * esta adelante, asi que da lo mismo si la app se abre desde el cajon, desde la barra de abajo,
 * desde recientes o volviendo con el boton de atras.
 */
class BlockerService : AccessibilityService() {

    /** La revision corre en su propio hilo: no queremos cargar el hilo principal de la app. */
    private val worker: HandlerThread = HandlerThread("bloqueador").apply { start() }
    private val handler = Handler(worker.looper)
    private var lastPkg = ""
    private var lastEventAt = 0L
    private var lastShowAt = 0L
    private var failures = 0
    private var cachedLocked = false
    private var cachedAt = 0L

    /**
     * Revision de respaldo. Antes corria cada 700 ms para siempre y en cada vuelta pedia el
     * arbol de cada ventana: eso es lo que mantenia el telefono caliente con la app en segundo
     * plano. Ahora solo mira cuando de verdad hay un tramo de estudio en curso y la pantalla
     * esta encendida; el resto del tiempo se despierta cada 5 segundos a leer una bandera.
     */
    private val watchdog = object : Runnable {
        override fun run() {
            var vigilando = false
            try {
                vigilando = locked()
                if (vigilando && pantallaEncendida()) evaluate(foregroundPackage())
            } catch (e: Exception) {
                // nunca dejamos que una excepcion apague la revision
            }
            handler.postDelayed(this, if (vigilando) 1000L else 5000L)
        }
    }

    private fun pantallaEncendida(): Boolean = try {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        pm.isInteractive
    } catch (e: Exception) {
        true
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(watchdog)
        handler.post(watchdog)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) {
            lastPkg = pkg
            lastEventAt = System.currentTimeMillis()
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            evaluate(pkg.ifBlank { foregroundPackage() })
        }
    }

    /**
     * App que esta adelante. Se usa el paquete del ultimo evento de accesibilidad, que es
     * gratis, y solo si el evento es viejo se pregunta una vez por la ventana activa.
     * Antes se pedia w.root de cada ventana: una llamada cara al sistema, dos veces por
     * segundo, todo el dia, y era la principal fuente de calor.
     */
    private fun foregroundPackage(): String {
        if (lastPkg.isNotBlank() && System.currentTimeMillis() - lastEventAt < 2000L) return lastPkg
        try {
            val p = rootInActiveWindow?.packageName?.toString()
            if (!p.isNullOrBlank()) {
                lastPkg = p
                return p
            }
        } catch (e: Exception) {
        }
        return lastPkg
    }

    private fun locked(): Boolean {
        val now = System.currentTimeMillis()
        if (now - cachedAt < 3000L) return cachedLocked
        cachedAt = now
        cachedLocked = try {
            Schedule.status(Store.load(this), now).locked
        } catch (e: Exception) {
            false
        }
        return cachedLocked
    }

    private fun evaluate(pkg: String) {
        // Sin pantalla de bloqueo aparte no hay superficie que tapar otras apps:
        // el bloqueo ahora es un estado dentro de la app, asi que el servicio no cubre nada.
        if (pkg.isBlank()) return
        // Ya estamos en la pantalla de estudio.
        if (pkg == packageName) return
        // Si tres veces seguidas Android no dejo abrir el bloqueo, no dejamos el telefono atrapado.
        if (failures >= 3) return
        if (BlockRules.isAllowed(this, pkg)) return
        // La pantalla de estudio ya esta arriba: no la relanzamos (evita parpadeo y que el
        // lanzador se caiga a golpes de actividad).
        // Si la app ya esta arriba no se relanza (evita parpadeo); el limite de abajo
        // se encarga de no repetir el lanzamiento cuando el evento llega antes del onPause.
        if (MainActivity.sessionVisible && System.currentTimeMillis() - lastShowAt < 1500L) return
        if (!locked()) return

        val now = System.currentTimeMillis()
        if (now - lastShowAt < 1200L) return
        lastShowAt = now
        show(pkg)
    }

    private fun show(pkg: String) {
        // El bloqueo es la propia app en estado de sesion, no una pantalla aparte.
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
            putExtra("session", true)
        }
        try {
            startActivity(intent)
            failures = 0
        } catch (e: Exception) {
            failures++
            try {
                performGlobalAction(GLOBAL_ACTION_HOME)
            } catch (e2: Exception) {
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacks(watchdog)
        try {
            worker.quitSafely()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val expected = "${context.packageName}/${BlockerService::class.java.canonicalName}"
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) return true
            }
            return false
        }
    }
}
