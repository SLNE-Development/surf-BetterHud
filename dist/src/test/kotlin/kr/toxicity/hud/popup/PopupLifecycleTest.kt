package kr.toxicity.hud.popup

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.configuration.HudObjectType
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.popup.*
import kr.toxicity.hud.api.update.UpdateEvent
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class PopupLifecycleTest {
    @Test fun mappedRefreshCannotReviveAnExpiredIteratorBeforeUnlinking() {
        val lifetime = PopupLifetime(2)
        assertTrue(lifetime.advance())
        assertTrue(lifetime.refresh())
        assertTrue(lifetime.advance())
        assertFalse(lifetime.advance())
        assertFalse(lifetime.refresh())
        assertFalse(lifetime.advance())
        val permanent = PopupLifetime(-1)
        assertTrue(permanent.advance())
        assertTrue(permanent.refresh())
    }

    private class Iterator(private val label: String = "xp", private val unique: Boolean = false,
                           private val beforeIndex: () -> Unit = {},
                           private val condition: () -> Boolean = { true },
                           private val pushing: Boolean = false,
                           private val slots: Int = 1) : PopupIterator {
        private var position = -1
        private var priorityValue = -1
        private val removal = AtomicBoolean()
        val removed get() = removal.get()
        var renders = 0
        private val id = UUID.randomUUID()
        private val popup = object : Popup {
            override fun getName() = label
            override fun getGroupName() = "xp"
            override fun getMaxStack() = slots
            override fun isDefault() = false
            override fun getType(): HudObjectType<*> = error("unused")
            override fun tick() = 1L
            override fun frameType() = Popup.FrameType.LOCAL
            override fun show(reason: UpdateEvent, player: HudPlayer): PopupUpdater? = null
        }
        override fun parent() = popup
        override fun isUnique() = unique
        override fun markedAsRemoval() = removed
        override fun push() = pushing
        override fun getIndex(): Int { beforeIndex(); return position }
        override fun setIndex(index: Int) { position = index }
        override fun getMaxIndex() = slots - 1
        override fun available() = condition()
        override fun alwaysCheckCondition() = false
        override fun remove() { removal.set(true) }
        override fun canSave() = true
        override fun getUUID() = id
        override fun getSortType() = PopupSortType.LAST
        override fun getKey() = id
        override fun next(): List<WidthComponent> { renders++; return emptyList() }
        override fun name() = label
        override fun getPriority() = priorityValue
        override fun setPriority(priority: Int) { priorityValue = priority }
        override fun compareTo(other: PopupIterator) = position.compareTo(other.index)
    }

    @Test fun pushDuringConditionCannotMixOldAndNewSlots() {
        val group = PopupIteratorGroupImpl()
        val entered = CountDownLatch(1)
        val pushed = CountDownLatch(1)
        group.addIterator(Iterator("a", slots = 3))
        group.addIterator(Iterator("b", slots = 3, condition = {
            entered.countDown()
            check(pushed.await(5, TimeUnit.SECONDS))
            true
        }))
        group.addIterator(Iterator("c", slots = 3))
        fun frame() = buildList {
            group.renderFrame { entry, slot ->
                add(entry.name() to slot)
                emptyList()
            }
        }
        Executors.newSingleThreadExecutor().use { executor ->
            val render = executor.submit<List<Pair<String, Int>>> { frame() }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            try { group.addIterator(Iterator("d", pushing = true, slots = 3)) } finally { pushed.countDown() }
            assertEquals(listOf("a" to 0, "b" to 1, "c" to 2), render.get(5, TimeUnit.SECONDS))
            assertEquals(listOf("b" to 0, "c" to 1, "d" to 2), frame())
        }
    }

    @Test fun expiredEntryPromotesQueuedPopupInTheSameFrame() {
        val group = PopupIteratorGroupImpl()
        group.addIterator(Iterator(condition = { false }))
        val queued = Iterator("queued")
        group.addIterator(queued)
        group.next()
        assertEquals(1, queued.renders)
        assertEquals(0, queued.index)
    }

    @Test fun registrationPublishesOnlyAnOccupiedGroup() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        val entering = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val iterator = Iterator(beforeIndex = { entering.countDown(); check(resume.await(5, TimeUnit.SECONDS)) })
        Executors.newSingleThreadExecutor().use { executor ->
            val task = executor.submit<PopupIteratorGroup?> { PopupGroupRegistry.attach(groups, "xp", iterator) }
            assertTrue(entering.await(5, TimeUnit.SECONDS))
            try { assertFalse(groups.containsKey("xp")) } finally { resume.countDown() }
            val attached = task.get(5, TimeUnit.SECONDS)
            assertSame(groups["xp"], attached)
            assertTrue(PopupGroupRegistry.update(groups,"xp",groups.getValue("xp"),iterator) {})
        }
    }

    @Test fun emptyRenderKeepsLivePopupAndQueuedReplacement() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        val iterator = Iterator()
        val group = assertNotNull(PopupGroupRegistry.attach(groups,"xp",iterator))
        assertTrue(PopupGroupRegistry.render(groups,"xp",group).isEmpty())
        assertSame(group,groups["xp"])
        assertEquals(1,iterator.renders)
    }

    @Test fun removedIteratorCannotBlockSameSlotReplacement() {
        val group = PopupIteratorGroupImpl()
        val first = Iterator(); group.addIterator(first); first.remove()
        val second = Iterator("pair"); second.index=0; group.addIterator(second)
        assertEquals(1,group.index)
        group.next()
        assertEquals(1,second.renders)
        assertFalse(group.containsIterator(first))
        assertTrue(group.containsIterator(second))
    }

    @Test fun removedQueuedIteratorIsNotKeptForever() {
        val group = PopupIteratorGroupImpl()
        val first = Iterator(); val queued = Iterator("pair")
        group.addIterator(first); group.addIterator(queued); queued.remove(); group.next()
        assertEquals(1,group.index)
    }

    @Test fun staleUpdaterCannotRemoveOrUpdateReplacementGroup() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        val first = Iterator(); val old = assertNotNull(PopupGroupRegistry.attach(groups,"xp",first))
        groups.remove("xp")
        val replacement = Iterator(); val current = assertNotNull(PopupGroupRegistry.attach(groups,"xp",replacement))
        assertFalse(PopupGroupRegistry.update(groups,"xp",old,first) { fail("Detached updater ran") })
        PopupGroupRegistry.remove(groups,"xp",old,first)
        assertSame(current,groups["xp"])
        assertTrue(PopupGroupRegistry.update(groups,"xp",current,replacement) {})
    }

    @Test fun uniqueRejectionDoesNotReturnAnAttachedIterator() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        assertNotNull(PopupGroupRegistry.attach(groups,"xp",Iterator(unique=true)))
        val rejected = Iterator(unique=true)
        assertNull(PopupGroupRegistry.attach(groups,"xp",rejected))
        assertTrue(rejected.removed)
        assertEquals(1,groups.getValue("xp").index)
    }

    @Test fun conditionCanReenterGroupFromAnotherThread() {
        val group = PopupIteratorGroupImpl()
        val entered = CountDownLatch(1)
        val added = CountDownLatch(1)
        val iterator = Iterator(condition = {
            entered.countDown()
            check(added.await(5, TimeUnit.SECONDS))
            true
        })
        group.addIterator(iterator)
        Executors.newFixedThreadPool(2).use { executor ->
            val render = executor.submit<List<WidthComponent>> { group.next() }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val add = executor.submit {
                try { group.addIterator(Iterator("new")) } finally { added.countDown() }
            }
            add.get(5, TimeUnit.SECONDS)
            render.get(5, TimeUnit.SECONDS)
            assertEquals(2, group.index)
        }
    }

    @Test fun lastSortReusesFirstAvailablePositionAndPreservesExplicitGap() {
        val group = PopupIteratorGroupImpl()
        val first = Iterator()
        val distant = Iterator("distant").apply { index = 3 }
        val next = Iterator("next")
        group.addIterator(first)
        group.addIterator(distant)
        group.addIterator(next)
        assertEquals(0, first.index)
        assertEquals(1, next.index)
        assertEquals(3, distant.index)
    }

    @Test fun membershipStaysConsistentAfterPushAndClear() {
        val group = PopupIteratorGroupImpl()
        val first = Iterator()
        val second = Iterator("pushing", pushing = true)
        group.addIterator(first)
        group.addIterator(second)
        assertTrue(first.removed)
        assertFalse(group.containsIterator(first))
        assertTrue(group.containsIterator(second))
        assertEquals(1, group.index)
        group.next()
        assertEquals(1, second.renders)
        group.clear()
        assertFalse(group.containsIterator(second))
        assertEquals(0, group.index)
        assertTrue(second.removed)
    }

    @Test fun membershipPreventsAddingTheSameIteratorTwice() {
        val group = PopupIteratorGroupImpl()
        val iterator = Iterator()
        group.addIterator(iterator)
        group.addIterator(iterator)
        assertEquals(1, group.index)
        group.next()
        assertEquals(1, iterator.renders)
        group.removeIterator(iterator)
        assertFalse(group.containsIterator(iterator))
        assertEquals(0, group.index)
    }
}
