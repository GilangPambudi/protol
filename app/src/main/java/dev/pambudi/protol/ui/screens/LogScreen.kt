@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.pambudi.protol.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pambudi.protol.R
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.data.LogEntry
import dev.pambudi.protol.ui.EmptyState
import dev.pambudi.protol.ui.LocalNavBarSpace
import dev.pambudi.protol.ui.LocalSnack
import dev.pambudi.protol.ui.ScreenHeader
import dev.pambudi.protol.ui.SectionTitle
import dev.pambudi.protol.ui.ShapeBadge
import dev.pambudi.protol.ui.StatusPill
import dev.pambudi.protol.ui.TabInsets
import dev.pambudi.protol.ui.Tone
import dev.pambudi.protol.ui.formatBytes
import dev.pambudi.protol.ui.formatClock
import dev.pambudi.protol.ui.formatMillis
import dev.pambudi.protol.ui.segmentShape

private enum class Filter { ALL, OK, BAD }

@Composable
fun LogScreen() {
    val entries by AppStore.log.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    var filter by remember { mutableStateOf(Filter.ALL) }
    var open by remember { mutableStateOf<Long?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val cleared = stringResource(R.string.snack_cleared)

    val okCount = entries.count { it.ok }
    val shown = when (filter) {
        Filter.ALL -> entries
        Filter.OK -> entries.filter { it.ok }
        Filter.BAD -> entries.filter { !it.ok }
    }

    Scaffold(contentWindowInsets = TabInsets) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + LocalNavBarSpace.current),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = stringResource(R.string.log_title),
                    subtitle = stringResource(R.string.log_sub, entries.size),
                ) {
                    IconButton(onClick = { if (entries.isNotEmpty()) confirmClear = true }, enabled = entries.isNotEmpty()) {
                        Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.clear))
                    }
                }
            }
            item(key = "chips") {
                Row(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.filter_all), entries.size, filter == Filter.ALL) { filter = Filter.ALL; open = null }
                    Chip(stringResource(R.string.filter_ok), okCount, filter == Filter.OK) { filter = Filter.OK; open = null }
                    Chip(stringResource(R.string.filter_bad), entries.size - okCount, filter == Filter.BAD) { filter = Filter.BAD; open = null }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    EmptyState(Icons.AutoMirrored.Outlined.ReceiptLong, stringResource(R.string.empty_title), stringResource(R.string.empty_body))
                }
            } else {
                item(key = "section") { SectionTitle(stringResource(R.string.recent)) }
                itemsIndexed(shown, key = { _, e -> e.id }) { i, e ->
                    LogRow(
                        entry = e,
                        shape = segmentShape(i, shown.size, outer = 20.dp),
                        open = open == e.id,
                        modifier = Modifier.animateItem(),
                        onClick = { open = if (open == e.id) null else e.id },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.clear_title)) },
            text = { Text(stringResource(R.string.clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    AppStore.clearLog()
                    snack?.show(cleared)
                }) { Text(stringResource(R.string.clear), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Chip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text("$label  $count") },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

@Composable
private fun reasonText(e: LogEntry): String = when {
    e.ok -> stringResource(R.string.delivered)
    e.reason == "node" -> stringResource(R.string.reason_node)
    e.reason == "private" -> stringResource(R.string.reason_private)
    e.reason == "paused" -> stringResource(R.string.reason_paused)
    e.reason == "bad" -> stringResource(R.string.reason_bad)
    else -> stringResource(R.string.reason_dial)
}

@Composable
private fun LogRow(entry: LogEntry, shape: androidx.compose.ui.graphics.Shape, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ShapeBadge(40.dp, if (entry.ok) c.primaryContainer else c.errorContainer) {
                Icon(
                    if (entry.ok) Icons.Filled.Language else Icons.Filled.Block,
                    null,
                    tint = if (entry.ok) c.onPrimaryContainer else c.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(entry.host.ifBlank { "?" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (entry.ok) {
                    "${entry.node} · ${formatBytes(entry.up + entry.down)} · ${formatMillis(entry.millis)}"
                } else {
                    "${entry.node.ifBlank { entry.source }} · ${reasonText(entry)}"
                }
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(formatClock(entry.time), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                StatusPill(
                    stringResource(if (entry.ok) R.string.ok else if (entry.reason == "dial") R.string.failed else R.string.blocked),
                    if (entry.ok) Tone.GOOD else Tone.BAD,
                )
            }
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.surface)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row {
                    Detail(stringResource(R.string.source), "${entry.node.ifBlank { "?" }} · ${entry.source}", Modifier.weight(1f), mono = true)
                    Detail(stringResource(R.string.method), "${entry.method} :${entry.port}", Modifier.weight(1f))
                }
                Row {
                    Detail(stringResource(R.string.duration), formatMillis(entry.millis), Modifier.weight(1f))
                    Detail(stringResource(R.string.result), reasonText(entry), Modifier.weight(1f))
                }
                if (entry.ok) {
                    Row {
                        Detail(stringResource(R.string.sent), formatBytes(entry.up), Modifier.weight(1f))
                        Detail(stringResource(R.string.received), formatBytes(entry.down), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String, modifier: Modifier, mono: Boolean = false) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, fontFamily = if (mono) FontFamily.Monospace else null)
    }
}
