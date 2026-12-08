package kr.toxicity.hud.pack.optimization

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.*

class FontPagePngTest {
    private fun encode(image: BufferedImage): ByteArray = ByteArrayOutputStream().use {
        assertTrue(ImageIO.write(image, "png", it))
        it.toByteArray()
    }

    @Test
    fun monochromePageIsSmallerAndDecodesToExactlyTheSamePixels() {
        val image = BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB)
        val random = java.util.Random(42)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            image.setRGB(x, y, if (random.nextBoolean()) -1 else 0x00FFFFFF)
        }
        val original = encode(image)
        val compact = FontPagePng.compact(image, original)
        assertTrue(compact.size < original.size)
        assertEquals(1, compact[24].toInt()) // PNG IHDR bit depth
        val decoded = ImageIO.read(ByteArrayInputStream(compact))
        assertEquals(image.width, decoded.width)
        assertEquals(image.height, decoded.height)
        assertContentEquals(
            image.getRGB(0,0,image.width,image.height,null,0,image.width),
            decoded.getRGB(0,0,decoded.width,decoded.height,null,0,decoded.width)
        )
    }

    @Test
    fun coloredAntialiasedAndMultiColorTransparentPagesRemainUnchanged() {
        for (pixel in intArrayOf(0xFFFF0000.toInt(), 0x80FFFFFF.toInt(), 0x00FFFFFF)) {
            val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            image.setRGB(1, 1, pixel)
            val original = encode(image)
            assertSame(original, FontPagePng.compact(image, original))
        }
    }
}
