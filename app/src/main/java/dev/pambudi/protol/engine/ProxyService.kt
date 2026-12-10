package dev.pambudi.protol.engine

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.pambudi.protol.core.Core
import dev.pambudi.protol.core.Listener
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.data.CoreStatus
import dev.pambudi.protol.data.Engine
import dev.pambudi.protol.data.Live
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ProxyService : Service() {

    companion object {
        const val PORT = 8888
        const val ACTION_START = "dev.pambudi.protol.action.START"
        const val ACTION_STOP = "dev.pambudi.protol.action.STOP"
        const val ACTION_APPLY = "dev.pambudi.protol.action.APPLY"
        const val ACTION_RESTART = "dev.pambudi.protol.action.RESTART"
        const val ACTION_LOGOUT = "dev.pambudi.protol.action.LOGOUT"

        fun start(context: Context) {
            AppStore.updateSettings { it.copy(wantRunning = true) }
            send(context, ACTION_START)
        }

        fun stop(context: Context) {
            AppStore.updateSettings { it.copy(wantRunning = false) }
            if (AppStore.engine.value.serviceOn) send(context, ACTION_STOP)
        }

        fun apply(context: Context) {
            if (AppStore.engine.value.serviceOn) send(context, ACTION_APPLY)
        }

        fun restart(context: Context) {
            if (AppStore.engine.value.serviceOn) send(context, ACTION_RESTART)
        }

        fun logout(context: Context) {
            if (AppStore.engine.value.serviceOn) {
                send(context, ACTION_LOGOUT)
            } else {
                File(context.noBackupFilesDir, "tailnet").deleteRecursively()
                AppStore.resetAfterLogout()
            }
        }

        private fun send(context: Context, action: String) {
            val intent = Intent(context, ProxyService::class.java).setAction(action)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var pollJob: Job? = null
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    @Volatile private var onWifi = true

    private val listener = object : Listener {
        override fun changed() {
            scope.launch { refresh() }
        }

        override fun request(entry: String?) {
            if (entry == null) return
            AppStore.addEntry(entry)
            Notifier.update(this@ProxyService, AppStore.engine.value, AppStore.stats.value.count)
        }

        override fun active(count: Long, host: String?) {
            AppStore.setLive(Live(count.toInt(), host.orEmpty()))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppStore.init(this)
        Notifier.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_STOP -> shutdown()
            ACTION_LOGOUT -> logout()
            ACTION_APPLY -> scope.launch { applySettings() }
            ACTION_RESTART -> scope.launch { lock.withLock { closeNode() }; openNode() }
            ACTION_START -> scope.launch { openNode() }
            else -> {
                if (AppStore.settings.value.wantRunning && AppStore.settings.value.onboarded) {
                    scope.launch { openNode() }
                } else {
                    shutdown()
                }
            }
        }
        return START_STICKY
    }

    private fun goForeground() {
        val notification = Notifier.build(this, AppStore.engine.value, AppStore.stats.value.count)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(this, Notifier.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifier.ID, notification)
            }
        }
    }

    private suspend fun openNode() = lock.withLock {
        if (Tunnel.node != null) return@withLock
        val settings = AppStore.settings.value
        AppStore.setEngine { Engine(serviceOn = true, starting = true) }
        Notifier.update(this, AppStore.engine.value, AppStore.stats.value.count)
        try {
            val dir = File(noBackupFilesDir, "tailnet")
            val node = Core.start(dir.path, settings.hostname, AppStore.authKey, PORT.toLong(), listener)
            Tunnel.node = node
            acquireLocks()
            watchNetwork()
            applySettings()
            startPolling()
            refresh()
        } catch (e: Exception) {
            AppStore.setEngine { it.copy(starting = false, error = e.message ?: e.toString()) }
            Notifier.update(this, AppStore.engine.value, AppStore.stats.value.count)
        }
    }

    private fun refresh() {
        val node = Tunnel.node ?: return
        val status = runCatching {
            AppStore.json.decodeFromString(CoreStatus.serializer(), node.status())
        }.getOrNull() ?: return
        AppStore.setEngine {
            it.copy(
                serviceOn = true,
                starting = false,
                state = status.state,
                name = status.name,
                ips = status.ips,
                error = status.error,
                route = status.route,
                relay = status.relay,
            )
        }
        if (status.state == "Running" && AppStore.authKey.isNotEmpty()) AppStore.authKey = ""
        Notifier.update(this, AppStore.engine.value, AppStore.stats.value.count)
    }

    private fun applySettings() {
        val node = Tunnel.node ?: return
        val settings = AppStore.settings.value
        runCatching {
            node.setAllowed(settings.allowed.joinToString(","))
            node.setBlockPrivate(settings.blockPrivate)
        }
        applyPause()
    }

    private fun applyPause() {
        val paused = AppStore.settings.value.pauseMobile && !onWifi
        runCatching { Tunnel.node?.setPaused(paused) }
        AppStore.setEngine { it.copy(paused = paused) }
        Notifier.update(this, AppStore.engine.value, AppStore.stats.value.count)
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(15_000)
                refresh()
            }
        }
    }

    private fun watchNetwork() {
        if (callback != null) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                if (wifi != onWifi) {
                    onWifi = wifi
                    applyPause()
                }
            }

            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                val gateway = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress.orEmpty()
                runCatching { Tunnel.node?.networkChanged(lp.interfaceName.orEmpty(), gateway) }
            }

            override fun onLost(network: Network) {
                runCatching { Tunnel.node?.networkChanged("", "") }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }.onSuccess { callback = cb }
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Protol::Proxy")
                ?.apply { setReferenceCounted(false); acquire() }
        }
        if (wifiLock == null) {
            wifiLock = applicationContext.getSystemService(WifiManager::class.java)
                ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Protol::Proxy")
                ?.apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wakeLock = null
        wifiLock = null
    }

    private fun unwatchNetwork() {
        val cb = callback ?: return
        runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
        callback = null
    }

    private fun closeNode() {
        pollJob?.cancel()
        pollJob = null
        unwatchNetwork()
        val node = Tunnel.node
        Tunnel.node = null
        runCatching { node?.close() }
        AppStore.setLive(Live())
    }

    private fun shutdown() {
        scope.launch {
            lock.withLock { closeNode() }
            releaseLocks()
            AppStore.setEngine { Engine() }
            ServiceCompat.stopForeground(this@ProxyService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun logout() {
        scope.launch {
            lock.withLock {
                pollJob?.cancel()
                unwatchNetwork()
                val node = Tunnel.node
                Tunnel.node = null
                runCatching { node?.logout() }
                File(noBackupFilesDir, "tailnet").deleteRecursively()
            }
            releaseLocks()
            AppStore.resetAfterLogout()
            ServiceCompat.stopForeground(this@ProxyService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        unwatchNetwork()
        releaseLocks()
        val node = Tunnel.node
        Tunnel.node = null
        runCatching { node?.close() }
        AppStore.setEngine { Engine() }
        scope.cancel()
        super.onDestroy()
    }
}
