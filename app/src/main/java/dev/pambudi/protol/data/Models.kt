package dev.pambudi.protol.data

import kotlinx.serialization.Serializable

@Serializable
enum class NavStyle { CLASSIC, PILL, PILL_LABEL, PILL_CENTER }

@Serializable
enum class MainTab { STATUS, LOG, SETTINGS }

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
enum class Palette { VIOLET, WALLPAPER }

@Serializable
data class Settings(
    val onboarded: Boolean = false,
    val hostname: String = "protol-m23",
    val allowed: List<String> = emptyList(),
    val blockPrivate: Boolean = true,
    val pauseMobile: Boolean = true,
    val bootStart: Boolean = false,
    val wantRunning: Boolean = false,
    val navStyle: NavStyle = NavStyle.PILL_LABEL,
    val tabOrder: List<MainTab> = MainTab.entries.toList(),
    val autoHide: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val palette: Palette = Palette.VIOLET,
    val language: String = "en",
)

@Serializable
data class LogEntry(
    val id: Long = 0,
    val time: Long = 0,
    val host: String = "",
    val port: Int = 0,
    val node: String = "",
    val source: String = "",
    val method: String = "",
    val up: Long = 0,
    val down: Long = 0,
    val millis: Long = 0,
    val ok: Boolean = false,
    val reason: String = "",
)

@Serializable
data class Peer(
    val name: String = "",
    val ip: String = "",
    val os: String = "",
    val online: Boolean = false,
)

@Serializable
data class CoreStatus(
    val state: String = "",
    val authUrl: String = "",
    val name: String = "",
    val ips: List<String> = emptyList(),
    val error: String = "",
    val route: String = "none",
    val relay: String = "",
    val active: Int = 0,
)

data class Engine(
    val serviceOn: Boolean = false,
    val starting: Boolean = false,
    val state: String = "",
    val name: String = "",
    val ips: List<String> = emptyList(),
    val error: String = "",
    val route: String = "none",
    val relay: String = "",
    val paused: Boolean = false,
) {
    val running: Boolean get() = serviceOn && state == "Running"
    val ipv4: String get() = ips.firstOrNull { !it.contains(':') } ?: ips.firstOrNull().orEmpty()
}

data class Live(val count: Int = 0, val host: String = "")

@Serializable
data class Stats(
    val day: String = "",
    val count: Int = 0,
    val bytes: Long = 0,
    val lastAt: Long = 0,
    val totalBytes: Long? = null,
)
