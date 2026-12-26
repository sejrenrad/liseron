package app.liseron.epub

/**
 * Lightweight HTML/XHTML helpers. EPUB content is processed as text so that the
 * markup is preserved byte-for-byte except where text actually changes.
 */
object Html {

    private val LATIN1 = (
        "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr " +
            "deg plusmn sup2 sup3 acute micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest " +
            "Agrave Aacute Acirc Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml " +
            "ETH Ntilde Ograve Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig " +
            "agrave aacute acirc atilde auml aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml " +
            "eth ntilde ograve oacute ocirc otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml"
        ).split(' ')

    val ENTITIES: Map<String, Int> = buildMap {
        LATIN1.forEachIndexed { i, name -> put(name, 160 + i) }
        put("amp", '&'.code); put("lt", '<'.code); put("gt", '>'.code)
        put("quot", '"'.code); put("apos", '\''.code)
        put("OElig", 338); put("oelig", 339); put("Scaron", 352); put("scaron", 353); put("Yuml", 376)
        put("fnof", 402); put("circ", 710); put("tilde", 732)
        put("ensp", 8194); put("emsp", 8195); put("thinsp", 8201); put("zwnj", 8204); put("zwj", 8205)
        put("lrm", 8206); put("rlm", 8207); put("ndash", 8211); put("mdash", 8212)
        put("lsquo", 8216); put("rsquo", 8217); put("sbquo", 8218)
        put("ldquo", 8220); put("rdquo", 8221); put("bdquo", 8222)
        put("dagger", 8224); put("Dagger", 8225); put("bull", 8226); put("hellip", 8230)
        put("permil", 8240); put("prime", 8242); put("Prime", 8243)
        put("lsaquo", 8249); put("rsaquo", 8250); put("euro", 8364); put("trade", 8482)
        put("larr", 8592); put("uarr", 8593); put("rarr", 8594); put("darr", 8595)
        put("hearts", 9829); put("minus", 8722)
    }

    private val XML_BUILTIN = setOf("amp", "lt", "gt", "quot", "apos")
    private val ENTITY = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[A-Za-z][A-Za-z0-9]{1,31});")

    /** Matches markup that is not text: comments, CDATA, doctype/PI and tags. */
    private val MARKUP = Regex("<!--[\\s\\S]*?-->|<!\\[CDATA\\[[\\s\\S]*?]]>|<[!?][^>]*>|</?[A-Za-z][^>]*>")
    private val TAG_NAME = Regex("^</?([A-Za-z][A-Za-z0-9:_-]*)")

    fun decodeEntities(s: String): String {
        if (s.indexOf('&') < 0) return s
        return ENTITY.replace(s) { m ->
            val body = m.groupValues[1]
            val code = when {
                body.startsWith("#x") || body.startsWith("#X") -> body.substring(2).toIntOrNull(16)
                body.startsWith("#") -> body.substring(1).toIntOrNull()
                else -> ENTITIES[body]
            }
            if (code == null || code !in 1..0x10FFFF) m.value else String(Character.toChars(code))
        }
    }

    /** Rewrites named entities unknown to plain XML (e.g. &nbsp;) as numeric references. */
    fun numericEntities(s: String): String {
        if (s.indexOf('&') < 0) return s
        return ENTITY.replace(s) { m ->
            val body = m.groupValues[1]
            if (body.startsWith("#") || body in XML_BUILTIN) m.value
            else ENTITIES[body]?.let { "&#$it;" } ?: m.value
        }
    }

    fun escapeText(s: String): String {
        if (s.none { it == '&' || it == '<' || it == '>' }) return s
        val sb = StringBuilder(s.length + 16)
        for (c in s) when (c) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            else -> sb.append(c)
        }
        return sb.toString()
    }

    /**
     * Walks the text segments of [html]. Text inside script/style elements is skipped,
     * and with [bodyOnly] only text inside <body> is visited. [transform] receives the
     * decoded text and returns a replacement (decoded) or null to keep the segment as is.
     */
    fun transformText(html: String, bodyOnly: Boolean = true, transform: (String) -> String?): String {
        val out = StringBuilder(html.length + 64)
        var inBody = !bodyOnly
        var pos = 0
        var changed = false
        while (pos < html.length) {
            val m = MARKUP.find(html, pos)
            val textEnd = m?.range?.first ?: html.length
            if (textEnd > pos) {
                val raw = html.substring(pos, textEnd)
                val replaced = if (inBody) transform(decodeEntities(raw)) else null
                if (replaced != null) {
                    out.append(escapeText(replaced)); changed = true
                } else out.append(raw)
            }
            if (m == null) break
            out.append(m.value)
            pos = m.range.last + 1
            val tag = m.value
            val name = TAG_NAME.find(tag)?.groupValues?.get(1)?.lowercase() ?: continue
            val closing = tag.startsWith("</")
            when (name) {
                "body" -> inBody = !closing || !bodyOnly
                "script", "style" -> if (!closing && !tag.endsWith("/>")) {
                    val close = findClose(html, name, pos)
                    val end = if (close < 0) html.length else close
                    out.append(html, pos, end)
                    pos = end
                }
            }
        }
        return if (changed) out.toString() else html
    }

    private fun findClose(html: String, name: String, from: Int): Int {
        var i = from
        while (true) {
            i = html.indexOf("</", i)
            if (i < 0) return -1
            if (html.regionMatches(i + 2, name, 0, name.length, ignoreCase = true)) return i
            i += 2
        }
    }

    /** Text content of the document body, as the DOM would expose it through its text nodes. */
    fun bodyText(html: String): String {
        val sb = StringBuilder()
        transformText(html) { sb.append(it); null }
        return sb.toString()
    }

    /**
     * Inserts [snippet] at the end of <head>, creating a head if needed.
     */
    fun injectHead(html: String, snippet: String): String {
        val headEnd = indexOfIgnoreCase(html, "</head")
        if (headEnd >= 0) return html.substring(0, headEnd) + snippet + html.substring(headEnd)
        val htmlTag = Regex("<html\\b[^>]*>", RegexOption.IGNORE_CASE).find(html)
        if (htmlTag != null) {
            val at = htmlTag.range.last + 1
            return html.substring(0, at) + "<head>" + snippet + "</head>" + html.substring(at)
        }
        return snippet + html
    }

    private fun indexOfIgnoreCase(s: String, needle: String): Int {
        var i = s.indexOf('<')
        while (i >= 0) {
            if (s.regionMatches(i, needle, 0, needle.length, ignoreCase = true)) return i
            i = s.indexOf('<', i + 1)
        }
        return -1
    }

    /**
     * Plain text of the element whose id is [id] (footnote popups). For an empty anchor such as
     * `<a id="n1"/>` the text of the enclosing paragraph is returned instead.
     */
    fun elementText(html: String, id: String): String? {
        val open = Regex("<([A-Za-z][A-Za-z0-9:_-]*)\\b[^>]*\\b(?:id|name)\\s*=\\s*([\"'])" + Regex.escape(id) + "\\2[^>]*>")
            .find(html) ?: return null
        val name = open.groupValues[1]
        val selfClosing = open.value.endsWith("/>")
        var inner = if (selfClosing) "" else {
            val end = matchingClose(html, name, open.range.last + 1)
            html.substring(open.range.last + 1, if (end < 0) html.length else end)
        }
        if (bodyText(wrapBody(inner)).isBlank()) {
            // Empty anchor: use the surrounding block.
            val blockStart = Regex("<(p|li|div|aside|section|dd|td)\\b[^>]*>", RegexOption.IGNORE_CASE)
                .findAll(html.substring(0, open.range.first)).lastOrNull() ?: return null
            val end = matchingClose(html, blockStart.groupValues[1], blockStart.range.last + 1)
            inner = html.substring(blockStart.range.last + 1, if (end < 0) html.length else end)
        }
        val withBreaks = BLOCK_END.replace(inner) { it.value + "\n" }
        return bodyText(wrapBody(withBreaks)).lines().map(::collapseWhitespace).filter { it.isNotEmpty() }
            .joinToString("\n").ifBlank { null }
    }

    private val BLOCK_END = Regex("<(?:br|/p|/div|/li|/h[1-6]|/blockquote|/dd|/tr)\\b[^>]*>", RegexOption.IGNORE_CASE)

    private fun wrapBody(fragment: String) = "<body>$fragment</body>"

    private fun matchingClose(html: String, name: String, from: Int): Int {
        val tag = Regex("<(/?)" + Regex.escape(name) + "\\b[^>]*?(/?)>", RegexOption.IGNORE_CASE)
        var depth = 1
        for (m in tag.findAll(html, from)) {
            when {
                m.groupValues[1] == "/" -> if (--depth == 0) return m.range.first
                m.groupValues[2] != "/" -> depth++
            }
        }
        return -1
    }

    fun collapseWhitespace(s: String): String = s.replace(Regex("\\s+"), " ").trim()
}
