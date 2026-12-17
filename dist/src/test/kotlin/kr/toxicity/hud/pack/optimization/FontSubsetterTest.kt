package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonParser
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.BitSet
import javax.imageio.ImageIO
import kotlin.test.*

class FontSubsetterTest {
    private val font = "assets/hud/font/shared.json"
    private val first = "assets/hud/textures/generated/first.png"
    private val second = "assets/hud/textures/generated/second.png"
    private val icon = "assets/hud/textures/icon.png"
    private val source = """{"providers":[{"type":"space","advances":{" ":4}},{"type":"bitmap","file":"hud:generated/first.png","ascent":-32,"height":8,"chars":["A中😀","BCD"]},{"type":"bitmap","file":"hud:generated/second.png","ascent":-32,"height":8,"chars":["XYZ"]},{"type":"bitmap","file":"hud:icon.png","ascent":1,"height":8,"chars":["I"]}]}"""
    private fun pack() = mutableMapOf(font to source.encodeToByteArray(), first to byteArrayOf(1), second to byteArrayOf(2), icon to byteArrayOf(3))
    private fun allowed(value: String) = BitSet().apply { value.codePoints().forEach { set(it) } }

    @Test
    fun glyphCellsAndUnrelatedProvidersKeepTheirCoordinates() {
        val files = pack()
        val stats = FontSubsetter.optimize(files, setOf(first, second), setOf(font), mapOf(font to allowed("中😀")))
        val providers = JsonParser.parseString(files.getValue(font).decodeToString()).asJsonObject.getAsJsonArray("providers")
        assertEquals(FontSubsetter.Stats(1, 1, 7), stats)
        assertEquals(3, providers.size())
        val glyphs = providers[1].asJsonObject
        assertEquals(listOf(0, 0x4e2d, 0x1f600), glyphs.getAsJsonArray("chars")[0].asString.codePoints().toArray().toList())
        assertEquals(listOf(0, 0, 0), glyphs.getAsJsonArray("chars")[1].asString.codePoints().toArray().toList())
        assertEquals(-32, glyphs.get("ascent").asInt)
        assertEquals("hud:icon.png", providers[2].asJsonObject.get("file").asString)
        assertContentEquals(byteArrayOf(2), files.getValue(second))
        assertContentEquals(byteArrayOf(3), files.getValue(icon))
    }

    @Test
    fun untrackedUnrestrictedExternallyReferencedAndOverriddenFontsStayUnchanged() {
        val cases = listOf(
            pack() to emptyMap<String, BitSet?>(),
            pack() to mapOf(font to null),
            pack().apply { put("assets/other/font/ref.json", """{"providers":[{"type":"reference","id":"hud:shared"}]}""".encodeToByteArray()) } to mapOf(font to allowed("A")),
            pack().apply { put("overlay/$font", source.encodeToByteArray()) } to mapOf(font to allowed("A"))
        )
        for ((files, usage) in cases) {
            assertEquals(FontSubsetter.Stats(0, 0, 0), FontSubsetter.optimize(files, setOf(first, second), setOf(font), usage))
            assertEquals(source, files.getValue(font).decodeToString())
        }
    }

    @Test
    fun repeatedSparseGridsShareExactGlyphCellsAndKeepTheSourcePage() {
        val other = "assets/hud/font/other.json"
        val image = BufferedImage(6, 4, BufferedImage.TYPE_INT_ARGB)
        for (y in 0..3) for (x in 0..5) image.setRGB(x, y, 0x7f001200 + y * 6 + x)
        val original = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        val files = pack().apply {
            put(first, original)
            put(other, getValue(font))
        }
        val usage = mapOf(font to allowed("😀C"), other to allowed("😀C"))
        FontSubsetter.optimize(files, setOf(first), usage.keys, usage, compactPages = true)

        assertSame(original, files[first])
        val path = files.keys.single { "/subset/" in it }
        val compact = ImageIO.read(files.getValue(path).inputStream())
        assertEquals(4, compact.width)
        assertEquals(2, compact.height)
        for (y in 0..1) for (x in 0..1) {
            assertEquals(image.getRGB(4 + x, y), compact.getRGB(x, y))
            assertEquals(image.getRGB(2 + x, y + 2), compact.getRGB(x + 2, y))
        }
        for (key in usage.keys) {
            val json = JsonParser.parseString(files.getValue(key).decodeToString()).asJsonObject
            val provider = json.getAsJsonArray("providers")[1].asJsonObject
            assertEquals("hud:" + path.substringAfter("/textures/"), provider["file"].asString)
            assertEquals("😀C", provider.getAsJsonArray("chars").single().asString)
            assertEquals(-32, provider["ascent"].asInt)
            assertEquals(8, provider["height"].asInt)
        }
    }

    @Test
    fun animatedAndOverriddenTexturesAreNotSubset() {
        val files = pack().apply {
            put("$first.mcmeta", "{}".encodeToByteArray())
            put("overlay/$second", byteArrayOf(9))
        }
        assertEquals(FontSubsetter.Stats(0, 0, 0), FontSubsetter.optimize(files, setOf(first, second), setOf(font), mapOf(font to allowed("A"))))
        assertEquals(source, files.getValue(font).decodeToString())
    }
}
