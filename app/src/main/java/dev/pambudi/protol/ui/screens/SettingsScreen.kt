@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.pambudi.protol.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pambudi.protol.BuildConfig
import dev.pambudi.protol.R
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.data.MainTab
import dev.pambudi.protol.data.NavStyle
import dev.pambudi.protol.data.Palette
import dev.pambudi.protol.data.Peer
import dev.pambudi.protol.data.Settings
import dev.pambudi.protol.data.ThemeMode
import dev.pambudi.protol.engine.ProxyService
import dev.pambudi.protol.engine.Tunnel
import dev.pambudi.protol.ui.LocalNavBarSpace
import dev.pambudi.protol.ui.LocalSnack
import dev.pambudi.protol.ui.ScreenHeader
import dev.pambudi.protol.ui.SectionTitle
import dev.pambudi.protol.ui.SettingRow
import dev.pambudi.protol.ui.StatusPill
import dev.pambudi.protol.ui.SwitchRow
import dev.pambudi.protol.ui.TabInsets
import dev.pambudi.protol.ui.Tone
import dev.pambudi.protol.ui.isIgnoringBattery
import dev.pambudi.protol.ui.requestBatteryExemption
import dev.pambudi.protol.ui.segmentShape
import dev.pambudi.protol.ui.spec
import dev.pambudi.protol.ui.theme.wallpaperColorsAvailable
import kotlinx.coroutines.delay

private enum class Sheet { NODES, NAV, ORDER, PALETTE, LANG }
private enum class Dialog { HOST, LOGOUT }

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val snack = LocalSnack.current
    val settings by AppStore.settings.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    val saved = stringResource(R.string.snack_saved)

    fun change(apply: Boolean = false, block: (Settings) -> Settings) {
        AppStore.updateSettings(block)
        if (apply) ProxyService.apply(context)
    }

    Scaffold(contentWindowInsets = TabInsets) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ScreenHeader(stringResource(R.string.settings_title))

            SectionTitle(stringResource(R.string.sec_tailnet))
            SettingRow(Icons.Filled.Smartphone, stringResource(R.string.device_name), segmentShape(0, 3), subtitle = settings.hostname, mono = true, onClick = { dialog = Dialog.HOST })
            SettingRow(
                Icons.Filled.VerifiedUser,
                stringResource(R.string.allowed_nodes),
                segmentShape(1, 3),
                subtitle = settings.allowed.joinToString(", ").ifBlank { stringResource(R.string.none) },
                onClick = { sheet = Sheet.NODES },
            )
            SettingRow(
                Icons.AutoMirrored.Filled.Logout,
                stringResource(R.string.logout),
                segmentShape(2, 3),
                tint = MaterialTheme.colorScheme.error,
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { dialog = Dialog.LOGOUT },
            )

            SectionTitle(stringResource(R.string.sec_proxy))
            SettingRow(Icons.Filled.Numbers, stringResource(R.string.port), segmentShape(0, 3), subtitle = stringResource(R.string.port_sub)) {
                Text("${ProxyService.PORT}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
            }
            SwitchRow(Icons.Filled.Block, stringResource(R.string.block_private), stringResource(R.string.block_private_sub), settings.blockPrivate, segmentShape(1, 3)) { v ->
                change(apply = true) { it.copy(blockPrivate = v) }
            }
            SwitchRow(Icons.Filled.SignalCellularAlt, stringResource(R.string.pause_mobile), stringResource(R.string.pause_mobile_sub), settings.pauseMobile, segmentShape(2, 3)) { v ->
                change(apply = true) { it.copy(pauseMobile = v) }
            }

            SectionTitle(stringResource(R.string.sec_behavior))
            SwitchRow(Icons.Filled.RestartAlt, stringResource(R.string.boot), stringResource(R.string.boot_sub), settings.bootStart, segmentShape(0, 2)) { v ->
                change { it.copy(bootStart = v) }
            }
            val batteryOk = remember(resumeTick) { isIgnoringBattery(context) }
            SettingRow(
                Icons.Filled.BatteryChargingFull,
                stringResource(R.string.battery_row),
                segmentShape(1, 2),
                subtitle = stringResource(if (batteryOk) R.string.battery_ok else R.string.battery_bad),
                onClick = { requestBatteryExemption(context) },
            ) {
                StatusPill(stringResource(if (batteryOk) R.string.unrestricted else R.string.optimized), if (batteryOk) Tone.GOOD else Tone.WARN)
            }

            SectionTitle(stringResource(R.string.sec_appearance))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(segmentShape(0, 5))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Filled.DarkMode, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge)
                }
                val modes = listOf(ThemeMode.SYSTEM to R.string.theme_system, ThemeMode.LIGHT to R.string.theme_light, ThemeMode.DARK to R.string.theme_dark)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { i, (mode, label) ->
                        SegmentedButton(
                            selected = settings.theme == mode,
                            onClick = { change { it.copy(theme = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                        ) { Text(stringResource(label), maxLines = 1) }
                    }
                }
            }
            SettingRow(
                Icons.Filled.Palette,
                stringResource(R.string.colors),
                segmentShape(1, 5),
                subtitle = stringResource(if (settings.palette == Palette.WALLPAPER && wallpaperColorsAvailable) R.string.wallpaper else R.string.violet),
                onClick = { sheet = Sheet.PALETTE },
            )
            SettingRow(Icons.Filled.WebAsset, stringResource(R.string.nav_style), segmentShape(2, 5), subtitle = stringResource(navLabel(settings.navStyle)), onClick = { sheet = Sheet.NAV })
            SettingRow(
                Icons.Filled.SwapVert,
                stringResource(R.string.tab_order),
                segmentShape(3, 5),
                subtitle = settings.tabOrder.map { stringResource(it.spec().label) }.joinToString(" · "),
                onClick = { sheet = Sheet.ORDER },
            )
            SwitchRow(Icons.Filled.VisibilityOff, stringResource(R.string.auto_hide), stringResource(R.string.auto_hide_sub), settings.autoHide, segmentShape(4, 5)) { v ->
                change { it.copy(autoHide = v) }
            }
            Spacer(Modifier.height(2.dp))
            SettingRow(
                Icons.Filled.Translate,
                stringResource(R.string.language),
                segmentShape(0, 1),
                subtitle = stringResource(if (settings.language == "id") R.string.lang_indonesian else R.string.lang_english),
                onClick = { sheet = Sheet.LANG },
            )

            SectionTitle(stringResource(R.string.sec_about))
            SettingRow(Icons.Filled.Info, stringResource(R.string.version), segmentShape(0, 2), subtitle = BuildConfig.VERSION_NAME)
            SettingRow(
                Icons.AutoMirrored.Filled.OpenInNew,
                stringResource(R.string.source_code),
                segmentShape(1, 2),
                subtitle = "github.com/GilangPambudi/protol",
                onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/GilangPambudi/protol"))) }
                },
            )
            Spacer(Modifier.size(16.dp + LocalNavBarSpace.current))
        }
    }

    when (sheet) {
        Sheet.NODES -> NodesSheet(settings.allowed, onClose = { sheet = null }) { names ->
            change(apply = true) { it.copy(allowed = names) }
        }
        Sheet.NAV -> ChoiceSheet(
            title = stringResource(R.string.nav_style),
            options = NavStyle.entries.map { Triple(it, navLabel(it), navDesc(it)) },
            selected = settings.navStyle,
            onPick = { v -> change { it.copy(navStyle = v) } },
            onClose = { sheet = null },
        )
        Sheet.PALETTE -> ChoiceSheet(
            title = stringResource(R.string.colors),
            options = buildList {
                add(Triple(Palette.VIOLET, R.string.violet, R.string.violet_desc))
                if (wallpaperColorsAvailable) add(Triple(Palette.WALLPAPER, R.string.wallpaper, R.string.wallpaper_desc))
            },
            selected = settings.palette,
            onPick = { v -> change { it.copy(palette = v) } },
            onClose = { sheet = null },
        )
        Sheet.LANG -> ChoiceSheet(
            title = stringResource(R.string.language),
            options = listOf(Triple("en", R.string.lang_english, null), Triple("id", R.string.lang_indonesian, null)),
            selected = settings.language,
            onPick = { v -> change { it.copy(language = v) } },
            onClose = { sheet = null },
        )
        Sheet.ORDER -> OrderSheet(settings.tabOrder, onClose = { sheet = null }) { order -> change { it.copy(tabOrder = order) } }
        null -> Unit
    }

    when (dialog) {
        Dialog.HOST -> HostDialog(settings.hostname, onDismiss = { dialog = null }) { name ->
            dialog = null
            if (name != settings.hostname) {
                change { it.copy(hostname = name) }
                ProxyService.restart(context)
                snack?.show(saved)
            }
        }
        Dialog.LOGOUT -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.logout)) },
            text = { Text(stringResource(R.string.logout_body)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    ProxyService.logout(context)
                }) { Text(stringResource(R.string.logout_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
        null -> Unit
    }
}

private fun navLabel(style: NavStyle): Int = when (style) {
    NavStyle.CLASSIC -> R.string.nav_classic
    NavStyle.PILL -> R.string.nav_pill
    NavStyle.PILL_LABEL -> R.string.nav_pill_label
    NavStyle.PILL_CENTER -> R.string.nav_pill_center
}

private fun navDesc(style: NavStyle): Int = when (style) {
    NavStyle.CLASSIC -> R.string.nav_classic_desc
    NavStyle.PILL -> R.string.nav_pill_desc
    NavStyle.PILL_LABEL -> R.string.nav_pill_label_desc
    NavStyle.PILL_CENTER -> R.string.nav_pill_center_desc
}

@Composable
private fun <T> ChoiceSheet(title: String, options: List<Triple<T, Int, Int?>>, selected: T, onPick: (T) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, bottom = 12.dp))
            options.forEach { (value, label, desc) ->
                val on = value == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onPick(value) }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (desc != null) Text(stringResource(desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (on) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.done)) }
        }
    }
}

@Composable
private fun NodesSheet(saved: List<String>, onClose: () -> Unit, onChange: (List<String>) -> Unit) {
    var peers by remember { mutableStateOf<List<Peer>>(emptyList()) }
    var selected by remember { mutableStateOf(saved.toSet()) }
    LaunchedEffect(Unit) {
        while (true) {
            peers = Tunnel.peers()
            delay(3000)
        }
    }
    val list = mergePeers(peers, saved)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.allowed_nodes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
            Text(stringResource(R.string.nodes_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, bottom = 12.dp))
            if (list.isEmpty()) {
                Text(stringResource(R.string.ob_nodes_empty), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
            }
            NodePicker(list, selected, onToggle = { name ->
                selected = if (name in selected) selected - name else selected + name
                onChange(list.map { it.name }.filter { it in selected })
            })
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.done)) }
        }
    }
}

@Composable
private fun OrderSheet(order: List<MainTab>, onClose: () -> Unit, onChange: (List<MainTab>) -> Unit) {
    val density = LocalDensity.current
    val stepPx = with(density) { 64.dp.toPx() }
    var current by remember { mutableStateOf(order) }
    val currentOrder by rememberUpdatedState(current)
    var dragging by remember { mutableStateOf<MainTab?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.tab_order), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
            Text(stringResource(R.string.tab_order_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, bottom = 12.dp))
            current.forEachIndexed { index, tab ->
                key(tab) {
                    val spec = tab.spec()
                    val active = dragging == tab
                    Row(
                        Modifier
                            .zIndex(if (active) 1f else 0f)
                            .graphicsLayer { translationY = if (active) dragOffset else 0f }
                            .shadow(if (active) 8.dp else 0.dp, RoundedCornerShape(16.dp))
                            .fillMaxWidth()
                            .height(60.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer)
                            .pointerInput(tab) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragging = tab; dragOffset = 0f },
                                    onDragEnd = { dragging = null; dragOffset = 0f; onChange(currentOrder) },
                                    onDragCancel = { dragging = null; dragOffset = 0f },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        val list = currentOrder.toMutableList()
                                        val i = list.indexOf(tab)
                                        if (dragOffset > stepPx / 2 && i < list.lastIndex) {
                                            list.add(i + 1, list.removeAt(i))
                                            current = list
                                            dragOffset -= stepPx
                                        } else if (dragOffset < -stepPx / 2 && i > 0) {
                                            list.add(i - 1, list.removeAt(i))
                                            current = list
                                            dragOffset += stepPx
                                        }
                                    },
                                )
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(spec.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(spec.label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (index == 0) StatusPill(stringResource(R.string.opens_first), Tone.NEUTRAL)
                        Icon(Icons.Filled.DragHandle, stringResource(R.string.drag), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.done)) }
        }
    }
}

@Composable
private fun HostDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    val clean = text.trim().lowercase().replace(Regex("[^a-z0-9-]"), "-").trim('-')
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.device_name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text(stringResource(R.string.device_name)) })
                Text(stringResource(R.string.host_restart), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(clean) }, enabled = clean.isNotEmpty()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
