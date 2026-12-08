package kr.toxicity.hud.pack.optimization

import kotlin.test.*

class SharedPlacementRegistryTest {
    @Test
    fun existingAddressesRemainUsableAndRepeatedOverflowIsCountedSeparately() {
        val registry = SharedPlacementRegistry<Int, String>(2)
        assertTrue(registry.canAccept(9))
        assertEquals("nine", registry.getOrPut(9) { "nine" })
        assertTrue(registry.canAccept(1))
        registry.getOrPut(1) { "one" }
        assertTrue(registry.canAccept(9))
        assertEquals("nine", registry.getOrPut(9) { error("must reuse address") })
        repeat(3) { assertFalse(registry.canAccept(3)) }
        assertFalse(registry.canAccept(7))
        assertEquals(2, registry.size)
        assertEquals(listOf(1, 9), registry.entries.map { it.key })
        assertEquals(2, registry.rejectedAddresses)
        assertEquals(4, registry.rejectedUses)
        assertFailsWith<IllegalArgumentException> { registry.getOrPut(3) { "overflow" } }
    }

    @Test
    fun largerBudgetsKeepTheSameSortedAddressOrderAndAllowAdditionalPlacements() {
        val registry = SharedPlacementRegistry<Int, Int>(256)
        for (key in 256 downTo 1) {
            assertTrue(registry.canAccept(key))
            registry.getOrPut(key) { key }
        }
        assertEquals((1..256).toList(), registry.entries.map { it.key })
        assertEquals(0, registry.rejectedAddresses)
        assertFalse(registry.canAccept(257))
        assertEquals(1, registry.rejectedAddresses)
        assertFailsWith<IllegalArgumentException> { SharedPlacementRegistry<Int, Int>(513) }
    }
}
