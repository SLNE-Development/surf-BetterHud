package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.api.manager.ShaderManager.ShaderType
import kr.toxicity.hud.element.TextElement
import kr.toxicity.hud.layout.TextLayout
import kr.toxicity.hud.manager.ShaderManagerImpl
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.pack.PackOverlay
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.text.BackgroundKey
import kr.toxicity.hud.text.ImageTextScale
import kr.toxicity.hud.util.*
import net.kyori.adventure.key.Key
import java.security.MessageDigest
import java.util.HexFormat
import java.util.EnumMap
import kotlin.math.roundToInt

/**
 * Adapted from BetterHud-FOTIA's shared Unicode rendering. The generated glyph font
 * contains a single baseline; a paired space glyph carries the layout address.
 * Only the opt-in compatible text layouts use this protocol.
 */
internal object SharedTextRendering {
    private data class Placement(val shader: HudShader, val y: Int) : Comparable<Placement> {
        override fun compareTo(other: Placement) =
            shader.compareTo(other.shader).takeIf { it != 0 } ?: y.compareTo(other.y)
    }

    private data class ImageGlyph(val codepoint: Int, val file: String, val y: Int, val height: Int)
    private data class FontSignature(
        val directory: List<String>,
        val source: TextElement,
        val scale: Double,
        val space: Int,
        val images: List<ImageGlyph>
    )

    private enum class Fallback {
        DISABLED_LAYOUT, BITMAP_FONT, BACKGROUND, GEOMETRY, GLYPH_BAND
    }

    private var enabled = false
    private var shareBackgrounds = false
    private var placements = SharedPlacementRegistry<Placement, SharedTextOffset>(SharedGlyphAddress.DEFAULT_LIMIT)
    private val fallbackCounts = EnumMap<Fallback, Int>(Fallback::class.java)
    private var sharedLines = 0

    private fun fallback(reason: Fallback): BackgroundKey? {
        fallbackCounts.merge(reason, 1, Int::plus)
        return null
    }
    private val fonts = HashMap<FontSignature, Key>()
    private var compiled = emptyList<SharedGlyphAddress.Placement>()

    @Synchronized
    fun reset(useSharedFonts: Boolean, addressLimit: Int, useSharedBackgroundText: Boolean) {
        enabled = false
        shareBackgrounds = useSharedBackgroundText
        placements = SharedPlacementRegistry(addressLimit)
        fallbackCounts.clear()
        sharedLines = 0
        fonts.clear()
        compiled = emptyList()
        if (!useSharedFonts) return
        // Existing installations keep their shader templates on disk; validate those exact inputs.
        PackOverlay.entries.forEach {
            SharedGlyphAddress.validateVertex(ShaderType.TEXT_VERTEX.lines(it.overlayName))
        }
        enabled = true
    }

    @Synchronized
    fun tryCreate(layout: TextLayout, shader: HudShader, y: Int, x: Int,
                  images: Map<Int, ImageTextScale>, directory: List<String>): BackgroundKey? {
        if (!enabled) return null
        if ((layout as? TextLayout.Impl)?.shareUnicodeGlyphs == false) return fallback(Fallback.DISABLED_LAYOUT)
        if (layout.source.textScale == null) return fallback(Fallback.BITMAP_FONT)
        if (layout.background.source != null && !shareBackgrounds) return fallback(Fallback.BACKGROUND)
        // Keep unusually wide/offset layouts on the legacy path.
        if (x !in -1024..1024 || y !in -HUD_ADD_HEIGHT..HUD_ADD_HEIGHT ||
            (layout.splitWidth != Int.MAX_VALUE && layout.splitWidth > 2048) ||
            layout.space !in -32..32 || !layout.scale.isFinite() || layout.scale <= 0.0)
            return fallback(Fallback.GEOMETRY)
        val placement = Placement(shader, y)
        val imageGlyphs = images.entries.sortedBy { it.key }.map { (codepoint, image) ->
            ImageGlyph(codepoint, image.fileName, image.location.y + image.ascent, image.normalizedHeight)
        }
        val signature = FontSignature(directory.toList(), layout.source, layout.scale, layout.space, imageGlyphs)
        val existingFont = fonts[signature]
        if (existingFont == null) {
            // Reserve generous headroom in the ID-zero vertical band for the client baseline and shadow.
            fun safe(localY: Int, height: Int) = height in 1..2048 &&
                localY in -2048..2048 && localY.toLong() + height <= 2048
            if (layout.source.array.any { !safe(-it.ascent(layout.scale), (it.height * layout.scale).roundToInt()) } ||
                imageGlyphs.any { !safe(it.y, it.height) }) return fallback(Fallback.GLYPH_BAND)
        }
        // Count only otherwise eligible placements. A repeated use of an already
        // shared address must still work when the budget is exhausted.
        if (!placements.canAccept(placement)) return null
        val font = existingFont ?: run {
            val providers = layout.startJson()
            layout.source.array.forEach {
                providers += jsonObjectOf(
                    "type" to "bitmap", "file" to "$NAME_SPACE_ENCODED:${it.file}",
                    "ascent" to -(SharedGlyphAddress.BASE - it.ascent(layout.scale)),
                    "height" to (it.height * layout.scale).roundToInt(), "chars" to it.chars
                )
            }
            imageGlyphs.forEach {
                providers += jsonObjectOf(
                    "type" to "bitmap", "file" to it.file,
                    "ascent" to -(SharedGlyphAddress.BASE + it.y),
                    "height" to it.height, "chars" to jsonArrayOf(it.codepoint.parseChar())
                )
            }
            val bytes = jsonObjectOf("providers" to providers).toByteArray()
            val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
            val name = "surf_shared_$hash"
            PackGenerator.addFontDefinition(directory + "$name.json") { bytes }
            createAdventureKey(name).also { fonts[signature] = it }
        }
        val offset = placements.getOrPut(placement) {
            SharedTextOffset().also { offset ->
                ShaderManagerImpl.addHudShader(shader) { offset.shaderId = it }
            }
        }
        sharedLines++
        return BackgroundKey(font, null).also { it.sharedOffset = offset }
    }

    @Synchronized
    fun compile(resource: GlobalResource) {
        if (!enabled) return
        info("Shared Unicode: ${fonts.size} font tables, ${placements.size}/${placements.limit} layout addresses, $sharedLines shared layout lines.")
        info("Shared Unicode fallbacks: ${placements.rejectedAddresses} unique eligible addresses over limit (${placements.rejectedUses} layout lines); " +
            "disabled=${fallbackCounts[Fallback.DISABLED_LAYOUT] ?: 0}, bitmap=${fallbackCounts[Fallback.BITMAP_FONT] ?: 0}, " +
            "background=${fallbackCounts[Fallback.BACKGROUND] ?: 0}, geometry=${fallbackCounts[Fallback.GEOMETRY] ?: 0}, " +
            "glyph-band=${fallbackCounts[Fallback.GLYPH_BAND] ?: 0}.")
        if (placements.size == 0) return
        val name = "surf_shared_offsets"
        val key = createAdventureKey(name)
        val addresses = ArrayList<SharedGlyphAddress.Placement>(placements.size)
        val advances = buildJsonObject {
            placements.entries.forEachIndexed { i, (placement, offset) ->
                val index = i + 1
                check(offset.shaderId in 1 until (1 shl HUD_MAX_BIT))
                offset.publish(index, key)
                addProperty(SharedGlyphAddress.marker(index, false).parseChar(), SharedGlyphAddress.advance(index))
                addProperty(SharedGlyphAddress.marker(index, true).parseChar(), -SharedGlyphAddress.advance(index))
                addresses.add(SharedGlyphAddress.Placement(index, offset.shaderId, placement.y))
            }
        }
        PackGenerator.addFontDefinition(resource.font + "$name.json") {
            jsonObjectOf("providers" to jsonArrayOf(jsonObjectOf("type" to "space", "advances" to advances))).toByteArray()
        }
        compiled = addresses
    }

    @Synchronized
    fun patchVertex(lines: List<String>) = SharedGlyphAddress.patchVertex(lines, compiled)
}
