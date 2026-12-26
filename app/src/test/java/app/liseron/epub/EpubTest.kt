package app.liseron.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class EpubTest {

    private fun writeEpub(files: Map<String, String>): File {
        val f = File.createTempFile("test", ".epub")
        ZipOutputStream(f.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("mimetype")); z.write("application/epub+zip".toByteArray()); z.closeEntry()
            files.forEach { (name, content) -> z.putNextEntry(ZipEntry(name)); z.write(content.toByteArray()); z.closeEntry() }
        }
        return f
    }

    private val container = """<?xml version="1.0"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>"""

    private val opf3 = """<?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>Le Livre&nbsp;Test</dc:title>
            <dc:creator id="c1">Jane Doe</dc:creator>
            <dc:creator id="c2">Ed Itor</dc:creator>
            <meta refines="#c2" property="role">edt</meta>
            <dc:language>fr</dc:language>
            <dc:description>&lt;p&gt;Une &lt;b&gt;histoire&lt;/b&gt;&lt;/p&gt;</dc:description>
            <meta property="belongs-to-collection" id="s">La Saga</meta>
            <meta refines="#s" property="group-position">2</meta>
          </metadata>
          <manifest>
            <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
            <item id="c1" href="Text/ch%201.xhtml" media-type="application/xhtml+xml"/>
            <item id="c2" href="Text/ch2.xhtml" media-type="application/xhtml+xml"/>
            <item id="img" href="Images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>
          </manifest>
          <spine><itemref idref="c1"/><itemref idref="c2"/></spine>
        </package>"""

    private val nav = """<?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE html>
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
          <nav epub:type="landmarks"><ol><li><a href="Text/ch2.xhtml">Wrong</a></li></ol></nav>
          <nav epub:type="toc"><ol>
            <li><a href="Text/ch%201.xhtml">Chapitre&nbsp;1</a>
              <ol><li><a href="Text/ch%201.xhtml#s2">Partie 2</a></li></ol></li>
            <li><a href="Text/ch2.xhtml">Chapitre 2</a></li>
          </ol></nav></body></html>"""

    private val ch1 = """<?xml version="1.0" encoding="UTF-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml"><head><title>John</title><style>p.John{}</style></head>
        <body><p class="John">John said: &laquo;JOHN!&raquo; Johnny &amp; john.</p><script>var John=1;</script></body></html>"""

    @Test fun parsesEpub3() {
        val f = writeEpub(mapOf(
            "META-INF/container.xml" to container,
            "OEBPS/content.opf" to opf3,
            "OEBPS/nav.xhtml" to nav,
            "OEBPS/Text/ch 1.xhtml" to ch1,
            "OEBPS/Text/ch2.xhtml" to "<html><body><p>Two</p></body></html>",
            "OEBPS/Images/cover.jpg" to "jpg",
        ))
        EpubBook(f).use { b ->
            val p = b.pkg
            assertEquals("Le Livre Test", p.metadata.title)
            assertEquals(listOf("Jane Doe"), p.metadata.authors)
            assertEquals("Une histoire", p.metadata.description)
            assertEquals("La Saga", p.metadata.series)
            assertEquals(2f, p.metadata.seriesIndex)
            assertEquals(listOf("OEBPS/Text/ch 1.xhtml", "OEBPS/Text/ch2.xhtml"), p.spine.map { it.path })
            assertEquals("OEBPS/Images/cover.jpg", p.coverPath)
            assertEquals(listOf("Chapitre 1", "Partie 2", "Chapitre 2"), p.toc.map { it.title })
            assertEquals(listOf(0, 1, 0), p.toc.map { it.depth })
            assertEquals("s2", p.toc[1].fragment)
            assertNotNull(b.chapterHtml(0))
        }
    }

    @Test fun parsesNcxFallback() {
        val opf2 = """<package xmlns="http://www.idpf.org/2007/opf" version="2.0">
            <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
              <dc:title>Old</dc:title><dc:creator opf:role="aut">A. Uthor</dc:creator>
              <meta name="calibre:series" content="Cycle"/><meta name="calibre:series_index" content="3.0"/>
              <meta name="cover" content="cov"/>
            </metadata>
            <manifest>
              <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
              <item id="a" href="a.html" media-type="application/xhtml+xml"/>
              <item id="cov" href="img/c.png" media-type="image/png"/>
            </manifest>
            <spine toc="ncx"><itemref idref="a"/></spine></package>"""
        val ncx = """<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/"><navMap>
            <navPoint id="n1"><navLabel><text>Début</text></navLabel><content src="a.html"/>
              <navPoint id="n2"><navLabel><text>Sous</text></navLabel><content src="a.html#x"/></navPoint>
            </navPoint></navMap></ncx>"""
        val f = writeEpub(mapOf(
            "META-INF/container.xml" to container.replace("OEBPS/content.opf", "content.opf"),
            "content.opf" to opf2, "toc.ncx" to ncx, "a.html" to "<p>x</p>",
        ))
        EpubBook(f).use { b ->
            assertEquals("Old", b.pkg.metadata.title)
            assertEquals(listOf("A. Uthor"), b.pkg.metadata.authors)
            assertEquals("Cycle", b.pkg.metadata.series)
            assertEquals(3f, b.pkg.metadata.seriesIndex)
            assertEquals("img/c.png", b.pkg.coverPath)
            assertEquals(listOf("Début" to 0, "Sous" to 1), b.pkg.toc.map { it.title to it.depth })
        }
    }

    @Test fun replacesOnlyBodyText() {
        val r = TextReplacer(listOf(ReplaceRule(find = "John", replace = "Martin")))
        val out = r.applyToHtml(ch1)
        assertTrue(out.contains("<title>John</title>"))
        assertTrue(out.contains("p.John{}"))
        assertTrue(out.contains("class=\"John\""))
        assertTrue(out.contains("var John=1;"))
        assertTrue(out.contains("Martin said: «MARTIN!» Johnny &amp; Martin."))
        assertEquals("Martin said: «MARTIN!» Johnny & Martin.", Html.bodyText(out).trim())
    }

    @Test fun replacerOptions() {
        fun rep(text: String, vararg rules: ReplaceRule) = TextReplacer(rules.toList()).apply(text)
        assertEquals("Martin et Johnny", rep("John et Johnny", ReplaceRule(find = "John", replace = "Martin")))
        assertEquals("Martin et Martinny", rep("John et Johnny", ReplaceRule(find = "John", replace = "Martin", wholeWord = false)))
        assertEquals("Martin et john", rep("John et john", ReplaceRule(find = "John", replace = "Martin", matchCase = true)))
        assertEquals("martin", rep("john", ReplaceRule(find = "John", replace = "martin")))
        assertEquals("Élodie aime Zoé", rep("Zoé aime Élodie",
            ReplaceRule(find = "Zoé", replace = "Élodie"), ReplaceRule(find = "Élodie", replace = "Zoé")))
        assertEquals("Mr Smith", rep("John Smith", ReplaceRule(find = "John", replace = "X"), ReplaceRule(find = "John Smith", replace = "Mr Smith")))
        assertEquals("a+b", rep("a.b", ReplaceRule(find = ".", replace = "+", wholeWord = false)))
        assertEquals("John", rep("John", ReplaceRule(find = "John", replace = "Martin", enabled = false)))
        assertEquals(3, TextReplacer.count("John, JOHN, john, Johnny", ReplaceRule(find = "john", replace = "")))
    }

    @Test fun exportAppliesReplacements() {
        val f = writeEpub(mapOf(
            "META-INF/container.xml" to container,
            "OEBPS/content.opf" to opf3,
            "OEBPS/nav.xhtml" to nav,
            "OEBPS/Text/ch 1.xhtml" to ch1,
            "OEBPS/Text/ch2.xhtml" to "<html><body><p>John</p></body></html>",
            "OEBPS/Images/cover.jpg" to "jpg",
        ))
        val out = File.createTempFile("out", ".epub")
        EpubBook(f).use { it.exportWithReplacements(TextReplacer(listOf(ReplaceRule(find = "John", replace = "Martin"))), out.outputStream()) }
        ZipFile(out).use { z ->
            val first = z.entries().nextElement()
            assertEquals("mimetype", first.name)
            assertEquals(ZipEntry.STORED, first.method)
            val ch2 = z.getInputStream(z.getEntry("OEBPS/Text/ch2.xhtml")).readBytes().decodeToString()
            assertTrue(ch2.contains("<p>Martin</p>"))
            assertFalse(ch2.contains("John"))
        }
        EpubBook(out).use { assertEquals(2, it.pkg.spine.size) }
    }

    @Test fun footnoteText() {
        val html = "<body><p>Texte<a href='#n1'>1</a></p><aside id=\"n1\"><p>Une <i>note</i>&nbsp;ici.</p><div><div>x</div></div></aside>" +
            "<p><a id='n2'/>Deuxième note.</p></body>"
        assertEquals("Une note\u00A0ici.\nx", Html.elementText(html, "n1"))
        assertEquals("Deuxième note.", Html.elementText(html, "n2"))
        assertEquals(null, Html.elementText(html, "absent"))
    }

    @Test fun htmlHelpers() {
        assertEquals(96, "nbsp".let { Html.ENTITIES.values.count { it in 160..255 } })
        assertEquals("a b é —", Html.decodeEntities("a&nbsp;b &eacute; &#x2014;"))
        assertEquals("&#160;&amp;", Html.numericEntities("&nbsp;&amp;"))
        assertEquals("OEBPS/img/a b.png", EpubParser.resolve("OEBPS/Text", "../img/a%20b.png"))
        assertEquals("x/é.html", EpubParser.resolve("x", "%C3%A9.html"))
        val injected = Html.injectHead("<html><head><title>t</title></head><body/></html>", "<X/>")
        assertEquals("<html><head><title>t</title><X/></head><body/></html>", injected)
        assertEquals("<html><head><X/></head><body/></html>", Html.injectHead("<html><body/></html>", "<X/>"))
    }
}
