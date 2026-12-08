package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonParser
import java.util.BitSet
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
    fun animatedAndOverriddenTexturesAreNotSubset() {
        val files = pack().apply {
            put("$first.mcmeta", "{}".encodeToByteArray())
            put("overlay/$second", byteArrayOf(9))
        }
        assertEquals(FontSubsetter.Stats(0, 0, 0), FontSubsetter.optimize(files, setOf(first, second), setOf(font), mapOf(font to allowed("A"))))
        assertEquals(source, files.getValue(font).decodeToString())
    }
}
