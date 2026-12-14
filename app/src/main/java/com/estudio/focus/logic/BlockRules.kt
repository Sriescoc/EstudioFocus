package com.estudio.focus.logic

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.inputmethod.InputMethodManager

/**
 * Decide que apps quedan siempre permitidas durante el bloqueo.
 * Todo lo que no este aqui se bloquea mientras hay sesion activa.
 */
object BlockRules {

    private const val GEMINI = "com.google.android.apps.bard"
    private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

    /** Apps que nunca se bloquean, por nombre de paquete. */
    val alwaysAllowed: Set<String> = setOf(
        "com.estudio.focus",
        "com.android.systemui",
        "android",
        // Telefono, llamadas y emergencias
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.android.telephony",
        // Reloj, alarmas, cronometro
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

    private var launchers: Set<String>? = null
    private var imes: Set<String>? = null

    private fun launcherPackages(ctx: Context): Set<String> {
        launchers?.let { return it }
        val found = mutableSetOf<String>()
        try {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val list = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            for (ri in list) found.add(ri.activityInfo.packageName)
            val chooser = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MARKET)
            for (ri in pm.queryIntentActivities(chooser, 0)) found.add(ri.activityInfo.packageName)
        } catch (e: Exception) {
            // sin datos: al menos dejamos el lanzador de Motorola
            found.add("com.motorola.launcher3")
            found.add("com.android.launcher3")
        }
        launchers = found
        return found
    }

    private fun imePackages(ctx: Context): Set<String> {
        imes?.let { return it }
        val found = mutableSetOf<String>()
        try {
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            for (imi in imm.enabledInputMethodList) found.add(imi.packageName)
        } catch (e: Exception) {
        }
        imes = found
        return found
    }

    fun isAllowed(ctx: Context, pkg: String): Boolean {
        if (pkg.isBlank()) return true
        if (pkg in alwaysAllowed) return true
        if (pkg in launcherPackages(ctx)) return true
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

    fun mediaPackages(): Set<String> = setOf(
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.google.android.music",
        "com.apple.android.music",
        "com.amazon.mp3",
        "com.soundcloud.android",
        "com.deezer.android.app"
    )
}
