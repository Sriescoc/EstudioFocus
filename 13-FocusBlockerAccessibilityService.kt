package com.estudio.focus.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import com.estudio.focus.MainActivity
import com.estudio.focus.data.StudyRepository
import com.estudio.focus.logic.ScheduleManager
import com.estudio.focus.logic.WindowMode

class FocusBlockerAccessibilityService : AccessibilityService() {

    private var lastRedirectMillis = 0L

    private val allowedPackages = setOf(
        "com.estudio.focus",
        "com.android.systemui",
        "com.android.incallui",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.samsung.android.incallui",
        "com.samsung.android.dialer",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.google.android.deskclock",
        "com.android.deskclock",
        "com.sec.android.app.clockpackage",
        "com.android.phone"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in allowedPackages) return

        val repo = StudyRepository(this)
        val state = repo.loadState()
        val status = ScheduleManager.getStatus(
            nowMillis = System.currentTimeMillis(),
            lockEnabled = state.lockEnabled,
            testLockUntilMillis = state.testLockUntilMillis
        )

        if (status.mode == WindowMode.FOCUS_LOCKED) {
            val now = System.currentTimeMillis()
            if (now - lastRedirectMillis > 700L) {
                lastRedirectMillis = now
                performGlobalAction(GLOBAL_ACTION_HOME)
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra("BLOCKED_APP_ATTEMPT", pkg)
                }
                startActivity(intent)
            }
        }
    }

    override fun onInterrupt() {
        // Required override
    }

    companion object {
        fun isServiceEnabled(context: Context): Boolean {
            val expectedComponent = "${context.packageName}/${FocusBlockerAccessibilityService::class.java.canonicalName}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expectedComponent, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }
    }
}
