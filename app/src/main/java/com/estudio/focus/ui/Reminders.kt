package com.estudio.focus.ui

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.estudio.focus.R
import com.estudio.focus.data.Store
import com.estudio.focus.logic.Pace
import com.estudio.focus.logic.PaceCalculator
import com.estudio.focus.logic.Schedule
import com.estudio.focus.logic.StudyCalendar
import java.util.Calendar

/**
 * Recordatorios de estudio (punto S4 del documento de P2).
 *
 * Dos avisos, los dos apagados por defecto:
 *   - [BLOCK_START]: al empezar cada bloque de estudio del dia.
 *   - [DAY_CLOSE]: al final del dia, y solo si todavia le falta marcar algo.
 *
 * Los horarios no son inventados: salen de [Schedule.dayPlan], que es el mismo horario que usa
 * la app para bloquear. El permiso de avisos se pide al encender el interruptor, nunca al abrir
 * la app; si se niega, el interruptor queda apagado y Ajustes muestra una linea que lo dice.
 *
 * Estado propio en SharedPreferences (estudio_focus_reminders): no toca Store ni AppState.
 * No usa alarmas exactas cuando el telefono no las permite: en ese caso cae a una alarma normal.
 */
object Reminders {

    const val BLOCK_START = "block_start"
    const val DAY_CLOSE = "day_close"

    private const val PREFS = "estudio_focus_reminders"
    private const val CANAL = "recordatorios_estudio"
    private const val ACCION = "com.estudio.focus.REMINDER"
    private const val REQ_PERMISO = 4121
    private const val ESPERA_MAXIMA_MS = 120_000L

    fun isOn(ctx: Context, kind: String): Boolean = prefs(ctx).getBoolean(kind, false)

    private fun prefs(ctx: Context) = ctx.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun put(ctx: Context, kind: String, on: Boolean) {
        prefs(ctx).edit().putBoolean(kind, on).apply()
    }

    /**
     * Enciende o apaga un recordatorio.
     * Al encender sin permiso, lo pide ahora y resuelve [onResult] cuando la persona contesta.
     */
    fun setOn(activity: Activity, kind: String, on: Boolean, onResult: (Boolean) -> Unit) {
        if (!on) {
            put(activity, kind, false)
            cancelar(activity, kind)
            onResult(false)
            return
        }
        if (hasPermission(activity) || Build.VERSION.SDK_INT < 33) {
            enable(activity, kind)
            onResult(true)
            return
        }
        activity.requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_PERMISO
        )
        awaitPermission(activity) { granted ->
            if (granted) {
                enable(activity, kind)
                onResult(true)
            } else {
                put(activity, kind, false)
                cancelar(activity, kind)
                onResult(false)
            }
        }
    }

    private fun enable(ctx: Context, kind: String) {
        put(ctx, kind, true)
        ensureChannel(ctx)
        sync(ctx)
    }

    /** Vuelve a dejar armado el proximo aviso de cada recordatorio encendido. */
    fun sync(ctx: Context) {
        val examMillis = try {
            Store.load(ctx).examMillis
        } catch (e: Exception) {
            System.currentTimeMillis()
        }
        for (kind in arrayOf(BLOCK_START, DAY_CLOSE)) {
            if (!isOn(ctx, kind)) {
                cancelar(ctx, kind)
                continue
            }
            val at = proximo(kind, System.currentTimeMillis(), examMillis)
            if (at == null) cancelar(ctx, kind) else programar(ctx, kind, at)
        }
    }

    /** Cancela los dos avisos. Se usa al apagar los interruptores y al reiniciar el plan. */
    fun cancelAll(ctx: Context) {
        cancelar(ctx, BLOCK_START)
        cancelar(ctx, DAY_CLOSE)
    }

    // ---------------------------------------------------------------- avisos

    /** Publica el aviso del tipo pedido. Si no hay nada que avisar, no publica nada. */
    fun notificar(ctx: Context, kind: String) {
        if (!hasPermission(ctx)) return
        ensureChannel(ctx)
        val state = Store.load(ctx)
        val pace = PaceCalculator.compute(state)
        val hoy = state.marksToday()
        val titulo: String
        val texto: String
        if (kind == BLOCK_START) {
            titulo = "Empieza el bloque de estudio"
            texto = if (pace.todayTarget > 0) {
                "Hoy te tocan ${Pace.items(pace.todayTarget)}. Marca cada clase al terminarla."
            } else {
                "Marca cada clase al terminarla."
            }
        } else {
            if (hoy >= pace.todayTarget) return
            val falta = (pace.todayTarget - hoy).coerceAtLeast(0)
            titulo = "Te falta marcar lo de hoy"
            texto = "Llevas $hoy de ${pace.todayTarget}. Te faltan ${Pace.items(falta)}."
        }
        val tap = tapIntent(ctx, kind)
        val n = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setColor(Theme.Color.accent)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(code(kind), n)
    }

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CANAL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CANAL, "Recordatorios de estudio", NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
    }

    // ---------------------------------------------------------------- horarios

    /**
     * El proximo aviso de ese tipo, mirando hasta ocho dias adelante.
     * Los dias sin estudio (domingo, feriados y el dia del examen) se saltan.
     */
    private fun proximo(kind: String, now: Long, examMillis: Long): Long? {
        for (i in 0..7) {
            val dia = medianoche(now, i)
            if (!StudyCalendar.isStudyDay(dia)) continue
            if (StudyCalendar.isExamDay(dia, examMillis)) continue
            for (t in horas(kind, dia)) {
                if (t > now + 30_000L) return t
            }
        }
        return null
    }

    /** Las horas del dia que le tocan a cada recordatorio, sacadas del horario de la app. */
    private fun horas(kind: String, dia: Long): List<Long> {
        val estudio = Schedule.dayPlan(dia).filter { it.estudio }
        if (estudio.isEmpty()) return emptyList()
        return if (kind == BLOCK_START) {
            estudio.map { enMinuto(dia, it.startMinute) }
        } else {
            listOf(enMinuto(dia, estudio[estudio.size - 1].endMinute + 30))
        }
    }

    private fun medianoche(now: Long, diasDespues: Int): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        c.add(Calendar.DAY_OF_YEAR, diasDespues)
        return c.timeInMillis
    }

    private fun enMinuto(dia: Long, minutoDelDia: Int): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = dia
        c.set(Calendar.HOUR_OF_DAY, minutoDelDia / 60)
        c.set(Calendar.MINUTE, minutoDelDia % 60)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    // ---------------------------------------------------------------- alarmas

    private fun code(kind: String): Int = if (kind == BLOCK_START) 41 else 42

    private fun alarmIntent(ctx: Context, kind: String): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java)
            .setAction(ACCION)
            .putExtra("kind", kind)
        return PendingIntent.getBroadcast(
            ctx, code(kind), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun tapIntent(ctx: Context, kind: String): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            ctx, 900 + code(kind), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun programar(ctx: Context, kind: String, at: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmIntent(ctx, kind)
        try {
            val exactas = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (exactas) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelar(ctx: Context, kind: String) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(alarmIntent(ctx, kind))
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------------- permiso

    private fun hasPermission(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /**
     * Espera la respuesta del permiso. Se resuelve por tres vias, la que llegue primero:
     * el permiso concedido, la actividad que vuelve a primer plano, o el aviso de que ya se
     * pidio antes y no se concedio (shouldShowRequestPermissionRationale).
     */
    private fun awaitPermission(activity: Activity, onResult: (Boolean) -> Unit) {
        val app = activity.application
        val handler = Handler(Looper.getMainLooper())
        var resuelto = false
        var vioPausa = false
        var registrado: Application.ActivityLifecycleCallbacks? = null

        fun terminar(granted: Boolean) {
            if (resuelto) return
            resuelto = true
            handler.removeCallbacksAndMessages(null)
            try {
                registrado?.let { app.unregisterActivityLifecycleCallbacks(it) }
            } catch (e: Exception) {
            }
            onResult(granted)
        }

        val callback = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: android.os.Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {
                if (a === activity) vioPausa = true
            }

            override fun onActivityResumed(a: Activity) {
                if (a === activity && vioPausa) terminar(hasPermission(activity))
            }

            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: Activity) {
                if (a === activity) terminar(false)
            }
        }
        registrado = callback
        app.registerActivityLifecycleCallbacks(callback)

        val inicio = System.currentTimeMillis()
        val mirar = object : Runnable {
            override fun run() {
                if (resuelto) return
                if (hasPermission(activity)) {
                    terminar(true)
                    return
                }
                val rationale = try {
                    activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                } catch (e: Exception) {
                    false
                }
                if (rationale) {
                    terminar(false)
                    return
                }
                val paso = System.currentTimeMillis() - inicio
                // Sin pausa no hubo dialogo: el sistema contesto solo porque ya estaba negado.
                if (!vioPausa && paso > 2500L) {
                    terminar(false)
                    return
                }
                if (activity.isFinishing || paso > ESPERA_MAXIMA_MS) {
                    terminar(false)
                    return
                }
                handler.postDelayed(this, 300L)
            }
        }
        handler.postDelayed(mirar, 300L)
    }
}

/** Recibe el aviso, lo publica y deja armado el siguiente. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context?.applicationContext ?: return
        val kind = intent?.getStringExtra("kind") ?: return
        if (!Reminders.isOn(ctx, kind)) return
        Reminders.notificar(ctx, kind)
        Reminders.sync(ctx)
    }
}

/** Despues de un reinicio o de una actualizacion, las alarmas se vuelven a armar. */
class ReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context?.applicationContext ?: return
        Reminders.sync(ctx)
    }
}
