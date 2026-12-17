package kr.toxicity.hud.util

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kr.toxicity.hud.manager.ConfigManagerImpl

/** Minecraft's map decoder scans earlier keys on insertion. Bound the scan per provider. */
internal class SpaceProviders(
    val providers: JsonArray = JsonArray(),
    private val split: Boolean = ConfigManagerImpl.surf.enabled
) {
    private var advances = JsonObject()

    fun add(character: String, advance: Int) {
        if (split && advances.size() == 256) advances = JsonObject()
        if (advances.size() == 0) providers.add(jsonObjectOf("type" to "space", "advances" to advances))
        advances.addProperty(character, advance)
    }
}
