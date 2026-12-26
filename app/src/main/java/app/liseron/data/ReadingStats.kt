package app.liseron.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Measures the time really spent reading. The screen can stay on for hours in front of nobody,
 * so a pause between two signs of life (page turned, tap...) never counts for more than [idleMs].
 */
class ReadingClock(private val idleMs: Long = 5 * 60_000L) {

    private var last: Long? = null

    /** The book comes on screen. */
    fun start(now: Long) {
        last = now
    }

    /** Sign of life: returns the time to add since the previous one. */
    fun tick(now: Long): Long {
        val elapsed = last?.let { (now - it).coerceIn(0, idleMs) } ?: return 0
        last = now
        return elapsed
    }

    /** The book leaves the screen: returns the time left to add. */
    fun stop(now: Long): Long = tick(now).also { last = null }
}

/** Reading time in ms, by day (ISO date) and by book. */
@Serializable
data class ReadingLog(val days: Map<String, Map<String, Long>> = emptyMap()) {

    fun plus(day: LocalDate, bookId: String, ms: Long): ReadingLog {
        val books = days[day.toString()].orEmpty()
        return copy(days = days + (day.toString() to (books + (bookId to (books[bookId] ?: 0L) + ms))))
    }

    /** Only the books accepted by [keep]; days left without any book are dropped. */
    fun only(keep: (String) -> Boolean): ReadingLog =
        copy(days = days.mapValues { (_, books) -> books.filterKeys(keep) }.filterValues { it.isNotEmpty() })

    fun on(day: LocalDate): Map<String, Long> = days[day.toString()].orEmpty()

    /** The seven days from [monday]. */
    fun week(monday: LocalDate): List<Map<String, Long>> = (0L..6L).map { on(monday.plusDays(it)) }

    fun total(bookId: String): Long = days.values.sumOf { it[bookId] ?: 0L }

    fun firstDay(bookId: String? = null): LocalDate? =
        days.filterValues { bookId == null || bookId in it }.keys.minOrNull()?.let(LocalDate::parse)

    /**
     * Number of days it took to read [book], first and last included, or null when it is not known
     * (not finished, or started before the app kept statistics). Opening a book for less than a
     * minute does not count as starting it.
     */
    fun daysToRead(book: Book, zone: ZoneId = ZoneId.systemDefault()): Int? {
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val opened = day(book.startedAt ?: return null)
        val end = day(book.finishedAt ?: return null)
        val first = days.filterValues { (it[book.id] ?: 0L) >= 60_000L }.keys.map(LocalDate::parse)
            .filter { it in opened..end }.minOrNull() ?: return null
        return ChronoUnit.DAYS.between(first, end).toInt() + 1
    }
}

/** 45 min, 3 h, 3 h 05. */
fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    val h = minutes / 60
    val m = minutes % 60
    return when {
        minutes == 0L -> "moins d'une minute"
        h == 0L -> "$m min"
        m == 0L -> "$h h"
        else -> "$h h ${m.toString().padStart(2, '0')}"
    }
}

/** Keeps the reading times in the app's private folder. */
@OptIn(FlowPreview::class)
class StatsRepository(context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = File(context.filesDir, "stats.json")

    private val _log = MutableStateFlow(
        runCatching { json.decodeFromString(ReadingLog.serializer(), file.readText()) }.getOrElse { ReadingLog() },
    )
    val log: StateFlow<ReadingLog> = _log.asStateFlow()

    init {
        _log.drop(1).debounce(2000).onEach { save() }.launchIn(scope)
    }

    fun add(bookId: String, ms: Long) {
        if (ms > 0) _log.update { it.plus(LocalDate.now(), bookId, ms) }
    }

    fun remove(bookId: String) = _log.update { log -> log.only { it != bookId } }

    /** Persists immediately (called when the app goes to background). */
    fun flush() {
        scope.launch { save() }
    }

    private fun save() = synchronized(this) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(ReadingLog.serializer(), _log.value))
        tmp.renameTo(file)
        Unit
    }
}
