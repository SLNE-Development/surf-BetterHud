package kr.toxicity.hud.configuration

import kr.toxicity.hud.pack.optimization.FontSubsetRegistry
import kr.toxicity.hud.pack.optimization.SharedGlyphAddress
import kr.toxicity.hud.util.toYaml
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.*

class SurfPackSettingsTest {
    private val defaults = File("../common-resources/surf.yml").readText()

    @AfterTest fun reset() = FontSubsetRegistry.reset()

    @Test fun previousFullTemplateMigratesAllSettings(@TempDir dir: File) {
        val main = File("../common-resources/config.yml").readText()
        val old = defaults.substringAfter("pack-optimizations: true").trimStart()
        val config = dir.resolve("config.yml")
        config.writeText(main.trimEnd() + "\n" + old)
        val surf = PluginConfiguration.loadSurf(dir, defaults)
        assertEquals(defaults.byteInputStream().toYaml().get(), surf.get())
        assertEquals(main.byteInputStream().toYaml().get(), config.toYaml().get())
        assertEquals(dir.resolve("surf.yml").readText(), CommentedYamlDefaults.merge(dir.resolve("surf.yml").readText(), defaults))
    }

    @Test fun newInstallationUsesTheBundledTemplates(@TempDir dir: File) {
        val yaml = PluginConfiguration.loadSurf(dir, defaults)
        assertEquals(defaults, dir.resolve("surf.yml").readText())
        val original = File("../common-resources/config.yml").toYaml()
        assertTrue(yaml.get().keys.intersect(original.get().keys).isEmpty())
        val settings = SurfPackSettings.load(yaml) { fail(it) }
        assertTrue(settings.enabled)
        assertFalse(settings.shareUnicodeGlyphs)
        assertFalse(settings.batchBackgroundFonts)
        assertFalse(FontSubsetRegistry.enabled)
    }

    @Test fun migrationMovesCommentsAndNestedRulesOnce(@TempDir dir: File) {
        val config = dir.resolve("config.yml")
        config.writeText("""
            # Main header
            tick-speed: 2 # keep
            # Server fonts
            share-unicode-glyphs: true
            shared-unicode-address-limit: 256
            subset-static-text: true
            character-sets:
              digits:
                characters: '0123' # custom
            placeholder-character-sets:
              'number:score': [digits]
            custom:
              share-unicode-glyphs: untouched
        """.trimIndent())
        val surf = dir.resolve("surf.yml")
        val settings = SurfPackSettings.load(PluginConfiguration.loadSurf(dir, defaults)) { fail(it) }
        assertTrue(settings.shareUnicodeGlyphs)
        assertTrue(FontSubsetRegistry.enabled)
        assertEquals(256, settings.sharedUnicodeAddressLimit)
        assertEquals(setOf("tick-speed","custom"), config.toYaml().get().keys)
        assertTrue("# keep" in config.readText())
        assertTrue("# Server fonts" in surf.readText())
        assertTrue("# custom" in surf.readText())
        assertEquals("untouched", config.toYaml()["custom.share-unicode-glyphs"]?.asString())
        val after = surf.readText()
        PluginConfiguration.loadSurf(dir, defaults)
        assertEquals(after, surf.readText())
        assertFalse("numbers" in surf.toYaml()["character-sets"]!!.asObject().get())
    }

    @Test fun masterSwitchDisablesEveryPassAndClearsPreviousSubsetRules(@TempDir dir: File) {
        val file = dir.resolve("surf.yml")
        file.writeText("""
            deduplicate-font-textures: true
            deduplicate-font-providers: true
            compact-font-pages: true
            share-unicode-glyphs: true
            share-unicode-backgrounds: true
            batch-background-fonts: true
            shared-unicode-address-limit: 777
            subset-static-text: true
        """.trimIndent())
        val warnings = mutableListOf<String>()
        val enabled = SurfPackSettings.load(PluginConfiguration.loadSurf(dir, defaults), warnings::add)
        assertTrue(enabled.shareUnicodeGlyphs && enabled.shareUnicodeBackgrounds && enabled.batchBackgroundFonts)
        assertTrue(enabled.deduplicateFontTextures && enabled.deduplicateFontProviders && enabled.compactFontPages)
        assertTrue(FontSubsetRegistry.enabled)
        assertEquals(SharedGlyphAddress.MAX_LIMIT, enabled.sharedUnicodeAddressLimit)
        assertEquals(1, warnings.size)
        file.writeText(file.readText().replace("pack-optimizations: true", "pack-optimizations: false")
            .replace("777", "invalid"))
        dir.resolve("config.yml").writeText("share-unicode-glyphs: true")
        val off = SurfPackSettings.load(PluginConfiguration.loadSurf(dir, defaults)) { fail(it) }
        assertFalse(off.enabled || off.shareUnicodeGlyphs || off.shareUnicodeBackgrounds || off.batchBackgroundFonts)
        assertFalse(off.deduplicateFontTextures || off.deduplicateFontProviders || off.compactFontPages)
        assertFalse(FontSubsetRegistry.enabled)
        assertEquals(SharedGlyphAddress.DEFAULT_LIMIT, off.sharedUnicodeAddressLimit)
    }

    @Test fun invalidLegacyFileIsNeverReplaced(@TempDir dir: File) {
        val config = dir.resolve("config.yml")
        val original = "share-unicode-glyphs: ["
        config.writeText(original)
        assertFails { PluginConfiguration.loadSurf(dir, defaults) }
        assertEquals(original, config.readText())
        assertFalse(dir.resolve("surf.yml").exists())
    }
}
