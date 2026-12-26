package app.liseron.epub

import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** An opened EPUB file. Reads are thread-safe (ZipFile synchronizes internally). */
class EpubBook(val file: File) : Closeable, EpubContainer {

    private val zip = ZipFile(file)
    private val entries: Map<String, ZipEntry>
    private val lowerCase: Map<String, ZipEntry>

    init {
        val all = zip.entries().asSequence().filter { !it.isDirectory }.toList()
        entries = all.associateBy { it.name }
        lowerCase = all.associateBy { it.name.lowercase() }
    }

    val pkg: EpubPackage = try {
        EpubParser.parse(this)
    } catch (e: Exception) {
        zip.close(); throw e
    }

    private fun entry(path: String) = entries[path] ?: lowerCase[path.lowercase()]

    override fun read(path: String): ByteArray? = entry(path)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }

    override fun size(path: String): Long = entry(path)?.size ?: 0L

    fun chapterHtml(index: Int): String? = read(pkg.spine[index].path)?.let(EpubParser::decodeText)

    fun isHtml(path: String): Boolean {
        val mt = pkg.mediaType(path)
        if (mt != null) return mt == "application/xhtml+xml" || mt == "text/html"
        val ext = path.substringAfterLast('.').lowercase()
        return ext == "xhtml" || ext == "html" || ext == "htm"
    }

    fun mimeType(path: String): String = pkg.mediaType(path) ?: when (path.substringAfterLast('.').lowercase()) {
        "xhtml", "xht" -> "application/xhtml+xml"
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "webp" -> "image/webp"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "js" -> "text/javascript"
        else -> "application/octet-stream"
    }

    /**
     * Writes a copy of this EPUB with [replacer] applied to the text of every (X)HTML
     * document and to the NCX labels. The mimetype entry stays first and uncompressed.
     */
    fun exportWithReplacements(replacer: TextReplacer, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { zos ->
            val mimetype = "application/epub+zip".toByteArray()
            zos.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                compressedSize = mimetype.size.toLong()
                crc = CRC32().apply { update(mimetype) }.value
            })
            zos.write(mimetype)
            zos.closeEntry()
            for (e in zip.entries()) {
                if (e.isDirectory || e.name == "mimetype") continue
                var bytes = zip.getInputStream(e).use { it.readBytes() }
                if (isHtml(e.name)) {
                    val html = EpubParser.decodeText(bytes)
                    val replaced = replacer.applyToHtml(html)
                    if (replaced !== html) bytes = replaced.toByteArray(Charsets.UTF_8)
                } else if (e.name == pkg.ncxPath) {
                    val xml = EpubParser.decodeText(bytes)
                    val replaced = replaceNcxLabels(xml, replacer)
                    if (replaced !== xml) bytes = replaced.toByteArray(Charsets.UTF_8)
                }
                zos.putNextEntry(ZipEntry(e.name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    private fun replaceNcxLabels(xml: String, replacer: TextReplacer): String =
        Regex("(<(?:\\w+:)?text>)([^<]*)(</(?:\\w+:)?text>)").replace(xml) { m ->
            val decoded = Html.decodeEntities(m.groupValues[2])
            val r = replacer.applyOrNull(decoded) ?: return@replace m.value
            m.groupValues[1] + Html.escapeText(r) + m.groupValues[3]
        }

    override fun close() = zip.close()
}
