package app.liseron.epub

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/** Random access to the files of an EPUB (normally a zip). Paths are zip entry names. */
interface EpubContainer {
    fun read(path: String): ByteArray?
    fun size(path: String): Long
}

data class ManifestItem(val id: String, val path: String, val mediaType: String, val properties: Set<String>)

data class SpineItem(val path: String, val mediaType: String, val size: Long)

data class TocEntry(val title: String, val path: String, val fragment: String?, val depth: Int, val spineIndex: Int)

data class EpubMetadata(
    val title: String?,
    val authors: List<String>,
    val description: String?,
    val language: String?,
    val publisher: String?,
    val series: String?,
    val seriesIndex: Float?,
)

data class EpubPackage(
    val opfPath: String,
    val metadata: EpubMetadata,
    val manifest: Map<String, ManifestItem>,
    val spine: List<SpineItem>,
    val toc: List<TocEntry>,
    val coverPath: String?,
    /** Paths of the documents holding navigation labels (NCX), to rewrite on export. */
    val ncxPath: String?,
) {
    private val byPath = manifest.values.associateBy { it.path }
    private val spineIndexByPath = spine.withIndex().associate { it.value.path to it.index }

    fun mediaType(path: String): String? = byPath[path]?.mediaType
    fun spineIndexOf(path: String): Int = spineIndexByPath[path] ?: -1

    /** Title for a spine item: the first TOC entry pointing into it, if any. */
    fun chapterTitle(index: Int): String? = toc.firstOrNull { it.spineIndex == index }?.title
}

class EpubException(message: String) : Exception(message)

object EpubParser {

    private const val OPS_NS = "http://www.idpf.org/2007/ops"

    fun parse(c: EpubContainer): EpubPackage {
        val container = c.read("META-INF/container.xml")?.let(::parseXml)
            ?: throw EpubException("META-INF/container.xml introuvable")
        val opfPath = container.descendants("rootfile")
            .firstOrNull { it.getAttribute("media-type").ifEmpty { "application/oebps-package+xml" } == "application/oebps-package+xml" }
            ?.getAttribute("full-path")?.let { resolve("", it) }
            ?: throw EpubException("Aucun fichier OPF déclaré")
        val opf = c.read(opfPath)?.let(::parseXml) ?: throw EpubException("OPF introuvable : $opfPath")
        val base = dirOf(opfPath)

        val manifest = LinkedHashMap<String, ManifestItem>()
        opf.descendants("item").forEach { e ->
            val id = e.getAttribute("id")
            val href = e.getAttribute("href")
            if (href.isEmpty()) return@forEach
            manifest[id] = ManifestItem(
                id = id,
                path = resolve(base, href.substringBefore('#')),
                mediaType = e.getAttribute("media-type").lowercase(),
                properties = e.getAttribute("properties").split(' ').filter { it.isNotBlank() }.toSet(),
            )
        }

        val spineEl = opf.descendants("spine").firstOrNull()
        val spine = spineEl?.descendants("itemref").orEmpty().mapNotNull { ref ->
            manifest[ref.getAttribute("idref")]?.let { SpineItem(it.path, it.mediaType, c.size(it.path).coerceAtLeast(1)) }
        }.distinctBy { it.path }
        if (spine.isEmpty()) throw EpubException("Le livre ne contient aucun chapitre")
        val spineIndex = spine.withIndex().associate { it.value.path to it.index }

        val metadata = parseMetadata(opf)

        val navItem = manifest.values.firstOrNull { "nav" in it.properties }
        val ncxItem = spineEl?.getAttribute("toc")?.takeIf { it.isNotEmpty() }?.let { manifest[it] }
            ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }

        var toc = emptyList<TocEntry>()
        if (navItem != null) toc = runCatching { parseNav(c, navItem.path, spineIndex) }.getOrDefault(emptyList())
        if (toc.isEmpty() && ncxItem != null) toc = runCatching { parseNcx(c, ncxItem.path, spineIndex) }.getOrDefault(emptyList())
        if (toc.isEmpty()) toc = spine.mapIndexed { i, s -> TocEntry("Section ${i + 1}", s.path, null, 0, i) }

        return EpubPackage(opfPath, metadata, manifest, spine, toc, findCover(opf, manifest), ncxItem?.path)
    }

    private fun parseMetadata(opf: Document): EpubMetadata {
        val md = opf.descendants("metadata").firstOrNull()
        fun dc(name: String) = md?.descendants(name).orEmpty()
        val metas = md?.descendants("meta").orEmpty()

        val creators = dc("creator")
        val refinedRoles = metas.filter { it.getAttribute("property") == "role" }
            .associate { it.getAttribute("refines").removePrefix("#") to it.text() }
        val authors = creators.filter { e ->
            val role = e.attributeLocal("role") ?: refinedRoles[e.getAttribute("id")]
            role == null || role == "aut"
        }.ifEmpty { creators }.map { it.text() }.filter { it.isNotEmpty() }.distinct()

        var series = metas.firstOrNull { it.getAttribute("name") == "calibre:series" }?.getAttribute("content")
        var seriesIndex = metas.firstOrNull { it.getAttribute("name") == "calibre:series_index" }
            ?.getAttribute("content")?.toFloatOrNull()
        if (series.isNullOrBlank()) {
            metas.firstOrNull { it.getAttribute("property") == "belongs-to-collection" }?.let { coll ->
                series = coll.text()
                val id = coll.getAttribute("id")
                seriesIndex = metas.firstOrNull { it.getAttribute("refines") == "#$id" && it.getAttribute("property") == "group-position" }
                    ?.text()?.toFloatOrNull()
            }
        }

        return EpubMetadata(
            title = dc("title").firstOrNull()?.text()?.takeIf { it.isNotEmpty() },
            authors = authors,
            description = dc("description").firstOrNull()?.text()?.let { Html.collapseWhitespace(stripTags(it)) }?.takeIf { it.isNotEmpty() },
            language = dc("language").firstOrNull()?.text()?.takeIf { it.isNotEmpty() },
            publisher = dc("publisher").firstOrNull()?.text()?.takeIf { it.isNotEmpty() },
            series = series?.takeIf { it.isNotBlank() },
            seriesIndex = seriesIndex,
        )
    }

    private fun findCover(opf: Document, manifest: Map<String, ManifestItem>): String? {
        manifest.values.firstOrNull { "cover-image" in it.properties }?.let { return it.path }
        val metaCover = opf.descendants("meta").firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
        if (!metaCover.isNullOrEmpty()) {
            manifest[metaCover]?.takeIf { it.mediaType.startsWith("image/") }?.let { return it.path }
            manifest.values.firstOrNull { it.path.endsWith(metaCover) && it.mediaType.startsWith("image/") }?.let { return it.path }
        }
        return manifest.values.firstOrNull {
            it.mediaType.startsWith("image/") && (it.id.contains("cover", true) || it.path.substringAfterLast('/').contains("cover", true))
        }?.path
    }

    private fun parseNav(c: EpubContainer, path: String, spineIndex: Map<String, Int>): List<TocEntry> {
        val doc = c.read(path)?.let(::parseXml) ?: return emptyList()
        val navs = doc.descendants("nav")
        val nav = navs.firstOrNull { n ->
            val t = n.getAttributeNS(OPS_NS, "type").ifEmpty { n.attributeLocal("type").orEmpty() }
            t.split(' ').contains("toc")
        } ?: navs.firstOrNull() ?: return emptyList()
        val out = mutableListOf<TocEntry>()
        val base = dirOf(path)
        fun walkList(ol: Element, depth: Int) {
            ol.childElements("li").forEach { li ->
                val link = li.childElements().firstOrNull { it.localName() == "a" || it.localName() == "span" }
                val href = link?.getAttribute("href").orEmpty()
                val title = link?.text().orEmpty()
                if (href.isNotEmpty() && title.isNotEmpty()) addEntry(out, base, href, title, depth, spineIndex)
                li.childElements().filter { it.localName() == "ol" || it.localName() == "ul" }.forEach { walkList(it, depth + 1) }
            }
        }
        nav.childElements().filter { it.localName() == "ol" || it.localName() == "ul" }.forEach { walkList(it, 0) }
        return out
    }

    private fun parseNcx(c: EpubContainer, path: String, spineIndex: Map<String, Int>): List<TocEntry> {
        val doc = c.read(path)?.let(::parseXml) ?: return emptyList()
        val navMap = doc.descendants("navMap").firstOrNull() ?: return emptyList()
        val out = mutableListOf<TocEntry>()
        val base = dirOf(path)
        fun walk(parent: Element, depth: Int) {
            parent.childElements("navPoint").forEach { p ->
                val title = p.childElements("navLabel").firstOrNull()?.text().orEmpty()
                val src = p.childElements("content").firstOrNull()?.getAttribute("src").orEmpty()
                if (src.isNotEmpty()) addEntry(out, base, src, title.ifEmpty { "—" }, depth, spineIndex)
                walk(p, depth + 1)
            }
        }
        walk(navMap, 0)
        return out
    }

    private fun addEntry(out: MutableList<TocEntry>, base: String, href: String, title: String, depth: Int, spineIndex: Map<String, Int>) {
        if (href.contains("://")) return
        val target = resolve(base, href.substringBefore('#'))
        val idx = spineIndex[target] ?: return
        out += TocEntry(title, target, href.substringAfter('#', "").ifEmpty { null }, depth, idx)
    }

    // ---- XML helpers ----

    fun parseXml(bytes: ByteArray): Document {
        val text = decodeText(bytes)
        val cleaned = Html.numericEntities(text.replace(DOCTYPE, ""))
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        f.isValidating = false
        runCatching { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        return f.newDocumentBuilder().parse(InputSource(StringReader(cleaned)))
    }

    private val DOCTYPE = Regex("<!DOCTYPE[^>\\[]*(\\[[\\s\\S]*?])?\\s*>", RegexOption.IGNORE_CASE)

    fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, Charsets.UTF_16)
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, Charsets.UTF_16)
        val s = String(bytes, Charsets.UTF_8)
        return if (s.startsWith('﻿')) s.substring(1) else s
    }

    private fun stripTags(s: String) = Html.decodeEntities(s.replace(Regex("<[^>]*>"), " "))

    private fun Node.localName(): String = (localName ?: nodeName).substringAfter(':')

    private fun Node.descendants(name: String): List<Element> {
        val list = when (this) {
            is Document -> getElementsByTagNameNS("*", name)
            is Element -> getElementsByTagNameNS("*", name)
            else -> return emptyList()
        }
        return (0 until list.length).map { list.item(it) as Element }
    }

    private fun Element.childElements(name: String? = null): List<Element> {
        val out = mutableListOf<Element>()
        var n = firstChild
        while (n != null) {
            if (n is Element && (name == null || n.localName() == name)) out += n
            n = n.nextSibling
        }
        return out
    }

    private fun Element.text(): String = Html.collapseWhitespace(textContent ?: "")

    private fun Element.attributeLocal(name: String): String? {
        val attrs = attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.localName() == name) return a.nodeValue
        }
        return null
    }

    // ---- paths ----

    fun dirOf(path: String): String = path.substringBeforeLast('/', "")

    /** Resolves a (percent-encoded) relative href against a directory inside the zip. */
    fun resolve(baseDir: String, href: String): String {
        val decoded = percentDecode(href)
        val parts = ArrayList<String>()
        val combined = if (decoded.startsWith("/")) decoded else if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
        for (seg in combined.split('/')) {
            when (seg) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts += seg
            }
        }
        return parts.joinToString("/")
    }

    fun percentDecode(s: String): String {
        if ('%' !in s) return s
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '%' && i + 2 < s.length) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { out.write(v); i += 3; continue }
            }
            val next = s.indexOf('%', i + 1).let { if (it < 0) s.length else it }
            out.write(s.substring(i, next).toByteArray(Charsets.UTF_8))
            i = next
        }
        return out.toString("UTF-8")
    }
}
