package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonParser
import kotlin.test.*

class FontResourcePoolTest {
    private val a = "assets/test/textures/a.png"
    private val b = "assets/test/textures/b.png"
    private val fa = "assets/test/font/a.json"
    private val fb = "assets/test/font/b.json"

    private fun font(id: String, ascent: Int = 7) =
        """{"providers":[{"type":"bitmap","file":"test:$id.png","ascent":$ascent,"height":8,"chars":["AB"]}]}""".encodeToByteArray()

    private fun pack() = sortedMapOf(a to byteArrayOf(1,2), b to byteArrayOf(1,2), fa to font("a"), fb to font("b"))
    private fun provider(pack: Map<String, ByteArray>, path: String) =
        JsonParser.parseString(pack.getValue(path).decodeToString()).asJsonObject.getAsJsonArray("providers")[0].asJsonObject

    @Test
    fun deduplicatesIdenticalPagesAndDefinitionsWithoutRenamingFonts() {
        val pack = pack()
        FontResourcePool.optimize(pack, setOf(a,b), setOf(fa,fb), true, true)
        assertFalse(b in pack)
        assertTrue(fa in pack && fb in pack)
        assertEquals("reference", provider(pack,fb).get("type").asString)
        assertEquals("test:a", provider(pack,fb).get("id").asString)
        assertEquals("AB", provider(pack,fa).getAsJsonArray("chars")[0].asString)
        assertEquals(7, provider(pack,fa).get("ascent").asInt)
    }

    @Test
    fun externalReferencesAndAnimationMetadataArePreserved() {
        val external = "assets/other/models/test.json"
        val pack = pack().apply { put(external, """{"textures":{"layer0":"test:b"}}""".encodeToByteArray()) }
        val original = pack.getValue(external)
        FontResourcePool.optimize(pack, setOf(a,b), setOf(fa,fb), true, true)
        assertTrue(b in pack)
        assertContentEquals(original, pack.getValue(external))

        val animated = pack().apply { put("$b.mcmeta", "{}".encodeToByteArray()) }
        FontResourcePool.optimize(animated, setOf(a,b), setOf(fa,fb), true, true)
        assertTrue(b in animated)
        assertEquals("test:b.png", provider(animated,fb).get("file").asString)
    }

    @Test
    fun overlaysPreventUnsafeRewritesAndUnmarkedResourcesStayIntact() {
        val pack = pack().apply { put("overlay/$a", byteArrayOf(9)) }
        FontResourcePool.optimize(pack, setOf(a,b), setOf(fa,fb), true,true)
        assertTrue(b in pack)
        assertEquals("test:b.png", provider(pack,fb).get("file").asString)

        val external = pack()
        FontResourcePool.optimize(external, setOf(a), setOf(fa), true,true)
        assertTrue(b in external)
        assertContentEquals(font("b"), external.getValue(fb))
    }

    @Test
    fun differentAscentNeverBecomesReference() {
        val pack = pack().apply { put(fb, font("b", 9)) }
        FontResourcePool.optimize(pack, setOf(a,b), setOf(fa,fb), true,true)
        assertEquals("bitmap", provider(pack,fb).get("type").asString)
        assertEquals(9, provider(pack,fb).get("ascent").asInt)
        assertEquals("test:a.png", provider(pack,fb).get("file").asString)
    }
}
