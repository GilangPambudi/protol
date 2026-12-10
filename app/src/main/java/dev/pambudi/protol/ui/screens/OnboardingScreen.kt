@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.pambudi.protol.ui.screens

import android.Manifest
import android.content.ClipboardManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pambudi.protol.R
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.data.Peer
import dev.pambudi.protol.engine.ProxyService
import dev.pambudi.protol.engine.Tunnel
import dev.pambudi.protol.ui.SettingRow
import dev.pambudi.protol.ui.ShapeBadge
import dev.pambudi.protol.ui.StatusPill
import dev.pambudi.protol.ui.Tone
import dev.pambudi.protol.ui.hasNotificationPermission
import dev.pambudi.protol.ui.isIgnoringBattery
import dev.pambudi.protol.ui.requestBatteryExemption
import dev.pambudi.protol.ui.segmentShape
import dev.pambudi.protol.ui.theme.LocalStatusColors
import kotlinx.coroutines.delay

@Composable
fun OnboardingScreen() {
    val context = LocalContext.current
    val engine by AppStore.engine.collectAsStateWithLifecycle()
    val settings by AppStore.settings.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(if (AppStore.engine.value.running) 3 else 0) }
    var key by rememberSaveable { mutableStateOf("") }
    var host by rememberSaveable { mutableStateOf(settings.hostname) }
    var joining by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(settings.allowed.toSet()) }
    var peers by remember { mutableStateOf<List<Peer>>(emptyList()) }
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    LaunchedEffect(joining, engine.running, engine.error) {
        if (joining && engine.running) {
            joining = false
            step = 3
        } else if (joining && engine.error.isNotBlank() && !engine.starting) {
            joining = false
        }
    }
    LaunchedEffect(step) {
        while (step == 3) {
            peers = Tunnel.peers()
            delay(3000)
        }
    }

    val cleanHost = host.trim().lowercase().replace(Regex("[^a-z0-9-]"), "-").trim('-')
    val canNext = when (step) {
        1 -> key.isNotBlank() && cleanHost.isNotEmpty()
        else -> true
    }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { i ->
                val width by animateDpAsState(if (i == step) 24.dp else 8.dp, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "dot")
                Box(
                    Modifier
                        .size(width = width, height = 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it / 4 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * dir } + fadeOut())
            },
            modifier = Modifier.weight(1f),
            label = "step",
        ) { s ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 40.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (s) {
                    0 -> Welcome()
                    1 -> Join(key, { key = it }, host, { host = it }, context)
                    2 -> Keep(resumeTick, onNotif = {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }, onBattery = { requestBatteryExemption(context) }, error = engine.error.takeIf { !engine.running && !joining && engine.serviceOn })
                    else -> Nodes(mergePeers(peers, settings.allowed), selected) { name ->
                        selected = if (name in selected) selected - name else selected + name
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step in 1..2 && !joining) {
                FilledTonalButton(
                    onClick = { step -= 1 },
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.back)) }
            }
            Button(
                onClick = {
                    when (step) {
                        0, 1 -> step += 1
                        2 -> {
                            AppStore.authKey = key.trim()
                            AppStore.updateSettings { it.copy(hostname = cleanHost) }
                            joining = true
                            if (AppStore.engine.value.serviceOn) ProxyService.restart(context) else ProxyService.start(context)
                        }
                        else -> {
                            val names = mergePeers(peers, settings.allowed).map { it.name }.filter { it in selected }
                            AppStore.updateSettings { it.copy(allowed = names, onboarded = true) }
                            ProxyService.apply(context)
                        }
                    }
                },
                enabled = canNext && !joining,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                if (joining) {
                    LoadingIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    stringResource(
                        when {
                            joining -> R.string.joining
                            step == 0 -> R.string.get_started
                            step == 1 -> R.string.next
                            step == 2 -> R.string.join
                            else -> R.string.finish
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun Title(text: String, body: String) {
    Text(text, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Welcome() {
    ShapeBadge(120.dp, MaterialTheme.colorScheme.primaryContainer) {
        Icon(Icons.Outlined.Router, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(52.dp))
    }
    Title(stringResource(R.string.ob_welcome_title), stringResource(R.string.ob_welcome_body))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingRow(Icons.Filled.Smartphone, stringResource(R.string.ob_f1), segmentShape(0, 3), tint = MaterialTheme.colorScheme.primary)
        SettingRow(Icons.Filled.Numbers, stringResource(R.string.ob_f2), segmentShape(1, 3), tint = MaterialTheme.colorScheme.primary)
        SettingRow(Icons.Filled.VerifiedUser, stringResource(R.string.ob_f3), segmentShape(2, 3), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Join(key: String, onKey: (String) -> Unit, host: String, onHost: (String) -> Unit, context: android.content.Context) {
    Title(stringResource(R.string.ob_join_title), stringResource(R.string.ob_join_body))
    OutlinedTextField(
        value = key,
        onValueChange = onKey,
        label = { Text(stringResource(R.string.auth_key)) },
        placeholder = { Text("tskey-auth-…") },
        leadingIcon = { Icon(Icons.Filled.Key, null) },
        trailingIcon = {
            FilledTonalButton(
                onClick = {
                    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (text.isNotBlank()) onKey(text.trim())
                },
                modifier = Modifier.padding(end = 8.dp),
            ) { Text(stringResource(R.string.paste)) }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = host,
        onValueChange = onHost,
        label = { Text(stringResource(R.string.device_name)) },
        supportingText = { Text(stringResource(R.string.device_help)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Keep(tick: Int, onNotif: () -> Unit, onBattery: () -> Unit, error: String?) {
    val context = LocalContext.current
    val notif = remember(tick) { hasNotificationPermission(context) }
    val battery = remember(tick) { isIgnoringBattery(context) }
    val status = LocalStatusColors.current
    Title(stringResource(R.string.ob_keep_title), stringResource(R.string.ob_keep_body))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingRow(Icons.Filled.Notifications, stringResource(R.string.notif_title), segmentShape(0, 2), subtitle = stringResource(R.string.notif_body)) {
            if (notif) StatusPill(stringResource(R.string.allowed), Tone.GOOD, Icons.Filled.CheckCircle)
            else Button(onClick = onNotif) { Text(stringResource(R.string.allow)) }
        }
        SettingRow(Icons.Filled.BatteryChargingFull, stringResource(R.string.battery_title), segmentShape(1, 2), subtitle = stringResource(R.string.battery_body)) {
            if (battery) StatusPill(stringResource(R.string.allowed), Tone.GOOD, Icons.Filled.CheckCircle)
            else Button(onClick = onBattery) { Text(stringResource(R.string.allow)) }
        }
    }
    Surface(color = status.warnContainer, contentColor = status.onWarnContainer, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Info, null, Modifier.size(20.dp))
            Text(stringResource(R.string.samsung_tip), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (!error.isNullOrBlank()) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.Warning, null, Modifier.size(20.dp))
                Text(stringResource(R.string.join_failed, error), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Nodes(peers: List<Peer>, selected: Set<String>, onToggle: (String) -> Unit) {
    Title(stringResource(R.string.ob_nodes_title), stringResource(R.string.ob_nodes_body))
    if (peers.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ContainedLoadingIndicator(Modifier.size(48.dp))
            Text(stringResource(R.string.ob_nodes_empty), style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        NodePicker(peers, selected, onToggle)
    }
}
