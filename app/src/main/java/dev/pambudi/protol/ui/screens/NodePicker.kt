package dev.pambudi.protol.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.pambudi.protol.R
import dev.pambudi.protol.data.Peer
import dev.pambudi.protol.ui.SettingRow
import dev.pambudi.protol.ui.segmentShape

fun mergePeers(peers: List<Peer>, saved: List<String>): List<Peer> {
    val known = peers.map { it.name }.toSet()
    return peers + saved.filter { it !in known }.map { Peer(name = it) }
}

@Composable
fun NodePicker(peers: List<Peer>, selected: Set<String>, onToggle: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        peers.forEachIndexed { i, p ->
            val icon = when (p.os.lowercase()) {
                "linux" -> Icons.Filled.Dns
                "windows", "macos", "darwin" -> Icons.Filled.Computer
                "android", "ios" -> Icons.Filled.Smartphone
                else -> Icons.Filled.Devices
            }
            val parts = listOf(p.os, p.ip).filter { it.isNotBlank() }.toMutableList()
            if (!p.online) parts += stringResource(R.string.node_offline)
            SettingRow(
                icon = icon,
                title = p.name,
                subtitle = parts.joinToString(" · ").ifBlank { null },
                shape = segmentShape(i, peers.size),
                onClick = { onToggle(p.name) },
            ) {
                Checkbox(checked = p.name in selected, onCheckedChange = { onToggle(p.name) })
            }
        }
    }
}
