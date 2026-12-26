package app.liseron.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class ReadingStatsTest {

    private val min = 60_000L
    private val monday = LocalDate.of(2026, 12, 21)
    private fun at(day: LocalDate, hour: Int = 12) = day.atTime(LocalTime.of(hour, 0)).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun clockCountsOnlyRealReading() {
        val c = ReadingClock(idleMs = 5 * min)
        assertEquals(0L, c.tick(10 * min)) // not started
        c.start(10 * min)
        assertEquals(2 * min, c.tick(12 * min))
        assertEquals(5 * min, c.tick(60 * min)) // asleep on the same page
        assertEquals(1 * min, c.stop(61 * min))
        assertEquals(0L, c.stop(90 * min)) // already left
        c.start(100 * min)
        assertEquals(1 * min, c.tick(101 * min)) // time away from the book is not counted
    }

    @Test fun logAddsUpByDayAndBook() {
        val log = ReadingLog().plus(monday, "a", 3 * min).plus(monday, "a", 4 * min).plus(monday, "b", min).plus(monday.plusDays(6), "b", 2 * min)
            .plus(monday.plusDays(7), "a", 9 * min)
        val week = log.week(monday)
        assertEquals(mapOf("a" to 7 * min, "b" to min), week[0])
        assertEquals(mapOf("b" to 2 * min), week[6])
        assertEquals(10 * min, week.sumOf { it.values.sum() })
        assertEquals(16 * min, log.total("a"))
        assertEquals(monday, log.firstDay())
    }

    @Test fun hiddenOrDeletedBooksLeaveNoTrace() {
        val log = ReadingLog().plus(monday, "secret", min).plus(monday.plusDays(1), "secret", min).plus(monday.plusDays(1), "a", min)
        val kept = log.only { it != "secret" }
        assertEquals(setOf(monday.plusDays(1).toString()), kept.days.keys)
        assertEquals(0L, kept.total("secret"))
    }

    @Test fun daysToRead() {
        val book = Book(id = "a", title = "A", fileName = "a.epub", startedAt = at(monday), finishedAt = at(monday.plusDays(4)))
        // Opened for a few seconds on Monday, really started on Wednesday, finished on Friday.
        val log = ReadingLog().plus(monday, "a", 10_000).plus(monday.plusDays(2), "a", 30 * min).plus(monday.plusDays(4), "a", 40 * min)
        assertEquals(3, log.daysToRead(book, ZoneOffset.UTC))
        assertEquals(1, log.daysToRead(book.copy(startedAt = at(monday.plusDays(4), 8)), ZoneOffset.UTC))
        assertNull(log.daysToRead(book.copy(finishedAt = null), ZoneOffset.UTC))
        assertNull(log.daysToRead(book.copy(startedAt = null), ZoneOffset.UTC))
        assertNull(ReadingLog().daysToRead(book, ZoneOffset.UTC))
    }

    @Test fun bookKeepsItsDates() {
        val b = Book(id = "a", title = "A", fileName = "a.epub").started(1).started(2).finished(3).finished(4).started(5)
        assertEquals(1L, b.startedAt)
        assertEquals(3L, b.finishedAt)
        assertEquals(ReadStatus.FINISHED, b.status)
    }

    @Test fun durations() {
        assertEquals("moins d'une minute", formatDuration(59_000))
        assertEquals("45 min", formatDuration(45 * min))
        assertEquals("3 h", formatDuration(180 * min))
        assertEquals("3 h 05", formatDuration(185 * min))
    }
}
