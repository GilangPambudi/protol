@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.pambudi.protol.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pambudi.protol.R
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.engine.ProxyService
import dev.pambudi.protol.engine.Tunnel
import dev.pambudi.protol.ui.LocalNavBarSpace
import dev.pambudi.protol.ui.LocalSnack
import dev.pambudi.protol.ui.ScreenHeader
import dev.pambudi.protol.ui.StatusPill
import dev.pambudi.protol.ui.TabInsets
import dev.pambudi.protol.ui.Tone
import dev.pambudi.protol.ui.formatBytes
import dev.pambudi.protol.ui.formatClock
import dev.pambudi.protol.ui.hasNotificationPermission
import dev.pambudi.protol.ui.isIgnoringBattery
import dev.pambudi.protol.ui.openNotificationSettings
import dev.pambudi.protol.ui.requestBatteryExemption
import dev.pambudi.protol.ui.theme.LocalStatusColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private data class Warning(val icon: ImageVector, val text: Int, val fix: () -> Unit)

@Composable
fun StatusScreen(onOpenLog: () -> Unit) {
    val context = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val engine by AppStore.engine.collectAsStateWithLifecycle()
    val stats by AppStore.stats.collectAsStateWithLifecycle()
    val live by AppStore.live.collectAsStateWithLifecycle()
    val settings by AppStore.settings.collectAsStateWithLifecycle()
    var testing by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }

    val testOk = stringResource(R.string.snack_test_ok, "%s")
    val testFail = stringResource(R.string.snack_test_fail, "%s")
    val copied = stringResource(R.string.snack_copied, "%s")
    val started = stringResource(R.string.snack_started)
    val stopped = stringResource(R.string.snack_stopped)
    val fixed = stringResource(R.string.snack_fixed)

    Scaffold(contentWindowInsets = TabInsets) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val locale = Locale.getDefault()
            ScreenHeader(
                title = stringResource(R.string.app_name),
                subtitle = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)),
            )

            HeroCard(
                on = engine.serviceOn,
                running = engine.running,
                starting = engine.serviceOn && !engine.running,
                paused = engine.paused,
                count = stats.count,
                route = engine.route,
                relay = engine.relay,
                ip = engine.ipv4,
                error = engine.error,
            )

            AnimatedVisibility(live.count > 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                LiveCard(live.host, live.count)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        if (engine.serviceOn) {
                            ProxyService.stop(context)
                            snack?.show(stopped)
                        } else {
                            ProxyService.start(context)
                            snack?.show(started)
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    Icon(if (engine.serviceOn) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (engine.serviceOn) R.string.stop else R.string.start))
                }
                FilledTonalButton(
                    onClick = {
                        testing = true
                        scope.launch {
                            val result = Tunnel.selfTest()
                            testing = false
                            result.onSuccess { snack?.show(testOk.replace("%s", it)) }
                                .onFailure { snack?.show(testFail.replace("%s", it.message ?: it.toString())) }
                        }
                    },
                    enabled = engine.running && !testing,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    if (testing) {
                        LoadingIndicator(Modifier.size(20.dp))
                    } else {
                        Icon(Icons.Filled.Bolt, null, Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (testing) R.string.testing else R.string.test_proxy))
                }
            }

            TodayCard(
                count = stats.count,
                bytes = stats.bytes,
                totalBytes = stats.totalBytes ?: 0L,
                lastAt = stats.lastAt,
                ip = engine.ipv4,
                route = engine.route,
                running = engine.running,
                paused = engine.paused,
                onCopy = { ip ->
                    copy(context, ip)
                    snack?.show(copied.replace("%s", ip))
                },
                onOpenLog = onOpenLog,
            )

            val warnings = buildList {
                resumeTick
                if (!isIgnoringBattery(context)) add(Warning(Icons.Filled.BatteryAlert, R.string.warn_battery) { requestBatteryExemption(context) })
                if (!hasNotificationPermission(context)) add(Warning(Icons.Filled.NotificationsOff, R.string.warn_notif) { openNotificationSettings(context) })
                if (!settings.bootStart) add(Warning(Icons.Filled.RestartAlt, R.string.warn_boot) {
                    AppStore.updateSettings { it.copy(bootStart = true) }
                    snack?.show(fixed)
                })
            }
            warnings.forEach { WarningCard(it) }

            Spacer(Modifier.size(8.dp + LocalNavBarSpace.current))
        }
    }
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Protol", text))
}

@Composable
private fun HeroCard(
    on: Boolean,
    running: Boolean,
    starting: Boolean,
    paused: Boolean,
    count: Int,
    route: String,
    relay: String,
    ip: String,
    error: String,
) {
    val status = LocalStatusColors.current
    val c = MaterialTheme.colorScheme
    val (bgTarget, fgTarget) = when {
        error.isNotBlank() && !running -> c.errorContainer to c.onErrorContainer
        paused -> status.warnContainer to status.onWarnContainer
        running -> status.goodContainer to status.onGoodContainer
        else -> c.primaryContainer to c.onPrimaryContainer
    }
    val bg by animateColorAsState(bgTarget, label = "hero_bg")
    val fg by animateColorAsState(fgTarget, label = "hero_fg")
    val spin = rememberInfiniteTransition(label = "spin")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart), label = "angle")

    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                when {
                    starting -> ContainedLoadingIndicator(Modifier.size(72.dp))
                    running -> CircularWavyProgressIndicator(
                        progress = { 0.7f },
                        modifier = Modifier.size(112.dp).graphicsLayer { rotationZ = angle },
                        color = fg,
                        trackColor = fg.copy(alpha = 0.16f),
                    )
                    else -> CircularWavyProgressIndicator(
                        progress = { 0f },
                        modifier = Modifier.size(112.dp),
                        color = fg,
                        trackColor = fg.copy(alpha = 0.16f),
                    )
                }
                if (running) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$count", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.requests), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                } else if (!starting) {
                    Icon(Icons.Filled.PowerSettingsNew, null, Modifier.size(36.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.hero_label), style = MaterialTheme.typography.labelLarge)
                val title = when {
                    paused && running -> R.string.paused_title
                    running -> R.string.running
                    starting -> R.string.starting
                    else -> R.string.stopped
                }
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                val note = when {
                    error.isNotBlank() && !running -> stringResource(R.string.join_failed, error)
                    !on -> stringResource(R.string.hero_note_stopped)
                    paused -> stringResource(R.string.hero_note_paused)
                    route == "direct" -> stringResource(R.string.hero_note_direct)
                    route == "relay" -> stringResource(R.string.hero_note_relay, relay)
                    running -> stringResource(R.string.hero_note_waiting)
                    else -> stringResource(R.string.join_waiting)
                }
                Text(note, style = MaterialTheme.typography.bodyMedium)
                if (ip.isNotBlank()) {
                    Text("$ip:${ProxyService.PORT}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun LiveCard(host: String, count: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ContainedLoadingIndicator(Modifier.size(48.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.live_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.live_more, host, count),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TodayCard(
    count: Int,
    bytes: Long,
    totalBytes: Long,
    lastAt: Long,
    ip: String,
    route: String,
    running: Boolean,
    paused: Boolean,
    onCopy: (String) -> Unit,
    onOpenLog: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.today), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                when {
                    !running -> StatusPill(stringResource(R.string.off), Tone.NEUTRAL, Icons.Filled.PowerSettingsNew)
                    paused -> StatusPill(stringResource(R.string.paused_title), Tone.WARN, Icons.Filled.SignalCellularAlt)
                    route == "direct" -> StatusPill(stringResource(R.string.route_direct), Tone.GOOD, Icons.Filled.Wifi)
                    route == "relay" -> StatusPill(stringResource(R.string.route_relay), Tone.WARN, Icons.Filled.Wifi)
                    else -> StatusPill(stringResource(R.string.route_none), Tone.NEUTRAL, Icons.Filled.Wifi)
                }
            }
            InfoRow(stringResource(R.string.requests_today), "$count")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(stringResource(R.string.data_served), formatBytes(bytes))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(stringResource(R.string.data_served_total), formatBytes(totalBytes))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoRow(
                stringResource(R.string.last_request),
                if (lastAt > 0) stringResource(R.string.today_at, formatClock(lastAt)) else stringResource(R.string.never),
            )
            if (ip.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tailnet_ip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Row(
                        Modifier.clickable { onCopy(ip) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(ip, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                        Icon(Icons.Filled.ContentCopy, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            TextButton(onClick = onOpenLog, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.open_log))
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WarningCard(w: Warning) {
    val status = LocalStatusColors.current
    Surface(color = status.warnContainer, contentColor = status.onWarnContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(w.icon, null)
            Text(stringResource(w.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Button(
                onClick = w.fix,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = status.onWarnContainer,
                    contentColor = status.warnContainer,
                ),
            ) { Text(stringResource(R.string.fix)) }
        }
    }
}
