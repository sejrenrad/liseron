package app.liseron.ui.reader

import android.net.Uri
import android.os.SystemClock
import android.webkit.WebResourceResponse
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.liseron.AppContainer
import app.liseron.data.Annotations
import app.liseron.data.AppSettings
import app.liseron.data.Book
import app.liseron.data.Bookmark
import app.liseron.data.Highlight
import app.liseron.data.ReaderSettings
import app.liseron.data.ReaderTheme
import app.liseron.data.ReadingClock
import app.liseron.data.ReadingPosition
import app.liseron.epub.EpubBook
import app.liseron.epub.EpubParser
import app.liseron.epub.Html
import app.liseron.epub.ReplaceRule
import app.liseron.epub.TextReplacer
import app.liseron.epub.TocEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.float
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream

const val BOOK_HOST = "book.local"

private val WS = Regex("\\s+")
private const val CHROME_AUTO_HIDE_MS = 4000L

@Serializable
data class LoadTarget(
    val type: String = "start",
    val offset: Int = -1,
    val fraction: Float = 0f,
    val anchor: String? = null,
    val query: String? = null,
    val occurrence: Int = 0,
)

data class LoadRequest(val id: Int, val chapter: Int, val target: LoadTarget)

/** A rectangle in fractions (0..1) of the page viewport. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

data class Selection(val start: Int, val end: Int, val text: String)

/** What the floating selection toolbar acts on: a fresh text selection or an existing highlight. */
data class ToolbarTarget(val selection: Selection? = null, val highlightId: String? = null, val rect: Box? = null)

data class Footnote(val text: String, val rect: Box?)

data class SearchResult(val chapter: Int, val occurrence: Int, val chapterTitle: String, val before: String, val match: String, val after: String)

data class SearchState(val query: String = "", val running: Boolean = false, val results: List<SearchResult> = emptyList(), val done: Boolean = false)

data class ReaderState(
    val loading: Boolean = true,
    val error: String? = null,
    val chapter: Int = 0,
    val page: Int = 0,
    val pages: Int = 1,
    val start: Int = -1,
    val end: Int = -1,
    val chapterProgress: Float = 0f,
    val bookProgress: Float = 0f,
    val snippet: String = "",
    /** Toolbar + bottom bar ("chrome"), shown on tap and hidden again after a few seconds. */
    val chromeVisible: Boolean = false,
    val toolbar: ToolbarTarget? = null,
    val footnote: Footnote? = null,
    val toc: List<TocEntry> = emptyList(),
    val chapterCount: Int = 0,
    /** Index in [toc] of the entry containing the current page. */
    val tocIndex: Int = 0,
    /** Positions to return to with the back button after jumping (links, contents, search...). */
    val backStack: List<ReadingPosition> = emptyList(),
)

sealed interface ReaderEvent {
    data class OpenExternal(val url: String) : ReaderEvent
    data class ShowImage(val url: String) : ReaderEvent
    data class Toast(val text: String) : ReaderEvent
}

class ReaderViewModel(private val app: AppContainer, val bookId: String) : ViewModel() {

    private val repo = app.library
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    val book: StateFlow<Book?> = MutableStateFlow(repo.book(bookId)).also { flow ->
        viewModelScope.launch { repo.books.collect { list -> flow.value = list.firstOrNull { it.id == bookId } } }
    }
    val settings: StateFlow<ReaderSettings> = app.settings.reader
    private val appSettings: StateFlow<AppSettings> = app.settings.app

    private val _state = MutableStateFlow(ReaderState())
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    private val _annotations = MutableStateFlow(Annotations())
    val annotations: StateFlow<Annotations> = _annotations.asStateFlow()

    private val _load = MutableStateFlow<LoadRequest?>(null)
    val load: StateFlow<LoadRequest?> = _load.asStateFlow()

    private val _js = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val js: SharedFlow<String> = _js.asSharedFlow()

    private val _events = MutableSharedFlow<ReaderEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ReaderEvent> = _events.asSharedFlow()

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    @Volatile private var epub: EpubBook? = null
    @Volatile private var replacer = TextReplacer(emptyList())
    private var weights = LongArray(0)
    private var totalWeight = 1L
    private var loadCounter = 0
    /** Character offsets of TOC anchors, per chapter, as measured by the page. */
    private val anchorOffsets = HashMap<Int, Map<String, Int>>()
    private val loads = HashMap<Int, LoadRequest>()

    private var hideChromeJob: Job? = null
    private var chromeLocked = false
    private var lastTapTurn = 0L
    private val clock = ReadingClock()

    init {
        viewModelScope.launch(Dispatchers.IO) { open() }
        viewModelScope.launch {
            combine(settings, appSettings) { r, a -> jsSettings(r, a) }
                .distinctUntilChanged().drop(1)
                .collect { _js.tryEmit("LP.applySettings($it)") }
        }
    }

    private fun open() {
        val b = repo.book(bookId) ?: run { _state.update { it.copy(loading = false, error = "Livre introuvable") }; return }
        try {
            val e = EpubBook(repo.bookFile(b))
            epub = e
            replacer = TextReplacer(b.replacements)
            weights = LongArray(e.pkg.spine.size) { e.pkg.spine[it].size }
            totalWeight = weights.sum().coerceAtLeast(1)
            _annotations.value = repo.loadAnnotations(bookId)
            _state.update { it.copy(loading = false, toc = tocWithReplacements(), chapterCount = e.pkg.spine.size) }
            val pos = b.position
            val chapter = pos.chapter.coerceIn(0, e.pkg.spine.size - 1)
            val target = if (pos.offset >= 0) LoadTarget("offset", offset = pos.offset) else LoadTarget("fraction", fraction = pos.fraction)
            requestLoad(chapter, target)
            val now = System.currentTimeMillis()
            repo.update(bookId) { it.started(now).copy(lastReadAt = now) }
        } catch (ex: Exception) {
            _state.update { it.copy(loading = false, error = "Impossible d'ouvrir ce livre : ${ex.message}") }
        }
    }

    private fun tocWithReplacements(): List<TocEntry> {
        val toc = epub?.pkg?.toc ?: return emptyList()
        return if (replacer.isEmpty) toc else toc.map { it.copy(title = replacer.apply(it.title)) }
    }

    private fun computeTocIndex(chapter: Int, start: Int): Int {
        val toc = epub?.pkg?.toc ?: return 0
        val anchors = anchorOffsets[chapter].orEmpty()
        var best = -1
        toc.forEachIndexed { i, e ->
            if (e.spineIndex < chapter) best = i
            else if (e.spineIndex == chapter) {
                val off = if (e.fragment == null) 0 else anchors[e.fragment] ?: Int.MAX_VALUE
                if (off <= start.coerceAtLeast(0)) best = i
            }
        }
        return best.coerceAtLeast(0)
    }

    /** Title of the TOC section containing the current page. */
    fun currentSectionTitle(): String {
        val s = _state.value
        val entry = s.toc.getOrNull(s.tocIndex)
        return if (entry != null && entry.spineIndex <= s.chapter) entry.title else chapterTitle(s.chapter)
    }

    fun chapterTitle(index: Int): String {
        val toc = epub?.pkg?.toc.orEmpty()
        val t = toc.firstOrNull { it.spineIndex == index }?.title ?: toc.lastOrNull { it.spineIndex <= index }?.title
        return t?.let { replacer.apply(it) } ?: "Chapitre ${index + 1}"
    }

    /** Book-wide page estimate: chapter weights scaled to the current chapter's page density. */
    fun bookPages(): Pair<Int, Int> {
        val s = _state.value
        val w = weights.getOrElse(s.chapter) { 1 }.coerceAtLeast(1)
        val perByte = s.pages.toDouble() / w
        val total = (totalWeight * perByte).toInt().coerceAtLeast(s.pages)
        val before = (weights.take(s.chapter).sum() * perByte).toInt()
        return (before + s.page + 1).coerceAtMost(total) to total
    }

    override fun onCleared() {
        epub?.close()
        repo.flush()
    }

    // ---------------------------------------------------------------- loading

    private fun requestLoad(chapter: Int, target: LoadTarget) {
        val e = epub ?: return
        val c = chapter.coerceIn(0, e.pkg.spine.size - 1)
        val req = LoadRequest(++loadCounter, c, target)
        synchronized(loads) { loads[req.id] = req }
        _state.update { it.copy(chapter = c, toolbar = null, footnote = null) }
        _load.value = req
    }

    fun urlFor(req: LoadRequest): String {
        val path = epub?.pkg?.spine?.get(req.chapter)?.path ?: ""
        return "https://$BOOK_HOST/" + path.split('/').joinToString("/") { Uri.encode(it) } + "?lp=${req.id}"
    }

    /** Serves files of the EPUB to the WebView; (X)HTML documents get the reader runtime injected. */
    fun serve(path: String, loadId: Int?, assets: (String) -> ByteArray?): WebResourceResponse {
        if (path.startsWith("__lp/")) {
            val bytes = assets(path.removePrefix("__lp/"))
            val mime = if (path.endsWith(".js")) "text/javascript" else "text/css"
            return response(mime, bytes)
        }
        val e = epub ?: return response("text/plain", null)
        val bytes = e.read(path) ?: return response("text/plain", null)
        if (!e.isHtml(path)) return response(e.mimeType(path), bytes)

        val spineIndex = e.pkg.spineIndexOf(path)
        val req = loadId?.let { synchronized(loads) { loads[it] } }
            ?: LoadRequest(0, spineIndex.coerceAtLeast(0), LoadTarget())
        var html = Html.numericEntities(EpubParser.decodeText(bytes))
        html = replacer.applyToHtml(html)
        html = Html.injectHead(html, injection(req))
        val asXhtml = e.mimeType(path) == "application/xhtml+xml" && isWellFormed(html)
        return response(if (asXhtml) "application/xhtml+xml" else "text/html", html.toByteArray(Charsets.UTF_8))
    }

    /** Raw bytes of a resource referenced by a book URL (image viewer). */
    fun readResource(url: String): ByteArray? {
        val uri = Uri.parse(url)
        if (uri.host != BOOK_HOST) return null
        return runCatching { epub?.read((uri.path ?: "").trimStart('/')) }.getOrNull()
    }

    private fun response(mime: String, bytes: ByteArray?): WebResourceResponse {
        if (bytes == null) return WebResourceResponse(mime, "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        val r = WebResourceResponse(mime, if (mime.startsWith("text/") || mime.contains("xml")) "utf-8" else null, ByteArrayInputStream(bytes))
        r.responseHeaders = mapOf("Cache-Control" to "no-store", "Access-Control-Allow-Origin" to "*")
        return r
    }

    private fun isWellFormed(xml: String): Boolean = runCatching {
        val p = android.util.Xml.newPullParser()
        p.setInput(java.io.StringReader(xml))
        while (p.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) Unit
        true
    }.getOrDefault(false)

    private fun injection(req: LoadRequest): String {
        val e = epub!!
        val init = buildString {
            append("{\"settings\":").append(jsSettings(settings.value, appSettings.value))
            append(",\"target\":").append(json.encodeToString(LoadTarget.serializer(), req.target))
            append(",\"highlights\":").append(highlightsJson(req.chapter))
            append(",\"anchors\":").append(e.pkg.toc.filter { it.spineIndex == req.chapter && it.fragment != null }
                .joinToString(",", "[", "]") { q(it.fragment!!) })
            append(",\"hasPrev\":").append(req.chapter > 0)
            append(",\"hasNext\":").append(req.chapter < e.pkg.spine.size - 1)
            append("}")
        }.replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
        return "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no\"/>" +
            "<link rel=\"stylesheet\" type=\"text/css\" href=\"https://$BOOK_HOST/__lp/reader.css\"/>" +
            "<script type=\"text/javascript\">window.LP_INIT=$init;</script>" +
            "<script type=\"text/javascript\" src=\"https://$BOOK_HOST/__lp/reader.js\"></script>"
    }

    private fun jsSettings(s: ReaderSettings, a: AppSettings): String {
        fun color(c: Long) = "\"#%06X\"".format(c and 0xFFFFFF)
        val t = s.theme
        val font = s.font.css?.let { q(it) } ?: "null"
        return "{\"paged\":${s.paged},\"textSize\":${s.textSize},\"font\":$font,\"lineSpacing\":${s.lineSpacing}," +
            "\"marginH\":${s.marginPx},\"marginV\":${s.marginPx + 6},\"textAlign\":\"${s.textAlign.name.lowercase()}\"," +
            "\"hyphenate\":${a.hyphenate},\"animations\":${a.pageAnimation}," +
            "\"bg\":${color(t.bg)},\"fg\":${color(t.fg)},\"link\":${t.link?.let(::color) ?: "null"}," +
            "\"forceColors\":${t != ReaderTheme.DAY}}"
    }

    private fun highlightsJson(chapter: Int): String {
        val list = _annotations.value.highlights.filter { it.chapter == chapter }
        return list.joinToString(",", "[", "]") { h ->
            "{\"id\":${q(h.id)},\"start\":${h.start},\"end\":${h.end},\"text\":${q(h.text)},\"color\":${h.color}," +
                "\"underline\":${h.underline},\"note\":${h.note?.let(::q) ?: "null"}}"
        }
    }

    private fun q(s: String) = JsonPrimitive(s).toString()

    // ---------------------------------------------------------------- reading time

    fun onShown() = clock.start(SystemClock.elapsedRealtime())

    fun onLeft() = app.stats.add(bookId, clock.stop(SystemClock.elapsedRealtime()))

    // ---------------------------------------------------------------- bridge messages (JS -> app)

    fun onMessage(type: String, data: String) {
        app.stats.add(bookId, clock.tick(SystemClock.elapsedRealtime()))
        val o = runCatching { json.parseToJsonElement(data) as JsonObject }.getOrNull() ?: JsonObject(emptyMap())
        when (type) {
            "position" -> onPosition(o)
            "anchors" -> {
                anchorOffsets[_state.value.chapter] = o.mapValues { it.value.jsonPrimitive.int }
                _state.update { it.copy(tocIndex = computeTocIndex(it.chapter, it.start)) }
            }
            "nextChapter" -> nextChapter()
            "prevChapter" -> prevChapter()
            "bookEnd" -> _events.tryEmit(ReaderEvent.Toast("Fin du livre"))
            "tap" -> onTap(o["x"]?.jsonPrimitive?.floatOrNull ?: 0.5f)
            "link" -> openLink(
                o["href"]?.jsonPrimitive?.content ?: return,
                o["note"]?.jsonPrimitive?.boolean == true,
                o.box("rect"),
            )
            "selection" -> {
                setChrome(false)
                _state.update {
                    it.copy(
                        toolbar = ToolbarTarget(
                            selection = Selection(o.int("start"), o.int("end"), o["text"]?.jsonPrimitive?.content ?: ""),
                            rect = o.box("rect"),
                        ),
                        footnote = null,
                    )
                }
            }
            "selectionCleared" -> if (_state.value.toolbar?.highlightId == null) _state.update { it.copy(toolbar = null) }
            "highlightClick" -> o["id"]?.jsonPrimitive?.content?.let { id ->
                setChrome(false)
                _state.update { it.copy(toolbar = ToolbarTarget(highlightId = id, rect = o.box("rect")), footnote = null) }
            }
            "image" -> o["src"]?.jsonPrimitive?.content?.let { _events.tryEmit(ReaderEvent.ShowImage(it)) }
        }
    }

    private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.int ?: 0

    private fun JsonObject.box(key: String): Box? = runCatching {
        val r = this[key]?.jsonObject ?: return null
        Box(r.getValue("left").jsonPrimitive.float, r.getValue("top").jsonPrimitive.float,
            r.getValue("right").jsonPrimitive.float, r.getValue("bottom").jsonPrimitive.float)
    }.getOrNull()

    private fun onPosition(o: JsonObject) {
        val chapter = _state.value.chapter
        val start = o.int("start")
        val fraction = o["fraction"]?.jsonPrimitive?.float ?: 0f
        val chapterProgress = o["progress"]?.jsonPrimitive?.float ?: 0f
        val before = weights.take(chapter).sum()
        val bookProgress = ((before + chapterProgress * weights.getOrElse(chapter) { 0 }) / totalWeight.toFloat()).coerceIn(0f, 1f)
        val atEnd = o["atEnd"]?.jsonPrimitive?.boolean == true
        _state.update {
            it.copy(
                page = o.int("page"), pages = o.int("pages").coerceAtLeast(1), start = start, end = o.int("end"),
                chapterProgress = chapterProgress, bookProgress = bookProgress,
                snippet = o["snippet"]?.jsonPrimitive?.content ?: "",
                tocIndex = computeTocIndex(chapter, start),
            )
        }
        val finished = atEnd && chapter == weights.size - 1
        val now = System.currentTimeMillis()
        repo.update(bookId) {
            (if (finished) it.finished(now) else it.started(now)).copy(
                position = ReadingPosition(chapter, start, fraction),
                progress = if (finished) 1f else bookProgress,
                lastReadAt = now,
            )
        }
    }

    // ---------------------------------------------------------------- chrome (menus) & taps

    fun setChrome(visible: Boolean) {
        _state.update { it.copy(chromeVisible = visible) }
        scheduleChromeHide()
    }

    /** Keeps the menus up while a panel is open or the page slider is being dragged. */
    fun setChromeLocked(locked: Boolean) {
        chromeLocked = locked
        scheduleChromeHide()
    }

    private fun scheduleChromeHide() {
        hideChromeJob?.cancel()
        if (!_state.value.chromeVisible || chromeLocked) return
        hideChromeJob = viewModelScope.launch {
            delay(CHROME_AUTO_HIDE_MS)
            if (!chromeLocked) _state.update { it.copy(chromeVisible = false) }
        }
    }

    /** A plain tap on the page: closes popups, turns the page in the side zones if enabled, else toggles the menus. */
    private fun onTap(x: Float) {
        val s = _state.value
        if (s.toolbar != null) { dismissToolbar(); return }
        if (s.footnote != null) { _state.update { it.copy(footnote = null) }; return }
        if (settings.value.paged && !s.chromeVisible && appSettings.value.tapPagination) {
            val now = System.currentTimeMillis()
            if (now - lastTapTurn < 200) return
            if (x <= 0.3f) { lastTapTurn = now; prev(); return }
            if (x >= 0.7f) { lastTapTurn = now; next(); return }
        }
        setChrome(!s.chromeVisible)
    }

    fun dismissFootnote() = _state.update { it.copy(footnote = null) }

    // ---------------------------------------------------------------- navigation

    fun next() { _js.tryEmit("LP.next()") }
    fun prev() { _js.tryEmit("LP.prev()") }

    fun nextChapter() {
        val c = _state.value.chapter
        if (c < _state.value.chapterCount - 1) requestLoad(c + 1, LoadTarget("start"))
        else _events.tryEmit(ReaderEvent.Toast("Fin du livre"))
    }

    fun prevChapter() {
        val c = _state.value.chapter
        if (c > 0) requestLoad(c - 1, LoadTarget("end"))
    }

    /** Page slider: pages of the current chapter, applied live. */
    fun seekPage(p: Int) { _js.tryEmit("LP.goToPage($p)") }

    fun goToToc(entry: TocEntry) {
        pushBack()
        if (entry.spineIndex == _state.value.chapter && entry.fragment != null) _js.tryEmit("LP.goToAnchor(${q(entry.fragment)})")
        else requestLoad(entry.spineIndex, if (entry.fragment != null) LoadTarget("anchor", anchor = entry.fragment) else LoadTarget("start"))
    }

    fun goTo(chapter: Int, offset: Int) {
        pushBack()
        if (chapter == _state.value.chapter) _js.tryEmit("LP.goToOffset($offset)")
        else requestLoad(chapter, LoadTarget("offset", offset = offset))
    }

    /** Text length of each chapter and estimated text offsets of its TOC anchors (for slider previews). */
    private val anchorEstimates = HashMap<Int, Pair<Int, Map<String, Int>>>()

    private fun anchorEstimate(chapter: Int): Pair<Int, Map<String, Int>> = anchorEstimates.getOrPut(chapter) {
        val html = epub?.chapterHtml(chapter) ?: return@getOrPut 0 to emptyMap()
        val total = Html.bodyText(html).length
        val offsets = epub!!.pkg.toc.filter { it.spineIndex == chapter && it.fragment != null }.mapNotNull { e ->
            val f = e.fragment!!
            val at = Regex("\\b(?:id|name)\\s*=\\s*[\"']" + Regex.escape(f) + "[\"']").find(html)?.range?.first ?: return@mapNotNull null
            f to Html.bodyText(html.substring(0, html.lastIndexOf('<', at).coerceAtLeast(0))).length
        }.toMap()
        total to offsets
    }

    /** Section title at a global book fraction (shown while dragging the slider). */
    fun titleAtFraction(f: Float): String {
        if (weights.isEmpty()) return ""
        val target = (f.coerceIn(0f, 1f) * totalWeight).toLong()
        var acc = 0L
        for (i in weights.indices) {
            if (acc + weights[i] > target || i == weights.size - 1) {
                val (total, anchors) = anchorEstimate(i)
                val pos = ((target - acc).toFloat() / weights[i] * total).toInt()
                val toc = _state.value.toc
                return toc.lastOrNull { e ->
                    e.spineIndex == i && (e.fragment == null || (anchors[e.fragment] ?: Int.MAX_VALUE) <= pos)
                }?.title ?: toc.lastOrNull { it.spineIndex < i }?.title ?: chapterTitle(i)
            }
            acc += weights[i]
        }
        return ""
    }

    /** Jumps to a global book fraction (book-wide page slider). */
    fun goToBookFraction(f: Float) {
        if (weights.isEmpty()) return
        val target = (f.coerceIn(0f, 1f) * totalWeight).toLong()
        var acc = 0L
        for (i in weights.indices) {
            if (acc + weights[i] > target || i == weights.size - 1) {
                val inChapter = ((target - acc).toFloat() / weights[i]).coerceIn(0f, 0.999f)
                if (i == _state.value.chapter) seekPage((inChapter * _state.value.pages).toInt())
                else requestLoad(i, LoadTarget("fraction", fraction = inChapter))
                return
            }
            acc += weights[i]
        }
    }

    private fun pushBack() {
        val s = _state.value
        if (s.start < 0) return
        _state.update { it.copy(backStack = (it.backStack + ReadingPosition(s.chapter, s.start)).takeLast(30)) }
    }

    /** Returns to where the reader was before the last jump. False when there is nothing to go back to. */
    fun goBack(): Boolean {
        val r = _state.value.backStack.lastOrNull() ?: return false
        _state.update { it.copy(backStack = it.backStack.dropLast(1)) }
        if (r.chapter == _state.value.chapter) _js.tryEmit("LP.goToOffset(${r.offset})")
        else requestLoad(r.chapter, LoadTarget("offset", offset = r.offset))
        return true
    }

    private fun openLink(href: String, note: Boolean, rect: Box?) {
        val uri = Uri.parse(href)
        if (uri.host != BOOK_HOST) {
            _events.tryEmit(ReaderEvent.OpenExternal(href)); return
        }
        val e = epub ?: return
        val path = (uri.path ?: "").trimStart('/')
        val fragment = uri.fragment
        if (note && fragment != null) {
            val text = runCatching {
                e.read(path)?.let { Html.elementText(replacer.applyToHtml(EpubParser.decodeText(it)), fragment) }
            }.getOrNull()
            if (!text.isNullOrBlank()) {
                _state.update { it.copy(footnote = Footnote(text, rect)) }
                return
            }
        }
        val index = e.pkg.spineIndexOf(path)
        if (index < 0) return
        pushBack()
        if (index == _state.value.chapter) {
            if (fragment != null) _js.tryEmit("LP.goToAnchor(${q(fragment)})")
        } else {
            requestLoad(index, if (fragment != null) LoadTarget("anchor", anchor = fragment) else LoadTarget("start"))
        }
    }

    // ---------------------------------------------------------------- bookmarks

    fun currentBookmark(): Bookmark? {
        val s = _state.value
        return _annotations.value.bookmarks.firstOrNull {
            it.chapter == s.chapter && it.offset >= s.start && (it.offset < s.end || s.end <= s.start)
        }
    }

    fun toggleBookmark() {
        val s = _state.value
        val existing = currentBookmark()
        val a = _annotations.value
        val updated = if (existing != null) a.copy(bookmarks = a.bookmarks - existing)
        else a.copy(bookmarks = (a.bookmarks + Bookmark(
            chapter = s.chapter, offset = s.start, fraction = s.bookProgress,
            chapterTitle = currentSectionTitle(), snippet = s.snippet.take(140),
        )).sortedWith(compareBy({ it.chapter }, { it.offset })))
        saveAnnotations(updated)
    }

    fun deleteBookmark(b: Bookmark) = saveAnnotations(_annotations.value.let { it.copy(bookmarks = it.bookmarks - b) })

    // ---------------------------------------------------------------- highlights (selection toolbar)

    /** Turns the current selection into a highlight (the toolbar then edits that highlight). */
    private fun createFromSelection(transform: (Highlight) -> Highlight): Highlight? {
        val t = _state.value.toolbar ?: return null
        val sel = t.selection ?: return null
        val h = transform(Highlight(chapter = _state.value.chapter, start = sel.start, end = sel.end, text = sel.text, chapterTitle = currentSectionTitle()))
        val a = _annotations.value
        _state.update { it.copy(toolbar = ToolbarTarget(highlightId = h.id, rect = t.rect)) }
        saveAnnotations(a.copy(highlights = (a.highlights + h).sortedWith(compareBy({ it.chapter }, { it.start }))))
        _js.tryEmit("LP.clearSelection()")
        return h
    }

    private fun editActive(transform: (Highlight) -> Highlight) {
        val t = _state.value.toolbar ?: return
        if (t.highlightId != null) updateHighlight(t.highlightId, transform) else createFromSelection(transform)
    }

    fun setColor(color: Int) = editActive { it.copy(color = color) }
    fun toggleUnderline() = editActive { it.copy(underline = !it.underline) }
    fun setNote(note: String?) = editActive { it.copy(note = note?.takeIf { n -> n.isNotBlank() }) }

    fun activeHighlight(): Highlight? = _state.value.toolbar?.highlightId?.let { id -> _annotations.value.highlights.firstOrNull { it.id == id } }

    fun toolbarText(): String = _state.value.toolbar?.let { t -> t.selection?.text ?: activeHighlight()?.text }?.trim().orEmpty()

    fun deleteActiveHighlight() {
        val id = _state.value.toolbar?.highlightId ?: return
        deleteHighlight(id)
        dismissToolbar()
    }

    fun dismissToolbar() {
        _state.update { it.copy(toolbar = null) }
        _js.tryEmit("LP.clearSelection()")
    }

    fun updateHighlight(id: String, transform: (Highlight) -> Highlight) {
        val a = _annotations.value
        saveAnnotations(a.copy(highlights = a.highlights.map { if (it.id == id) transform(it) else it }))
    }

    fun deleteHighlight(id: String) {
        val a = _annotations.value
        saveAnnotations(a.copy(highlights = a.highlights.filter { it.id != id }))
    }

    private fun saveAnnotations(a: Annotations) {
        _annotations.value = a
        repo.saveAnnotations(bookId, a)
        _js.tryEmit("LP.setHighlights(${highlightsJson(_state.value.chapter)})")
    }

    // ---------------------------------------------------------------- search

    fun search(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) { _search.value = SearchState(query); return }
        app.settings.addRecentSearch(q)
        _search.value = SearchState(q, running = true)
        searchJob = viewModelScope.launch(Dispatchers.Default) {
            val e = epub ?: return@launch
            val results = ArrayList<SearchResult>()
            val ql = q.lowercase()
            for (i in e.pkg.spine.indices) {
                val text = chapterText(i) ?: continue
                val lower = text.lowercase()
                var from = 0
                var n = 0
                while (results.size < 1000) {
                    val pos = lower.indexOf(ql, from)
                    if (pos < 0) break
                    results += SearchResult(
                        i, n, sectionTitleAt(i, pos),
                        text.substring((pos - 50).coerceAtLeast(0), pos).replace(WS, " ").trimStart(),
                        text.substring(pos, pos + q.length),
                        text.substring(pos + q.length, (pos + q.length + 70).coerceAtMost(text.length)).replace(WS, " ").trimEnd(),
                    )
                    n++; from = pos + ql.length
                }
                _search.value = SearchState(q, running = true, results = results.toList())
            }
            _search.value = SearchState(q, running = false, results = results, done = true)
        }
    }

    private fun sectionTitleAt(chapter: Int, offset: Int): String {
        val anchors = anchorOffsets[chapter]
        if (anchors != null) {
            val toc = _state.value.toc
            toc.withIndex().lastOrNull { (_, e) ->
                e.spineIndex == chapter && (e.fragment == null || (anchors[e.fragment] ?: Int.MAX_VALUE) <= offset)
            }?.let { return it.value.title }
        }
        return chapterTitle(chapter)
    }

    fun clearSearch() {
        searchJob?.cancel()
        _search.value = SearchState()
    }

    fun openSearchResult(r: SearchResult) {
        pushBack()
        val q = _search.value.query
        if (r.chapter == _state.value.chapter) _js.tryEmit("LP.goToSearch(${q(q)}, ${r.occurrence})")
        else requestLoad(r.chapter, LoadTarget("search", query = q, occurrence = r.occurrence))
    }

    private fun chapterText(i: Int): String? {
        val html = epub?.chapterHtml(i) ?: return null
        return Html.bodyText(replacer.applyToHtml(html))
    }

    // ---------------------------------------------------------------- search & replace rules

    /** Counts matches of [rule] in the original text of the whole book. */
    suspend fun countMatches(rule: ReplaceRule): Pair<Int, Int> = withContext(Dispatchers.Default) {
        val e = epub ?: return@withContext 0 to 0
        var total = 0
        var chapters = 0
        for (i in e.pkg.spine.indices) {
            val html = e.chapterHtml(i) ?: continue
            val n = TextReplacer.count(Html.bodyText(html), rule)
            if (n > 0) { total += n; chapters++ }
        }
        total to chapters
    }

    fun setRules(rules: List<ReplaceRule>) {
        repo.update(bookId) { it.copy(replacements = rules) }
        replacer = TextReplacer(rules)
        _state.update { it.copy(toc = tocWithReplacements()) }
        if (_search.value.query.isNotEmpty()) search(_search.value.query)
        reloadCurrent()
    }

    private fun reloadCurrent() {
        val s = _state.value
        requestLoad(s.chapter, if (s.start >= 0) LoadTarget("offset", offset = s.start) else LoadTarget("start"))
    }

    fun exportModified(out: OutputStream) {
        val e = epub ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { out.use { e.exportWithReplacements(replacer, it) } }.isSuccess
            _events.tryEmit(ReaderEvent.Toast(if (ok) "EPUB modifié exporté" else "Échec de l'export"))
        }
    }

    /** Writes the replacements into the stored EPUB file itself and clears the rules. */
    fun applyRulesPermanently() {
        val e = epub ?: return
        val b = book.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val tmp = File(repo.booksDir, "${b.id}.rewrite.tmp")
            val ok = runCatching {
                tmp.outputStream().use { e.exportWithReplacements(replacer, it) }
                EpubBook(tmp).close() // validate
            }.isSuccess
            if (!ok) { tmp.delete(); _events.tryEmit(ReaderEvent.Toast("Échec de la réécriture")); return@launch }
            e.close()
            repo.replaceFile(b, tmp)
            replacer = TextReplacer(emptyList())
            epub = EpubBook(repo.bookFile(b))
            _state.update { it.copy(toc = tocWithReplacements()) }
            _events.tryEmit(ReaderEvent.Toast("Remplacements appliqués au fichier"))
            reloadCurrent()
        }
    }
}
