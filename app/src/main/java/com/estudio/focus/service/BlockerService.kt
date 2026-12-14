package com.estudio.focus.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.provider.Settings
import com.estudio.focus.data.Store
import com.estudio.focus.logic.BlockRules
import com.estudio.focus.logic.Schedule
import com.estudio.focus.ui.LockActivity

/**
 * Bloqueador. Se dispara cuando cambia la ventana en primer plano y, si el paquete no esta
 * en la lista permitida y hay sesion activa, muestra la pantalla de bloqueo.
 * No usa GLOBAL_ACTION_HOME: eso era lo que provocaba el bucle que bloqueaba todo, incluido el
 * lanzador y la propia app.
 */
class BlockerService : AccessibilityService() {

    private var lastRedirect = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg.isBlank()) return
        if (BlockRules.isAllowed(this, pkg)) return

        val state = Store.load(this)
        val status = Schedule.status(state, System.currentTimeMillis())
        if (!status.locked) return

        val now = System.currentTimeMillis()
        if (now - lastRedirect < 800L) return
        if (LockActivity.isShowing) return
        lastRedirect = now

        val intent = Intent(this, LockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("blocked", pkg)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // si Android no deja abrir la actividad, al menos volvemos al inicio
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    override fun onInterrupt() {}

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
