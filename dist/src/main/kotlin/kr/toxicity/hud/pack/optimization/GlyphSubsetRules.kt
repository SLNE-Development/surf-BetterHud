package kr.toxicity.hud.pack.optimization

import java.util.BitSet
import java.util.Locale

/** Unknown content is represented by null, never by an empty alphabet. */
internal class GlyphSubsetRules(private val rules: List<Pair<Regex, BitSet>>) {
    private val colors = setOf(
        "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
        "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"
    )
    private val decorations = setOf(
        "bold", "b", "italic", "i", "em", "underlined", "u", "strikethrough", "st", "reset"
    )
    private val hexColor = Regex("#[0-9a-f]{6}")
    private val tags = Regex("<([^<>]+)>")

    private fun color(value: String) = value in colors || hexColor.matches(value)

    private fun staticFormatting(value: String): Boolean {
        // Only accept formatting tags that cannot insert new text. Escapes and other
        // MiniMessage constructs fall back rather than guessing their eventual output.
        if ('\\' in value) return false
        var position = 0
        for (match in tags.findAll(value)) {
            if (value.substring(position, match.range.first).any { it == '<' || it == '>' }) return false
            val tag = match.groupValues[1].lowercase(Locale.ROOT).removePrefix("/").removePrefix("!")
            val valid = color(tag) || tag in decorations ||
                (tag.substringBefore(':') in setOf("color", "colour", "c") && color(tag.substringAfter(':')))
            if (!valid) return false
            position = match.range.last + 1
        }
        return value.substring(position).none { it == '<' || it == '>' }
    }

    fun characters(pattern: String): BitSet? {
        val needed = BitSet()
        val literal = StringBuilder()
        var placeholder: StringBuilder? = null
        var escaped = false
        // BetterHud's PlaceholderManager uses '/' as an escape and square brackets
        // for its expressions. Reject malformed or nested expressions conservatively.
        for (char in pattern) {
            if (escaped) {
                (placeholder ?: literal).append(char)
                escaped = false
                continue
            }
            when (char) {
                '/' -> escaped = true
                '[' -> {
                    if (placeholder != null || literal.lastIndexOf("<") > literal.lastIndexOf(">")) return null
                    placeholder = StringBuilder()
                }
                ']' -> {
                    val expression = placeholder?.toString() ?: return null
                    if (expression.isEmpty()) return null
                    val matches = rules.filter { it.first.matches(expression) }
                    if (matches.isEmpty()) return null
                    val alphabet = BitSet()
                    matches.forEach { alphabet.or(it.second) }
                    // Placeholder output may not produce MiniMessage syntax or escapes.
                    if (alphabet['<'.code] || alphabet['>'.code] || alphabet['\\'.code] || alphabet[0xA7]) return null
                    needed.or(alphabet)
                    literal.append(' ')
                    placeholder = null
                }
                else -> (placeholder ?: literal).append(char)
            }
        }
        if (escaped || placeholder != null || !staticFormatting(literal.toString())) return null
        literal.codePoints().forEach { needed.set(it) }
        return needed
    }

    companion object {
        fun wildcard(expression: String): Regex = Regex(expression.split('*').joinToString(".*") { Regex.escape(it) })
    }
}
