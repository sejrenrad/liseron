package app.liseron.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.liseron.AppContainer
import app.liseron.data.Book
import app.liseron.data.ReadStatus
import app.liseron.data.ReadingLog
import app.liseron.data.formatDuration
import app.liseron.ui.library.BookCover
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

// Told apart by color-blind readers too, in this order, on the light and on the dark background.
private val LIGHT_COLORS = listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC).map { Color(it) }
private val DARK_COLORS = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B).map { Color(it) }

/** One color of the chart: a book, or all the books beyond the fifth one. */
private data class Series(val title: String, val color: Color, val ids: Set<String>) {
    fun of(day: Map<String, Long>): Long = ids.sumOf { day[it] ?: 0L }
}

private val DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)
private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)

/** Reading time of the week, day by day, and the finished books. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(container: AppContainer, hiddenMode: Boolean, onBack: () -> Unit) {
    val allBooks by container.library.books.collectAsState()
    val fullLog by container.stats.log.collectAsState()
    // Books of the private library only show up in its own statistics, totals included.
    val books = remember(allBooks, hiddenMode) { allBooks.filter { it.hidden == hiddenMode }.associateBy { it.id } }
    val log = remember(fullLog, books) { fullLog.only { it in books } }

    var weeksAgo by rememberSaveable { mutableIntStateOf(0) }
    val thisMonday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val monday = thisMonday.minusWeeks(weeksAgo.toLong())
    val week = remember(log, monday) { log.week(monday) }
    val hasOlder = log.firstDay()?.isBefore(monday) == true

    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val otherColor = MaterialTheme.colorScheme.outline
    val series = remember(week, books, dark, otherColor) { seriesOf(week, log, books, if (dark) DARK_COLORS else LIGHT_COLORS, otherColor) }
    val finished = remember(books) { books.values.filter { it.status == ReadStatus.FINISHED && it.finishedAt != null }.sortedByDescending { it.finishedAt } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statistiques") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item {
                WeekHeader(
                    monday = monday, total = week.sumOf { it.values.sum() }, current = weeksAgo == 0,
                    onPrevious = if (hasOlder) ({ weeksAgo++ }) else null,
                    onNext = if (weeksAgo > 0) ({ weeksAgo-- }) else null,
                )
            }
            if (series.isEmpty()) {
                item {
                    Text(
                        if (log.days.isEmpty()) "Le temps passé sur vos livres s'affichera ici au fil de vos lectures." else "Pas de lecture cette semaine-là.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    )
                }
            } else {
                item { WeekChart(week, monday, series) }
                items(series) { s ->
                    BookTime(s.title, s.color, week.sumOf(s::of))
                }
                item { Header("Jour par jour") }
                items((0..6).filter { week[it].isNotEmpty() }) { i ->
                    DayDetails(monday.plusDays(i.toLong()), week[i], books, series)
                }
            }
            if (finished.isNotEmpty()) {
                item { Header("Livres terminés") }
                items(finished, key = { it.id }) { b -> FinishedBook(b, container, log) }
            }
        }
    }
}

/** The five most read books of the week keep a color each; the others share a grey one. */
private fun seriesOf(week: List<Map<String, Long>>, log: ReadingLog, books: Map<String, Book>, colors: List<Color>, other: Color): List<Series> {
    val totals = HashMap<String, Long>()
    week.forEach { day -> day.forEach { (id, ms) -> totals[id] = (totals[id] ?: 0L) + ms } }
    val ranked = totals.keys.sortedByDescending { totals[it] }
    // In the order the books were started, so that a book keeps its color while the week goes on.
    val named = ranked.take(colors.size).sortedWith(compareBy({ log.firstDay(it) }, { it }))
        .mapIndexed { i, id -> Series(books[id]?.title.orEmpty(), colors[i], setOf(id)) }
    val rest = ranked.drop(colors.size).toSet()
    return if (rest.isEmpty()) named else named + Series("Autres livres", other, rest)
}

@Composable
private fun WeekHeader(monday: LocalDate, total: Long, current: Boolean, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?) {
    val sunday = monday.plusDays(6)
    val from = if (monday.month == sunday.month) monday.dayOfMonth.toString() else monday.format(DAY_MONTH)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (total == 0L) "0 min" else formatDuration(total), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Text((if (current) "cette semaine, " else "") + "du $from au ${sunday.format(DAY_MONTH)}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Semaine précédente")
        }
        IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Semaine suivante")
        }
    }
}

/** Interval between two lines of the chart, in minutes: at most four lines, on round values. */
private fun gridStep(maxMinutes: Float): Int =
    listOf(5, 10, 15, 30, 60, 120, 180, 240, 360).firstOrNull { maxMinutes <= it * 4 } ?: 480

/** One stacked bar per day, one color per book. The exact values are in the lists below the chart. */
@Composable
private fun WeekChart(week: List<Map<String, Long>>, monday: LocalDate, series: List<Series>) {
    val measurer = rememberTextMeasurer()
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.typography.labelMedium.copy(color = ink)
    val maxMinutes = (week.maxOf { it.values.sum() } / 60_000f).coerceAtLeast(1f)
    val step = gridStep(maxMinutes)
    val lines = kotlin.math.ceil(maxMinutes / step).toInt().coerceAtLeast(1)
    val description = "Temps de lecture par jour : " + week.mapIndexedNotNull { i, day ->
        day.values.sum().takeIf { it > 0 }?.let { "${monday.plusDays(i.toLong()).format(DAY)}, ${formatDuration(it)}" }
    }.joinToString(" ; ")

    Canvas(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp).height(200.dp).semantics { contentDescription = description }) {
        val axis = 48.dp.toPx()
        val bottom = size.height - 26.dp.toPx()
        val top = 8.dp.toPx()
        val perMinute = (bottom - top) / (lines * step)
        for (n in 0..lines) {
            val y = bottom - n * step * perMinute
            drawLine(grid, Offset(axis, y), Offset(size.width, y), 1.dp.toPx())
            if (n > 0) {
                val text = measurer.measure(formatDuration(n * step * 60_000L), label, maxLines = 1)
                drawText(text, topLeft = Offset(0f, y - text.size.height / 2f))
            }
        }
        val slot = (size.width - axis) / 7
        val barWidth = minOf(24.dp.toPx(), slot * 0.6f)
        val gap = 2.dp.toPx()
        val radius = CornerRadius(4.dp.toPx())
        week.forEachIndexed { i, day ->
            val center = axis + slot * (i + 0.5f)
            val name = measurer.measure(monday.plusDays(i.toLong()).format(DateTimeFormatter.ofPattern("EEE", Locale.FRENCH)).removeSuffix("."), label, maxLines = 1)
            drawText(name, topLeft = Offset(center - name.size.width / 2f, bottom + 6.dp.toPx()))

            val parts = series.map { it.color to it.of(day) }.filter { it.second > 0 }
            var y = bottom
            parts.forEachIndexed { k, (color, ms) ->
                val end = y - ms / 60_000f * perMinute
                // The gap is taken from the segment above, so the top of the bar stays exact.
                val base = if (k == 0) y else y - gap
                val rect = Rect(center - barWidth / 2, minOf(end, base - 1f), center + barWidth / 2, base)
                if (k == parts.lastIndex) drawPath(Path().apply { addRoundRect(RoundRect(rect, topLeft = radius, topRight = radius)) }, color)
                else drawRect(color, rect.topLeft, rect.size)
                y = end
            }
        }
    }
}

@Composable
private fun BookTime(title: String, color: Color, ms: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(color)
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
        Text(formatDuration(ms), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DayDetails(day: LocalDate, times: Map<String, Long>, books: Map<String, Book>, series: List<Series>) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.padding(bottom = 2.dp)) {
            Text(day.format(DAY).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(formatDuration(times.values.sum()), style = MaterialTheme.typography.titleSmall)
        }
        times.entries.sortedByDescending { it.value }.forEach { (id, ms) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(series.firstOrNull { id in it.ids }?.color ?: Color.Transparent)
                Text(books[id]?.title.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                Text(formatDuration(ms), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FinishedBook(book: Book, container: AppContainer, log: ReadingLog) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BookCover(book, container.library.coverFile(book), Modifier.width(44.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(readingSummary(book, log) ?: "Terminé", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Lu en 3 jours, 6 h 20 de lecture", or what is known of it. Null when nothing was measured. */
fun readingSummary(book: Book, log: ReadingLog): String? {
    val time = log.total(book.id).takeIf { it >= 60_000 }?.let { "${formatDuration(it)} de lecture" }
    val days = if (book.status == ReadStatus.FINISHED) log.daysToRead(book) else null
    val span = days?.let { if (it == 1) "Lu en un jour" else "Lu en $it jours" }
    return listOfNotNull(span, time).joinToString(", ").ifEmpty { null }
}

@Composable
private fun Dot(color: Color) {
    androidx.compose.foundation.layout.Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

@Composable
private fun Header(text: String) {
    HorizontalDivider(Modifier.padding(top = 20.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp, bottom = 10.dp))
}
