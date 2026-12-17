package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonParser
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.*

class BitmapAtlasTest {
    private val first = "assets/test/textures/a.png"
    private val second = "assets/test/textures/b.png"
    private val font = "assets/test/font/a.json"

    private fun png(width: Int, height: Int = 2): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, 0x7f102030 + x + width * y)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun pack(ascent: Int = -300, height: Int = 8, char: String = "中") = mutableMapOf(
        first to png(4),
        second to png(3),
        font to """{"providers":[
          {"type":"bitmap","file":"test:a.png","height":8,"ascent":-300,"chars":["\u0000😀"]},
          {"type":"bitmap","file":"test:b.png","height":$height,"ascent":$ascent,"chars":["$char"]}
        ]}""".encodeToByteArray()
    )

    private fun optimize(files: MutableMap<String, ByteArray>, backgrounds: Set<String> = setOf(second)) {
        FontResourcePool.optimize(files, setOf(first), setOf(font), true, true, true, backgrounds)
    }

    @Test
    fun keepsGlyphPixelsAndPadsOnlyOnTheRight() {
        val files = pack()
        val a = files.getValue(first)
        val b = files.getValue(second)
        optimize(files)
        val provider = JsonParser.parseString(files.getValue(font).decodeToString()).asJsonObject
            .getAsJsonArray("providers").single().asJsonObject
        assertEquals(-300, provider["ascent"].asInt)
        assertEquals(8, provider["height"].asInt)
        assertEquals("😀中", provider.getAsJsonArray("chars").single().asString)
        val path = "assets/test/textures/" + provider["file"].asString.substringAfter(':')
        val atlas = ImageIO.read(files.getValue(path).inputStream())
        assertEquals(6, atlas.width)
        assertEquals(2, atlas.height)
        for (y in 0..1) {
            for (x in 0..1) assertEquals(0x7f102032 + 4 * y + x, atlas.getRGB(x, y))
            assertEquals(0, atlas.getRGB(2, y))
            for (x in 0..2) assertEquals(0x7f102030 + 3 * y + x, atlas.getRGB(x + 3, y))
        }
        assertSame(a, files[first])
        assertSame(b, files[second])
    }

    @Test
    fun skipsIncompatibleGridsAndProtectedResources() {
        for (files in listOf(
            pack(ascent = -299), pack(height = 9), pack(char = "😀"),
            pack().apply { put(second, png(3, 3)) },
            pack().apply { put("overlay/$first", byteArrayOf()) },
            pack().apply { put("$second.mcmeta", "{}".encodeToByteArray()) },
            pack().apply { put("overlay/$second.mcmeta", byteArrayOf()) },
            pack().apply { put("overlay/$font", byteArrayOf()) }
        )) {
            val original = files.toMap()
            optimize(files)
            assertEquals(original, files)
        }
    }

    @Test
    fun requiresExplicitTrackingAndCompaction() {
        val files = pack()
        val original = files.toMap()
        optimize(files, emptySet())
        FontResourcePool.optimize(files, setOf(first, second), setOf(font), true, true)
        assertEquals(original, files)
    }
}
