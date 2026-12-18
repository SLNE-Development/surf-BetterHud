package kr.toxicity.hud.pack

import com.google.gson.JsonParser
import kr.toxicity.hud.util.TEXT_IMAGE_START_CODEPOINT
import kr.toxicity.hud.util.jsonObjectOf
import kotlin.test.*

class BackgroundFontsTest {
    private val directory = listOf("assets", "hud", "font")
    private val fonts = BackgroundFonts()
    private val files = mutableMapOf<List<String>, () -> ByteArray>()

    private fun allocate(path: List<String> = directory) = fonts.allocate(path) { name, encode ->
        assertNull(files.put(name, encode))
    }

    @Test
    fun assignsDisjointTriplesAndCollectsDeferredShaderCallbacks() {
        val slots = List(33) { allocate() }
        assertEquals(2, files.size)
        assertEquals(32, slots.count { it.name == slots.first().name })
        assertNotEquals(slots.first().name, slots.last().name)
        assertEquals(TEXT_IMAGE_START_CODEPOINT, slots.last().base)
        slots.reversed().forEach { slot ->
            for (offset in 1..3) slot.providers.add(jsonObjectOf("code" to slot.base + offset))
        }
        for ((name, group) in slots.groupBy { it.name }) {
            val bytes = files.getValue(directory + "$name.json")()
            val providers = JsonParser.parseString(bytes.decodeToString()).asJsonObject.getAsJsonArray("providers")
            assertEquals((1..group.size * 3).map { TEXT_IMAGE_START_CODEPOINT + it },
                providers.map { it.asJsonObject["code"].asInt })
        }
    }

    @Test
    fun isolatesDirectoriesAndResetsBetweenReloads() {
        val first = allocate()
        assertEquals(first.base, allocate(listOf("assets", "other", "font")).base)
        assertEquals(2, files.size)
        fonts.clear()
        files.clear()
        val next = allocate()
        assertEquals(first.name, next.name)
        assertEquals(first.base, next.base)
        assertNotSame(first.providers, next.providers)
    }
}
