package dev.pambudi.protol.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dev.pambudi.protol.data.AppStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        AppStore.init(context)
        val s = AppStore.settings.value
        if (!s.onboarded || !s.wantRunning) return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && !s.bootStart) return
        val start = Intent(context, ProxyService::class.java).setAction(ProxyService.ACTION_START)
        runCatching { ContextCompat.startForegroundService(context, start) }
    }
}
