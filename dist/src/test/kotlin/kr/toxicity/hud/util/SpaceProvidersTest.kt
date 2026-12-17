package kr.toxicity.hud.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SpaceProvidersTest {
    @Test
    fun preservesSplitterAndEverySignedOffset() {
        val splitter = jsonObjectOf("type" to "bitmap")
        val writer = SpaceProviders(jsonArrayOf(splitter), split = true)
        val offsets = -8192..8192
        for (i in offsets) writer.add((0xD0000 + i).parseChar(), i)

        assertSame(splitter, writer.providers[0])
        val chunks = writer.providers.drop(1).map {
            val provider = it.asJsonObject
            assertEquals("space", provider["type"].asString)
            provider.getAsJsonObject("advances")
        }
        assertEquals(List(64) { 256 } + 1, chunks.map { it.size() })
        val entries = chunks.flatMap { it.entrySet() }
        assertEquals(offsets.map { 0xD0000 + it }, entries.map { it.key.codePointAt(0) })
        assertEquals(offsets.toList(), entries.map { it.value.asInt })
    }

    @Test
    fun exactMultiplesAndEmptyInputsDoNotAppendEmptyProviders() {
        val writer = SpaceProviders(split = true)
        assertEquals(0, writer.providers.size())
        repeat(512) { writer.add((0x10000 + it).parseChar(), it) }
        assertEquals(2, writer.providers.size())
        writer.providers.forEach { assertEquals(256, it.asJsonObject.getAsJsonObject("advances").size()) }
    }

    @Test
    fun disabledOptimizationPreservesSingleProvider() {
        val writer = SpaceProviders(split = false)
        val expected = buildJsonObject {
            repeat(513) {
                val key = (0x10000 + it).parseChar()
                writer.add(key, -it)
                addProperty(key, -it)
            }
        }
        assertEquals(jsonArrayOf(jsonObjectOf("type" to "space", "advances" to expected)), writer.providers)
    }
}
