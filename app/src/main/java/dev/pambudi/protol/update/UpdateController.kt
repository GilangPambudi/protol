package dev.pambudi.protol.update

import android.content.Context
import androidx.annotation.StringRes
import dev.pambudi.protol.BuildConfig
import dev.pambudi.protol.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class NeedPermission(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    data object Installing : UpdateState
    data class Failed(@StringRes val message: Int) : UpdateState
}

/** Runs the update flow outside any screen, so it keeps going while the user changes tabs. Checks only on request. */
object UpdateController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private var job: Job? = null

    /** Debug builds compare and report only; they never install over themselves. */
    val canInstall: Boolean get() = !BuildConfig.DEBUG

    fun check() {
        if (job?.isActive == true) return
        _state.value = UpdateState.Checking
        job = scope.launch {
            _state.value = try {
                val release = Updater.latest()
                when {
                    release == null -> UpdateState.Failed(R.string.update_err_none)
                    Updater.isNewer(release.version, BuildConfig.VERSION_NAME) -> UpdateState.Available(release)
                    else -> UpdateState.UpToDate
                }
            } catch (_: Exception) {
                UpdateState.Failed(R.string.update_err_network)
            }
        }
    }

    /** Starts the download when Android allows installs from this app, otherwise asks for that permission first. */
    fun update(context: Context, release: Release) {
        if (!canInstall || job?.isActive == true) return
        val app = context.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedPermission(release)
            return
        }
        _state.value = UpdateState.Downloading(release, 0)
        job = scope.launch {
            val file = try {
                Updater.download(app, release) { pct -> _state.value = UpdateState.Downloading(release, pct) }
            } catch (_: Updater.ChecksumMismatch) {
                _state.value = UpdateState.Failed(R.string.update_err_checksum)
                return@launch
            } catch (_: Updater.ChecksumMissing) {
                _state.value = UpdateState.Failed(R.string.update_err_no_checksum)
                return@launch
            } catch (_: Exception) {
                _state.value = UpdateState.Failed(R.string.update_err_network)
                return@launch
            }
            _state.value = try {
                Updater.install(app, file)
                UpdateState.Installing
            } catch (_: Exception) {
                UpdateState.Failed(R.string.update_err_install)
            }
        }
    }

    /** Called when the user comes back from the "install unknown apps" screen. */
    fun resume(context: Context) {
        val s = _state.value
        if (s is UpdateState.NeedPermission && context.packageManager.canRequestPackageInstalls()) update(context, s.release)
    }

    fun dismiss() {
        if (job?.isActive == true) return
        _state.value = UpdateState.Idle
    }
}
