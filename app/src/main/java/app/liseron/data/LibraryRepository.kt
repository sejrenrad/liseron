package app.liseron.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import app.liseron.epub.EpubBook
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

data class ScanState(val running: Boolean = false, val found: Int = 0, val imported: Int = 0, val message: String? = null)

@OptIn(FlowPreview::class)
class LibraryRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = context.filesDir
    private val libraryFile = File(dir, "library.json")
    val booksDir = File(dir, "books").apply { mkdirs() }
    private val coversDir = File(dir, "covers").apply { mkdirs() }
    private val annotationsDir = File(dir, "annotations").apply { mkdirs() }
    private val importLock = Mutex()

    private val data = MutableStateFlow(load())
    private val _books = MutableStateFlow(data.value.books)
    val books: StateFlow<List<Book>> = _books.asStateFlow()

    private val _scan = MutableStateFlow(ScanState())
    val scan: StateFlow<ScanState> = _scan.asStateFlow()

    init {
        data.drop(1).onEach { _books.value = it.books }.launchIn(scope)
        data.drop(1).debounce(400).onEach { save(it) }.launchIn(scope)
    }

    private fun load(): LibraryData = runCatching {
        json.decodeFromString<LibraryData>(libraryFile.readText())
    }.getOrElse { LibraryData() }

    private fun save(d: LibraryData) = synchronized(this) {
        val tmp = File(dir, "library.json.tmp")
        tmp.writeText(json.encodeToString(LibraryData.serializer(), d))
        tmp.renameTo(libraryFile)
    }

    /** Persists immediately (called when the app goes to background). */
    fun flush() {
        scope.launch { save(data.value) }
    }

    fun book(id: String): Book? = data.value.books.firstOrNull { it.id == id }
    fun bookFile(book: Book) = File(booksDir, book.fileName)
    fun coverFile(book: Book) = book.coverFile?.let { File(coversDir, it) }

    fun update(id: String, transform: (Book) -> Book) {
        data.update { d -> d.copy(books = d.books.map { if (it.id == id) transform(it) else it }) }
    }

    fun delete(id: String) {
        val b = book(id) ?: return
        data.update { d -> d.copy(books = d.books.filter { it.id != id }, ignored = d.ignored + id) }
        scope.launch {
            bookFile(b).delete()
            coverFile(b)?.delete()
            File(annotationsDir, "$id.json").delete()
        }
    }

    // ---- annotations ----

    fun loadAnnotations(bookId: String): Annotations = runCatching {
        json.decodeFromString<Annotations>(File(annotationsDir, "$bookId.json").readText())
    }.getOrElse { Annotations() }

    fun saveAnnotations(bookId: String, a: Annotations) {
        scope.launch {
            synchronized(annotationsDir) { File(annotationsDir, "$bookId.json").writeText(json.encodeToString(Annotations.serializer(), a)) }
        }
    }

    // ---- import ----

    /** Imports an EPUB from any readable Uri. Returns the (possibly already existing) book. */
    suspend fun import(uri: Uri, fromFolder: Boolean = false): Result<Book> = withContext(Dispatchers.IO) {
        importLock.withLock {
            runCatching {
                val tmp = File(booksDir, "import.tmp")
                val digest = MessageDigest.getInstance("SHA-256")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            digest.update(buf, 0, n)
                            out.write(buf, 0, n)
                        }
                    }
                } ?: error("Impossible d'ouvrir le fichier")
                val id = digest.digest().take(12).joinToString("") { "%02x".format(it) }
                book(id)?.let { existing ->
                    tmp.delete()
                    if (!fromFolder && existing.sourceUri == null) update(id) { it.copy(sourceUri = uri.toString()) }
                    return@runCatching existing
                }
                if (fromFolder && id in data.value.ignored) {
                    tmp.delete(); error("ignored")
                }
                val fileName = "$id.epub"
                val target = File(booksDir, fileName)
                val book = try {
                    EpubBook(tmp).use { epub ->
                        val md = epub.pkg.metadata
                        val coverName = epub.pkg.coverPath?.let { cp ->
                            epub.read(cp)?.let { bytes ->
                                val name = "$id.${cp.substringAfterLast('.', "img").lowercase()}"
                                File(coversDir, name).writeBytes(bytes)
                                name
                            }
                        }
                        Book(
                            id = id,
                            title = md.title ?: displayName(uri)?.substringBeforeLast('.') ?: "Sans titre",
                            authors = md.authors,
                            series = md.series,
                            seriesIndex = md.seriesIndex,
                            description = md.description,
                            language = md.language,
                            publisher = md.publisher,
                            fileName = fileName,
                            sourceUri = uri.toString(),
                            fileSize = tmp.length(),
                            coverFile = coverName,
                        )
                    }
                } catch (e: Exception) {
                    tmp.delete(); throw e
                }
                tmp.renameTo(target)
                data.update { d -> d.copy(books = d.books + book, ignored = d.ignored - id) }
                book
            }
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    /** Replaces the stored file of [book] by [newFile] (used when replacements are applied permanently). */
    fun replaceFile(book: Book, newFile: File) {
        val target = bookFile(book)
        newFile.copyTo(target, overwrite = true)
        newFile.delete()
        update(book.id) { it.copy(fileSize = target.length(), replacements = emptyList()) }
    }

    // ---- folder scanning (Storage Access Framework trees) ----

    /**
     * Imports the EPUBs found in [folders] (and on the whole storage with [scanAll]). With
     * [organizeTo], the EPUBs of [folders] are then moved into that folder (see [organize]).
     */
    fun scanFolders(folders: List<String>, organizeTo: String? = null, scanAll: Boolean = false) {
        if (_scan.value.running || (folders.isEmpty() && !scanAll)) return
        scope.launch {
            _scan.value = ScanState(running = true)
            var imported = 0
            val known = data.value.books.mapNotNull { it.sourceUri }.flatMap { listOfNotNull(it, pathKeyOf(it)) }.toHashSet()
            val sources = folders.flatMap { folder ->
                runCatching { listFolder(folder) }.getOrElse { Log.w("Library", "scan failed for $folder", it); emptyList() }
            } + if (scanAll && StorageAccess.isGranted(context)) {
                StorageAccess.storageRoots(context).flatMap { StorageAccess.findEpubs(it) }.map(::fileEpub)
            } else emptyList()
            val files = sources.distinctBy { it.key }
            _scan.value = ScanState(true, files.size, 0)
            for (f in files) {
                if (f.uri.toString() in known || f.key in known) continue
                val before = data.value.books.size
                import(f.uri, fromFolder = true)
                if (data.value.books.size > before) imported++
                _scan.value = ScanState(true, files.size, imported)
            }
            val moved = organizeTo?.let { moveFound(it, folders) }
            val parts = listOfNotNull(
                if (imported > 0) "$imported livre(s) ajouté(s)" else "Bibliothèque à jour (${files.size} fichier(s) EPUB)",
                moved?.takeIf { it.first > 0 || it.second > 0 }?.let(::organizeSummary),
            )
            _scan.value = ScanState(false, files.size, imported, parts.joinToString(" · "))
        }
    }

    /** Moves every EPUB found in [folders] into the [destination] folder. */
    fun organize(destination: String, folders: List<String>) {
        if (_scan.value.running) return
        scope.launch {
            _scan.value = ScanState(running = true)
            val result = moveFound(destination, folders)
            _scan.value = ScanState(false, message = if (result.first == 0 && result.second == 0) "Aucun EPUB à ranger" else organizeSummary(result))
        }
    }

    private fun organizeSummary(r: Pair<Int, Int>) =
        "${r.first} EPUB rangé(s)" + if (r.second > 0) ", ${r.second} impossible(s) (réajoutez le dossier pour autoriser l'écriture)" else ""

    /** Returns (moved, failed). Only the listed [folders] are emptied, never the rest of the storage. */
    private fun moveFound(destination: String, folders: List<String>): Pair<Int, Int> {
        val resolver = context.contentResolver
        val granted = StorageAccess.isGranted(context)
        val destDir = StorageAccess.folderFile(destination)?.takeIf { granted && it.isDirectory }
        val destUri = Uri.parse(destination)
        val destDoc = if (destUri.scheme == "content") runCatching {
            DocumentsContract.buildDocumentUriUsingTree(destUri, DocumentsContract.getTreeDocumentId(destUri))
        }.getOrNull() else null
        // Same kind of key as FoundEpub.key: a real path whenever the folder maps to one.
        val destKey = StorageAccess.folderFile(destination)?.absolutePath ?: destDoc?.let { DocumentsContract.getDocumentId(it) }
        var moved = 0
        var failed = 0
        val seen = HashSet<String>()
        for (folder in folders) {
            if (folder == destination) continue
            for (f in runCatching { listFolder(folder) }.getOrElse { emptyList() }) {
                if (!seen.add(f.key)) continue
                if (destKey != null && (f.key.startsWith("$destKey/") || f.parentKey == destKey)) continue
                val source = f.file ?: StorageAccess.folderFile(f.uri.toString())?.takeIf { granted && it.isFile }
                val newUri = when {
                    source != null && destDir != null -> moveFile(source, destDir)?.let(Uri::fromFile)
                    f.file != null && destDoc != null -> copyFileToTree(f.file, f.name, destDoc)
                    f.file == null && destDoc != null ->
                        runCatching { DocumentsContract.moveDocument(resolver, f.uri, f.parent, destDoc) }.getOrNull()
                            ?: copyThenDelete(f, destDoc)
                    else -> null
                }
                if (newUri == null) { failed++; continue }
                moved++
                val old = f.uri.toString()
                data.update { d ->
                    d.copy(books = d.books.map {
                        if (it.sourceUri == old || (it.sourceUri != null && pathKeyOf(it.sourceUri) == f.key)) it.copy(sourceUri = newUri.toString()) else it
                    })
                }
            }
        }
        return moved to failed
    }

    /** Moves a file into [dir] (renaming "x (1).epub" on clashes); copy + delete across volumes. */
    private fun moveFile(source: File, dir: File): File? {
        val base = source.nameWithoutExtension
        val ext = source.extension.let { if (it.isEmpty()) "" else ".$it" }
        var target = File(dir, source.name)
        var n = 1
        while (target.exists()) target = File(dir, "$base (${n++})$ext")
        if (source.renameTo(target)) return target
        return runCatching {
            source.copyTo(target)
            if (source.delete()) target else { target.delete(); null }
        }.getOrNull()
    }

    private fun copyFileToTree(source: File, name: String, destDoc: Uri): Uri? = runCatching {
        val resolver = context.contentResolver
        val target = DocumentsContract.createDocument(resolver, destDoc, "application/epub+zip", name) ?: return null
        val copied = runCatching { source.inputStream().use { i -> resolver.openOutputStream(target)!!.use { o -> i.copyTo(o) } } }.isSuccess
        if (copied && source.delete()) target else {
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            null
        }
    }.getOrNull()

    /** Fallback when the provider can't move across folders: copy, then delete the original. */
    private fun copyThenDelete(f: FoundEpub, destDoc: Uri): Uri? = runCatching {
        val resolver = context.contentResolver
        val target = DocumentsContract.createDocument(resolver, destDoc, "application/epub+zip", f.name) ?: return null
        val copied = runCatching {
            resolver.openInputStream(f.uri)!!.use { i -> resolver.openOutputStream(target)!!.use { o -> i.copyTo(o) } }
        }.isSuccess
        if (copied && runCatching { DocumentsContract.deleteDocument(resolver, f.uri) }.getOrDefault(false)) target
        else {
            // Never leave a duplicate behind: undo the copy.
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            null
        }
    }.getOrNull()

    fun clearScanMessage() = _scan.update { it.copy(message = null) }

    /**
     * An EPUB found while scanning. [key] identifies the underlying file whatever the access path
     * (picked folder or file path), so the same file is never handled twice.
     */
    private data class FoundEpub(
        val uri: Uri, val parent: Uri, val name: String, val key: String, val parentKey: String, val file: File? = null,
    )

    private fun fileEpub(file: File) = FoundEpub(
        Uri.fromFile(file), Uri.fromFile(file.parentFile), file.name, file.absolutePath, file.parent.orEmpty(), file,
    )

    /** Real path of a file:// or external-storage document URI, when it has one. */
    private fun pathKeyOf(uri: String): String? = runCatching {
        val u = Uri.parse(uri)
        when {
            u.scheme == "file" -> u.path
            u.authority == "com.android.externalstorage.documents" -> docIdToPath(DocumentsContract.getDocumentId(u))
            else -> null
        }
    }.getOrNull()

    private fun docIdToPath(docId: String): String {
        val volume = docId.substringBefore(':')
        val path = docId.substringAfter(':', "")
        val root = if (volume == "primary") android.os.Environment.getExternalStorageDirectory().absolutePath else "/storage/$volume"
        return if (path.isEmpty()) root else "$root/$path"
    }

    private fun listFolder(folder: String): List<FoundEpub> {
        val uri = Uri.parse(folder)
        if (uri.scheme == "file") {
            val dir = uri.path?.let(::File) ?: return emptyList()
            return StorageAccess.findEpubs(dir).map(::fileEpub)
        }
        return listEpubs(uri)
    }

    private fun listEpubs(tree: Uri): List<FoundEpub> {
        val out = mutableListOf<FoundEpub>()
        val resolver = context.contentResolver
        val external = tree.authority == "com.android.externalstorage.documents"
        val stack = ArrayDeque<String>().apply { add(DocumentsContract.getTreeDocumentId(tree)) }
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        while (stack.isNotEmpty()) {
            val docId = stack.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            resolver.query(children, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: ""
                    val mime = c.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) stack.add(id)
                    else if (name.endsWith(".epub", true) || mime == "application/epub+zip") {
                        out += FoundEpub(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, id),
                            parent = DocumentsContract.buildDocumentUriUsingTree(tree, docId),
                            name = name,
                            key = if (external) docIdToPath(id) else id,
                            parentKey = if (external) docIdToPath(docId) else docId,
                        )
                    }
                }
            }
        }
        return out
    }
}
