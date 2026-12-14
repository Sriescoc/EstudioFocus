package com.estudio.focus.logic

import android.content.Context
import android.content.Intent
import android.view.inputmethod.InputMethodManager

/**
 * Que se puede abrir durante una sesion de estudio.
 *
 * Modo sesion estricto: solo Gemini y esta app. Todo lo demas se bloquea, incluido el
 * lanzador (la pantalla de inicio), la barra de navegacion, los ajustes y el navegador.
 * Se dejan pasar solo las cosas que no se pueden quitar sin dejar el telefono inservible:
 * llamadas y emergencias, alarmas, teclado y los avisos del sistema.
 */
object BlockRules {

    private const val GEMINI = "com.google.android.apps.bard"
    private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

    /** Lo unico que se puede abrir con la sesion activa. */
    val sessionAllowed: Set<String> = setOf(
        // La propia app (pantalla de estudio y avance)
        "com.estudio.focus",
        // Barra de estado, avisos del sistema y dialogos de Android
        "com.android.systemui",
        "android",
        // Telefono, llamadas y emergencias: nunca se bloquean.
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.android.telephony",
        // Reloj, alarmas y cronometro: nunca se bloquean.
        "com.google.android.deskclock",
        "com.android.deskclock",
        "com.sec.android.app.clockpackage",
        "com.motorola.clock",
        // Gemini
        GEMINI,
        GOOGLE_APP,
        // Dialogos de permisos del sistema
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller"
    )

    private var imes: Set<String>? = null

    private fun imePackages(ctx: Context): Set<String> {
        imes?.let { return it }
        val found = mutableSetOf<String>()
        try {
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            for (imi in imm.enabledInputMethodList) found.add(imi.packageName)
        } catch (e: Exception) {
            // sin lista: se permite igual el teclado de Google y el de AOSP
            found.add("com.google.android.inputmethod.latin")
            found.add("com.android.inputmethod.latin")
        }
        imes = found
        return found
    }

    fun isAllowed(ctx: Context, pkg: String): Boolean {
        if (pkg.isBlank()) return true
        if (pkg in sessionAllowed) return true
        if (pkg in imePackages(ctx)) return true
        return false
    }

    /** Ajustes queda bloqueado durante la sesion: es la via para apagar el servicio de accesibilidad. */
    fun isSettings(pkg: String): Boolean =
        pkg == "com.android.settings" || pkg.startsWith("com.android.settings.") || pkg == "com.android.settings.intelligence"

    fun geminiPackage(ctx: Context): String? {
        val pm = ctx.packageManager
        for (p in listOf(GEMINI, GOOGLE_APP)) {
            if (pm.getLaunchIntentForPackage(p) != null) return p
        }
        return null
    }

    /** Nombre visible de una app bloqueada, para decir en pantalla que se bloqueo. */
    fun label(ctx: Context, pkg: String): String? {
        return try {
            val pm = ctx.packageManager
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            null
        }
    }

    fun isLauncher(ctx: Context, pkg: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val list = ctx.packageManager.queryIntentActivities(intent, 0)
            list.any { it.activityInfo.packageName == pkg }
        } catch (e: Exception) {
            false
        }
    }
}
