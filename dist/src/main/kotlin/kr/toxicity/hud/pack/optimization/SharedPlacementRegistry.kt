package kr.toxicity.hud.pack.optimization

import java.util.TreeMap
import java.util.TreeSet

/**
 * Reload-local registry. The caller serializes access along with font and shader
 * registration. Keep accepted and rejected keys ordered by the same comparison,
 * so repeated overflow addresses do not inflate the distinct-address count.
 */
internal class SharedPlacementRegistry<K : Comparable<K>, V : Any>(val limit: Int) {
    init {
        require(limit in 1..SharedGlyphAddress.MAX_LIMIT)
    }

    private val accepted = TreeMap<K, V>()
    private val rejected = TreeSet<K>()
    val size: Int get() = accepted.size
    val entries: Set<Map.Entry<K, V>> get() = accepted.entries
    val rejectedAddresses: Int get() = rejected.size
    var rejectedUses = 0
        private set

    fun canAccept(key: K): Boolean {
        if (accepted.containsKey(key) || size < limit) return true
        rejected.add(key)
        rejectedUses++
        return false
    }

    fun getOrPut(key: K, create: () -> V): V {
        require(accepted.containsKey(key) || size < limit) { "Shared Unicode address budget exhausted." }
        return accepted.getOrPut(key, create)
    }
}
