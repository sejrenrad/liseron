package app.liseron.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private fun <T> read(key: String, serializer: KSerializer<T>, default: T): T =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() } ?: default

    private val _app = MutableStateFlow(read("app", AppSettings.serializer(), AppSettings()))
    val app: StateFlow<AppSettings> = _app.asStateFlow()

    private val _reader = MutableStateFlow(read("reader", ReaderSettings.serializer(), ReaderSettings()))
    val reader: StateFlow<ReaderSettings> = _reader.asStateFlow()

    private val _recentSearches = MutableStateFlow(prefs.getString("recentSearches", "")!!.split('\n').filter { it.isNotBlank() })
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    fun addRecentSearch(q: String) {
        _recentSearches.update { (listOf(q) + it.filter { s -> !s.equals(q, true) }).take(10) }
        prefs.edit().putString("recentSearches", _recentSearches.value.joinToString("\n")).apply()
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        prefs.edit().remove("recentSearches").apply()
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) {
        _app.update(transform)
        prefs.edit().putString("app", json.encodeToString(AppSettings.serializer(), _app.value)).apply()
    }

    fun updateReader(transform: (ReaderSettings) -> ReaderSettings) {
        _reader.update(transform)
        prefs.edit().putString("reader", json.encodeToString(ReaderSettings.serializer(), _reader.value)).apply()
    }
}
