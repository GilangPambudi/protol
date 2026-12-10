package dev.pambudi.protol.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.pambudi.protol.MainActivity
import dev.pambudi.protol.R
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.data.Engine
import dev.pambudi.protol.util.Locales

object Notifier {
    const val CHANNEL = "proxy"
    const val ID = 1

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val local = Locales.forNotifications(context, AppStore.languageOf(context))
        val channel = NotificationChannel(CHANNEL, local.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    fun build(context: Context, engine: Engine, today: Int): Notification {
        val local = Locales.forNotifications(context, AppStore.settings.value.language)
        val text = when {
            engine.paused -> local.getString(R.string.notif_paused)
            engine.running -> local.getString(R.string.notif_running, today)
            engine.error.isNotBlank() -> local.getString(R.string.join_failed, engine.error)
            else -> local.getString(R.string.notif_starting)
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            context, 1,
            Intent(context, ProxyService::class.java).setAction(ProxyService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (engine.ipv4.isNotBlank()) "Protol · ${engine.ipv4}:${ProxyService.PORT}" else "Protol"
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .addAction(0, local.getString(R.string.stop), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun update(context: Context, engine: Engine, today: Int) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.notify(ID, build(context, engine, today)) }
    }
}
