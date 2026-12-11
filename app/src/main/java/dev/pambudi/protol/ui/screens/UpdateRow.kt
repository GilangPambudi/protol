package dev.pambudi.protol.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pambudi.protol.BuildConfig
import dev.pambudi.protol.R
import dev.pambudi.protol.ui.SettingRow
import dev.pambudi.protol.update.UpdateController
import dev.pambudi.protol.update.UpdateState

/** "Update app" row for Settings, with the dialogs of the update flow. Nothing runs until the user taps it. */
@Composable
fun UpdateRow(shape: Shape) {
    val context = LocalContext.current
    val state by UpdateController.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { UpdateController.resume(context) }

    val version = stringResource(R.string.update_current, BuildConfig.VERSION_NAME)
    val status = when (val s = state) {
        UpdateState.Checking -> stringResource(R.string.update_checking)
        UpdateState.UpToDate -> stringResource(R.string.update_latest)
        is UpdateState.Available -> stringResource(R.string.update_available_title, s.release.version)
        is UpdateState.NeedPermission -> stringResource(R.string.update_available_title, s.release.version)
        is UpdateState.Downloading -> stringResource(R.string.update_downloading, s.percent)
        UpdateState.Installing -> stringResource(R.string.update_installing)
        is UpdateState.Failed -> stringResource(R.string.update_failed_title)
        UpdateState.Idle -> null
    }
    SettingRow(
        Icons.Filled.SystemUpdate,
        stringResource(R.string.update_app),
        shape,
        subtitle = if (status == null) version else "$version · $status",
        onClick = {
            when (val s = state) {
                is UpdateState.Downloading, UpdateState.Checking -> Unit
                is UpdateState.NeedPermission -> UpdateController.update(context, s.release)
                else -> UpdateController.check()
            }
        },
    )

    when (val s = state) {
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = { UpdateController.dismiss() },
            title = { Text(stringResource(R.string.update_available_title, s.release.version)) },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(s.release.notes.ifBlank { stringResource(R.string.update_no_notes) }, style = MaterialTheme.typography.bodyMedium)
                    if (!UpdateController.canInstall) {
                        Text(stringResource(R.string.update_debug_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                if (UpdateController.canInstall) {
                    TextButton(onClick = { UpdateController.update(context, s.release) }) { Text(stringResource(R.string.update_now)) }
                } else {
                    TextButton(onClick = { UpdateController.dismiss() }) { Text(stringResource(R.string.ok)) }
                }
            },
            dismissButton = {
                if (UpdateController.canInstall) {
                    TextButton(onClick = { UpdateController.dismiss() }) { Text(stringResource(R.string.update_later)) }
                }
            },
        )
        is UpdateState.NeedPermission -> AlertDialog(
            onDismissRequest = { UpdateController.dismiss() },
            title = { Text(stringResource(R.string.update_permission_title)) },
            text = { Text(stringResource(R.string.update_permission_body)) },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                    }
                }) { Text(stringResource(R.string.update_open_settings)) }
            },
            dismissButton = { TextButton(onClick = { UpdateController.dismiss() }) { Text(stringResource(R.string.cancel)) } },
        )
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.update_available_title, s.release.version)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.update_downloading, s.percent))
                    LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {},
        )
        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = { UpdateController.dismiss() },
            title = { Text(stringResource(R.string.update_failed_title)) },
            text = { Text(stringResource(s.message)) },
            confirmButton = { TextButton(onClick = { UpdateController.dismiss() }) { Text(stringResource(R.string.ok)) } },
        )
        else -> Unit
    }
}
