package kr.toxicity.hud.configuration

import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.pack.optimization.FontSubsetRegistry
import kr.toxicity.hud.pack.optimization.SharedGlyphAddress

/** Effective pack options for one reload. Disabled options never parse layout or subset rules. */
internal class SurfPackSettings private constructor(yaml: YamlObject?, warn: (String) -> Unit) {
    val enabled = yaml != null
    val deduplicateFontTextures = yaml?.getAsBoolean("deduplicate-font-textures", false) == true
    val deduplicateFontProviders = yaml?.getAsBoolean("deduplicate-font-providers", false) == true
    val compactFontPages = yaml?.getAsBoolean("compact-font-pages", false) == true
    val shareUnicodeGlyphs = yaml?.getAsBoolean("share-unicode-glyphs", false) == true
    val shareUnicodeBackgrounds = shareUnicodeGlyphs && yaml?.getAsBoolean("share-unicode-backgrounds", false) == true
    val batchBackgroundFonts = shareUnicodeBackgrounds && yaml?.getAsBoolean("batch-background-fonts", false) == true
    val sharedUnicodeAddressLimit: Int

    init {
        val requested = yaml?.getAsInt("shared-unicode-address-limit", SharedGlyphAddress.DEFAULT_LIMIT)
            ?: SharedGlyphAddress.DEFAULT_LIMIT
        sharedUnicodeAddressLimit = requested.coerceIn(1, SharedGlyphAddress.MAX_LIMIT)
        if (requested != sharedUnicodeAddressLimit) {
            warn("shared-unicode-address-limit $requested is outside 1..${SharedGlyphAddress.MAX_LIMIT}. Using $sharedUnicodeAddressLimit.")
        }
    }

    companion object {
        val disabled = SurfPackSettings(null) {}

        fun load(yaml: YamlObject, warn: (String) -> Unit): SurfPackSettings {
            if (!yaml.getAsBoolean("pack-optimizations", true)) {
                FontSubsetRegistry.reset()
                return disabled
            }
            val settings = SurfPackSettings(yaml, warn)
            FontSubsetRegistry.configure(yaml)
            return settings
        }
    }
}
