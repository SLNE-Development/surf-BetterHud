package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.util.CENTER_SPACE_CODEPOINT
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.TextDecoration
import kotlin.math.abs

/**
 * Checks the aligned position relative to the bossbar center. Only smooth font
 * definitions may draw vertices at the extra horizontal address; the regular
 * space font may advance the cursor but cannot draw text.
 */
internal object SmoothEntrySafety {
    fun isSafe(value: PixelComponent, ownedFonts: Set<Key>, spaceFont: Key, x: Long = value.pixel.toLong()): Boolean {
        val width = value.component.width
        if (width < 0) return false
        // The assembled bossbar starts at -1. Leave a margin for glyph overhang,
        // GUI rounding and shadow geometry outside the measured logical width.
        val bounds = abs(x - 1) + width + 16
        if (bounds > SmoothEntryEncoding.SAFE_X) return false
        var shifts = 0L
        fun visit(node: Component, inherited: Key): Boolean {
            if (node !is TextComponent) return false
            if (node.decoration(TextDecoration.OBFUSCATED) == TextDecoration.State.TRUE ||
                node.decoration(TextDecoration.UNDERLINED) == TextDecoration.State.TRUE ||
                node.decoration(TextDecoration.STRIKETHROUGH) == TextDecoration.State.TRUE) return false
            val font = node.font() ?: inherited
            if (node.content().isNotEmpty()) {
                if (font == spaceFont) {
                    val content = node.content()
                    var i = 0
                    while (i < content.length) {
                        val cp = content.codePointAt(i)
                        i += Character.charCount(cp)
                        shifts += abs(cp.toLong() - CENTER_SPACE_CODEPOINT)
                        if (bounds + shifts > SmoothEntryEncoding.SAFE_X) return false
                    }
                } else if (font !in ownedFonts) return false
            }
            for (child in node.children()) if (!visit(child, font)) return false
            return true
        }
        return visit(value.component.component.build(), spaceFont)
    }
}
