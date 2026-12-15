package kr.toxicity.hud.util

import java.util.HexFormat
import kotlin.test.Test
import kotlin.test.assertEquals

class UnifontTest {
    @Test fun packedGlyphsPreserveRowOrderAndTransparency() {
        for (hex in listOf("80420100".repeat(8), "80ff0001017e0000".repeat(8))) {
            val packed = HexFormat.of().parseHex(hex).unifontImage()
            val expanded = ByteArray(hex.length * 4) { bit ->
                ((hex[bit / 4].digitToInt(16) shr (3 - bit % 4)) and 1).toByte()
            }.hexToImage()
            assertEquals(expanded.width, packed.width)
            for (y in 0 until 16) for (x in 0 until packed.width) {
                assertEquals(expanded.getRGB(x, y), packed.getRGB(x, y))
            }
        }
    }
}
