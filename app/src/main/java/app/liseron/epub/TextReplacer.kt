package app.liseron.epub

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class ReplaceRule(
    val id: String = UUID.randomUUID().toString(),
    val find: String,
    val replace: String,
    val matchCase: Boolean = false,
    val wholeWord: Boolean = true,
    /** "JOHN" -> "MARTIN", "John" -> "Martin" when the replacement is typed as "Martin". */
    val preserveCase: Boolean = true,
    val enabled: Boolean = true,
)

/**
 * Applies a set of search & replace rules simultaneously (so "John" <-> "Martin" swaps work),
 * longest search terms first.
 */
class TextReplacer(rules: List<ReplaceRule>) {

    private val active = rules.filter { it.enabled && it.find.isNotEmpty() }
        .sortedByDescending { it.find.length }

    private val regex: Regex? = if (active.isEmpty()) null else Regex(
        active.mapIndexed { i, r -> "(?<r$i>${pattern(r)})" }.joinToString("|")
    )

    val isEmpty get() = regex == null

    fun apply(text: String): String {
        val re = regex ?: return text
        return re.replace(text) { m ->
            val i = active.indices.first { m.groups["r$it"] != null }
            val rule = active[i]
            if (rule.preserveCase) adaptCase(m.value, rule.replace) else rule.replace
        }
    }

    /** Returns the replaced text, or null when nothing matched (so callers keep the original markup). */
    fun applyOrNull(text: String): String? {
        val re = regex ?: return null
        if (!re.containsMatchIn(text)) return null
        return apply(text)
    }

    fun applyToHtml(html: String, bodyOnly: Boolean = true): String =
        if (isEmpty) html else Html.transformText(html, bodyOnly) { applyOrNull(it) }

    companion object {
        fun pattern(rule: ReplaceRule): String {
            val core = Regex.escape(rule.find)
            val body = if (rule.wholeWord) "(?<![\\p{L}\\p{N}_])$core(?![\\p{L}\\p{N}_])" else core
            return if (rule.matchCase) "(?:$body)" else "(?iu:$body)"
        }

        fun count(text: String, rule: ReplaceRule): Int =
            if (rule.find.isEmpty()) 0 else Regex(pattern(rule)).findAll(text).count()

        fun adaptCase(matched: String, replacement: String): String {
            val letters = matched.filter { it.isLetter() }
            if (letters.isEmpty() || replacement.isEmpty()) return replacement
            return when {
                letters.length > 1 && letters.all { it.isUpperCase() } -> replacement.uppercase()
                letters.first().isUpperCase() && replacement.first().isLowerCase() ->
                    replacement.replaceFirstChar { it.titlecase() }
                else -> replacement
            }
        }
    }
}
