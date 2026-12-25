package dev.pambudi.protol.data

import android.content.Context
import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object AppStore {
    private const val MAX_LOG = 300

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _engine = MutableStateFlow(Engine())
    val engine: StateFlow<Engine> = _engine.asStateFlow()

    private val _live = MutableStateFlow(Live())
    val live: StateFlow<Live> = _live.asStateFlow()

    private val _stats = MutableStateFlow(Stats())
    val stats: StateFlow<Stats> = _stats.asStateFlow()

    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()

    private val _newest = MutableStateFlow(0L)
    val newest: StateFlow<Long> = _newest.asStateFlow()

    private var nextId = 1L

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("protol", Context.MODE_PRIVATE)
        _settings.value = read("settings") ?: Settings()
        _stats.value = read("stats") ?: Stats()
        val entries: List<LogEntry> = read("log") ?: emptyList()
        _log.value = entries
        nextId = (entries.maxOfOrNull { it.id } ?: 0L) + 1
        seedTotal()
        rollStats()
    }

    fun languageOf(context: Context): String {
        val p = context.getSharedPreferences("protol", Context.MODE_PRIVATE)
        val text = p.getString("settings", null) ?: return "en"
        return runCatching { json.decodeFromString(Settings.serializer(), text).language }.getOrDefault("en")
    }

    private inline fun <reified T> read(key: String): T? {
        val text = prefs.getString(key, null) ?: return null
        return runCatching { json.decodeFromString<T>(text) }.getOrNull()
    }

    private inline fun <reified T> write(key: String, value: T) {
        prefs.edit().putString(key, json.encodeToString(value)).apply()
    }

    fun updateSettings(change: (Settings) -> Settings) {
        val next = _settings.updateAndGet(change)
        write("settings", next)
    }

    fun setEngine(change: (Engine) -> Engine) {
        _engine.update(change)
    }

    fun setLive(live: Live) {
        _live.value = live
    }

    var authKey: String
        get() = prefs.getString("auth_key", "").orEmpty()
        set(value) {
            prefs.edit().putString("auth_key", value).apply()
        }

    fun addEntry(raw: String) {
        val parsed = runCatching { json.decodeFromString(LogEntry.serializer(), raw) }.getOrNull() ?: return
        val entry = synchronized(this) { parsed.copy(id = nextId++) }
        _log.update { (listOf(entry) + it).take(MAX_LOG) }
        _newest.value = entry.id
        write("log", _log.value)
        rollStats()
        if (entry.ok) {
            val size = entry.up + entry.down
            _stats.update { it.copy(count = it.count + 1, bytes = it.bytes + size, lastAt = entry.time, totalBytes = (it.totalBytes ?: 0L) + size) }
            write("stats", _stats.value)
        }
    }

    fun clearLog() {
        _log.value = emptyList()
        write("log", _log.value)
    }

    // Versions before the lifetime total kept only one day, so start from that day plus older requests still in the log.
    private fun seedTotal() {
        val stats = _stats.value
        if (stats.totalBytes != null) return
        val older = _log.value.filter { it.ok && dayOf(it.time) != stats.day }.sumOf { it.up + it.down }
        _stats.value = stats.copy(totalBytes = stats.bytes + older)
        write("stats", _stats.value)
    }

    private fun dayOf(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    private fun rollStats() {
        val today = LocalDate.now().toString()
        if (_stats.value.day != today) {
            _stats.update { it.copy(day = today, count = 0, bytes = 0) }
            write("stats", _stats.value)
        }
    }

    fun resetAfterLogout() {
        authKey = ""
        updateSettings { it.copy(onboarded = false, allowed = emptyList(), wantRunning = false) }
        _engine.value = Engine()
        _live.value = Live()
    }
}
