package com.goalfromme.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.goalfromme.R
import com.goalfromme.i18n.I18n
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Qué avisos eligió el jugador. Los dos vienen apagados: hay que activarlos en Ajustes. */
object NotifyPrefs {
    private const val PREFS = "settings"

    var daily by mutableStateOf(false)
        private set
    var missions by mutableStateOf(false)
        private set

    private fun key(k: Kind) = "notify_${k.tag}"

    fun init(context: Context) {
        daily = isOn(context, Kind.DAILY)
        missions = isOn(context, Kind.MISSIONS)
    }

    /** Se lee directo de las preferencias porque el aviso programado puede correr sin que la app se haya abierto. */
    fun isOn(context: Context, k: Kind): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key(k), false)

    fun isOn(k: Kind) = if (k == Kind.DAILY) daily else missions

    fun set(context: Context, k: Kind, on: Boolean) {
        if (k == Kind.DAILY) daily = on else missions = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key(k), on).apply()
    }
}

object Notifier {
    private const val PREFS = "reminders"

    /** El juego está en pantalla: no se avisa de algo que el jugador está viendo. */
    @Volatile var foreground = false

    fun needsPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Falso si el jugador bloqueó las notificaciones del juego desde los ajustes del teléfono. */
    fun canPost(context: Context): Boolean =
        !needsPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(Kind.DAILY.channel, I18n.tr("Recompensa diaria"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = I18n.tr("Te avisa cuando tienes dólares para cobrar.")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(Kind.MISSIONS.channel, I18n.tr("Misiones"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = I18n.tr("Te avisa de las misiones del día.")
            },
        )
    }

    // ------------------------------------------------------------ programación

    /**
     * Deja programados (o cancela) los avisos según lo que el jugador activó. Se llama cada vez que se cierra el juego y al
     * cambiar los interruptores. [snap] es null si no hay ninguna partida guardada: entonces no hay nada que avisar.
     */
    fun sync(context: Context, snap: Snapshot?) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (snap != null) {
            prefs.edit()
                .putInt("day", snap.day)
                .putBoolean("dailyPending", snap.dailyPending)
                .putInt("missionsOpen", snap.missionsOpen)
                .apply()
        }
        val now = ZonedDateTime.now()
        for (k in Kind.entries) {
            if (snap == null || !NotifyPrefs.isOn(app, k)) {
                WorkManager.getInstance(app).cancelUniqueWork(workName(k))
                continue
            }
            val pending = if (k == Kind.DAILY) snap.dailyPending else snap.missionsOpen > 0
            schedule(app, k, Reminders.nextTrigger(k, now, pending))
        }
    }

    private fun workName(k: Kind) = "reminder_${k.tag}"

    internal fun schedule(context: Context, k: Kind, at: ZonedDateTime) {
        val delay = Duration.between(ZonedDateTime.now(), at).toMillis().coerceAtLeast(60_000L)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putString("kind", k.tag).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(k), ExistingWorkPolicy.REPLACE, request)
    }

    // ------------------------------------------------------------ cuando llega la hora

    /**
     * Se abrió el juego: los avisos que quedaron en la barra de notificaciones se borran. Ya no hacen falta (el jugador
     * está adentro y ve el premio o las misiones) y antes se quedaban ahí hasta tocarlos, incluso en pleno partido.
     */
    fun clearPosted(context: Context) {
        val nm = NotificationManagerCompat.from(context.applicationContext)
        for (k in Kind.entries) runCatching { nm.cancel(k.notificationId) }
    }

    /** Se abrió el juego: el contador de avisos sin respuesta vuelve a cero. */
    fun resetIgnored(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("ignored", 0).apply()
    }

    /** Lo que hace el aviso programado cuando llega su hora. */
    internal fun fire(context: Context, k: Kind) {
        val app = context.applicationContext
        if (!NotifyPrefs.isOn(app, k) || foreground) return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay().toInt()
        val snap = if (prefs.contains("day")) {
            Snapshot(prefs.getInt("day", -1), prefs.getBoolean("dailyPending", true), prefs.getInt("missionsOpen", 3))
        } else null
        val msg = Reminders.message(k, snap, today)
        var ignored = prefs.getInt("ignored", 0)
        if (msg != null && canPost(app)) {
            ensureLanguage(app)
            ensureChannels(app)
            post(app, k, I18n.tr(msg.first), I18n.tr(msg.second))
            ignored++
            prefs.edit().putInt("ignored", ignored).apply()
        }
        // Si el jugador no abre el juego tras varios avisos, se deja de insistir hasta que vuelva.
        if (ignored < Reminders.MAX_IGNORED) schedule(app, k, Reminders.nextTrigger(k, ZonedDateTime.now(), pending = false))
    }

    /** El aviso puede salir sin que la app esté abierta: hay que cargar el idioma elegido. */
    private fun ensureLanguage(context: Context) {
        val saved = I18n.savedLang(context)
        if (I18n.lang != saved) I18n.apply(saved, I18n.load(context, saved) { })
    }

    private fun post(context: Context, k: Kind, title: String, text: String) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val tap = PendingIntent.getActivity(context, k.notificationId, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, k.channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        // Sin el permiso (Android 13 o más nuevo) el aviso no sale: se comprueba acá mismo, donde se envía.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { NotificationManagerCompat.from(context).notify(k.notificationId, n) }
    }
}
