package app.liseron.data

import app.liseron.epub.ReplaceRule
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ReadStatus { UNREAD, READING, FINISHED }

/** Position inside a book: spine index + character offset in the chapter body (fraction as fallback). */
@Serializable
data class ReadingPosition(val chapter: Int = 0, val offset: Int = -1, val fraction: Float = 0f)

@Serializable
data class Book(
    val id: String,
    val title: String,
    val authors: List<String> = emptyList(),
    val series: String? = null,
    val seriesIndex: Float? = null,
    val description: String? = null,
    val language: String? = null,
    val publisher: String? = null,
    val fileName: String,
    val sourceUri: String? = null,
    val fileSize: Long = 0,
    val coverFile: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long? = null,
    /** First opening and end of the reading; null when unknown (books read before these were kept). */
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val position: ReadingPosition = ReadingPosition(),
    val progress: Float = 0f,
    val status: ReadStatus = ReadStatus.UNREAD,
    val favorite: Boolean = false,
    val hidden: Boolean = false,
    val replacements: List<ReplaceRule> = emptyList(),
) {
    val authorLine get() = authors.joinToString(", ").ifEmpty { "Auteur inconnu" }

    fun started(now: Long): Book =
        if (status == ReadStatus.UNREAD) copy(status = ReadStatus.READING, startedAt = now, finishedAt = null) else this

    fun finished(now: Long): Book =
        if (status == ReadStatus.FINISHED) this else copy(status = ReadStatus.FINISHED, finishedAt = now)
}

@Serializable
data class Bookmark(
    val id: String = UUID.randomUUID().toString(),
    val chapter: Int,
    val offset: Int,
    val fraction: Float,
    val chapterTitle: String,
    val snippet: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class Highlight(
    val id: String = UUID.randomUUID().toString(),
    val chapter: Int,
    val start: Int,
    val end: Int,
    val text: String,
    val color: Int = 0,
    val underline: Boolean = false,
    val note: String? = null,
    val chapterTitle: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class Annotations(
    val bookmarks: List<Bookmark> = emptyList(),
    val highlights: List<Highlight> = emptyList(),
)

@Serializable
data class LibraryData(
    val books: List<Book> = emptyList(),
    /** Content hashes of books the user deleted, so folder scans don't re-import them. */
    val ignored: Set<String> = emptySet(),
)

@Serializable
enum class SortOrder(val label: String) {
    RECENT("Lus récemment"), ADDED("Ajoutés récemment"), TITLE("Titre"), AUTHOR("Auteur"), PROGRESS("Progression")
}

@Serializable
enum class AppTheme(val label: String) { SYSTEM("Système"), LIGHT("Clair"), DARK("Sombre") }

@Serializable
data class AppSettings(
    val appTheme: AppTheme = AppTheme.SYSTEM,
    val dynamicColor: Boolean = false,
    val folders: List<String> = emptyList(),
    val scanOnStart: Boolean = true,
    /** Also look for EPUBs on the whole storage (needs all files access). Import only, never moved. */
    val scanAllStorage: Boolean = false,
    /** Folder the found EPUBs are moved into ("Ranger"). */
    val organizeFolder: String? = null,
    /** Move newly found EPUBs into [organizeFolder] after each scan. */
    val autoOrganize: Boolean = false,
    val volumeKeys: Boolean = true,
    /** Tap the left/right 30 % of the page to turn pages (off by default, menus toggle on tap). */
    val tapPagination: Boolean = false,
    val pageAnimation: Boolean = true,
    val keepScreenOn: Boolean = true,
    val fullscreen: Boolean = true,
    val hyphenate: Boolean = true,
    val libraryGrid: Boolean = true,
    val sort: SortOrder = SortOrder.RECENT,
)

@Serializable
enum class ReaderTheme(val label: String, val bg: Long, val fg: Long, val link: Long?, val darkChrome: Boolean) {
    DAY("Jour", 0xFFFFFFFF, 0xFF000000, null, false),
    SEPIA("Sépia", 0xFFF5DEB3, 0xFF000000, null, false),
    NIGHT("Nuit", 0xFF3B3B3B, 0xFFFFFFFF, 0xFFF0DE69, true),
    MIDNIGHT("Minuit", 0xFF000000, 0xFFE0E0E0, 0xFFF0DE69, true),
}

@Serializable
enum class Flow(val label: String) { AUTO("Auto"), PAGED("Pages"), SCROLLED("Défilement") }

@Serializable
enum class TextAlign(val label: String) { ORIGINAL("Original"), START("Début"), JUSTIFY("Justifié") }

@Serializable
enum class FontChoice(val label: String, val css: String?) {
    ORIGINAL("Police d'origine", null),
    SERIF("Serif", "'Noto Serif', Georgia, serif"),
    SANS("Sans serif", "Roboto, 'Noto Sans', sans-serif"),
    MONO("Monospace", "'Droid Sans Mono', monospace"),
}

@Serializable
data class ReaderSettings(
    val theme: ReaderTheme = ReaderTheme.DAY,
    val flow: Flow = Flow.AUTO,
    /** Percent, 80..260 by steps of 10. */
    val textSize: Int = 100,
    val textAlign: TextAlign = TextAlign.ORIGINAL,
    /** Level 0..10. */
    val margin: Int = 3,
    /** 1.3..2.0 by steps of 0.1. */
    val lineSpacing: Float = 1.5f,
    val font: FontChoice = FontChoice.ORIGINAL,
    /** Screen brightness 0..1, or -1 to follow the system. */
    val brightness: Float = -1f,
) {
    val paged get() = flow != Flow.SCROLLED
    val marginPx get() = 8 + margin * 6
}
