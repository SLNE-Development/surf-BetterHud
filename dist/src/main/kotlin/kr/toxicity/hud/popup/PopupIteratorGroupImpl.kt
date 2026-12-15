package kr.toxicity.hud.popup

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.popup.PopupIterator
import kr.toxicity.hud.api.popup.PopupIteratorGroup
import kr.toxicity.hud.api.popup.PopupSortType
import java.util.Collections
import java.util.IdentityHashMap

class PopupIteratorGroupImpl : PopupIteratorGroup {
    // Indices change when popups move. They cannot serve as TreeSet identity.
    private val source = ArrayList<PopupIterator>()
    // Guard both structures with the source monitor. Membership uses identity, not mutable indices.
    private val members = Collections.newSetFromMap(IdentityHashMap<PopupIterator, Boolean>())

    override fun addIterator(iterator: PopupIterator) {
        val removed = ArrayList<PopupIterator>()
        synchronized(source) {
            var position = 0
            while (position < source.size) {
                val current = source[position]
                if (current.markedAsRemoval()) {
                    removeAtLocked(position)
                    removed.add(current)
                } else position++
            }

            if (members.contains(iterator)) return@synchronized
            if (iterator.markedAsRemoval() || (iterator.isUnique && source.any { it.name() == iterator.name() })) {
                removed.add(iterator)
                return@synchronized
            }

            val index = if (iterator.index >= 0) iterator.index else when (iterator.sortType) {
                PopupSortType.FIRST -> 0
                PopupSortType.LAST -> {
                    var free = 0
                    for (current in source) {
                        if (current.index == free) free++
                        else if (current.index > free) break
                    }
                    free
                }
            }
            iterator.index = index
            // Shift only the occupied run beginning at the requested index.
            var occupied = index
            for (current in source) {
                if (current.index < occupied) continue
                if (current.index != occupied) break
                current.index = ++occupied
            }

            if (iterator.index >= iterator.parent().maxStack && iterator.push()) {
                val shift = iterator.index - iterator.parent().maxStack + 1
                val entries = source.iterator()
                while (entries.hasNext()) {
                    val current = entries.next()
                    if (current.priority < 0) {
                        current.index -= shift
                        if (current.index < 0) {
                            entries.remove()
                            members.remove(current)
                            removed.add(current)
                        }
                    }
                }
                iterator.index -= shift
            }

            source.add(iterator)
            members.add(iterator)
            source.sortBy { it.index }
        }
        removed.forEach { it.remove() }
    }

    internal fun containsIterator(iterator: PopupIterator): Boolean = synchronized(source) {
        !iterator.markedAsRemoval() && members.contains(iterator)
    }

    internal fun removeIterator(iterator: PopupIterator): Boolean {
        val removed = synchronized(source) {
            val position = source.indexOfFirst { it === iterator }
            if (position >= 0) removeAtLocked(position)
            position >= 0
        }
        iterator.remove()
        return removed
    }

    private fun removeAtLocked(position: Int) {
        members.remove(source.removeAt(position))
        for (index in position until source.size) source[index].index--
    }

    override fun clear() {
        val removed = synchronized(source) {
            source.toList().also {
                source.clear()
                members.clear()
            }
        }
        removed.forEach { it.remove() }
    }

    override fun next(): List<WidthComponent> = renderFrame { iterator, position ->
        if (iterator is PopupIteratorImpl) iterator.renderAt(position) else iterator.next()
    }

    internal fun renderFrame(render: (PopupIterator, Int) -> List<WidthComponent>): List<WidthComponent> {
        // A concurrent push can move multiple slots during a condition callback. Only this
        // frame's own removals promote queued entries into its captured positions.
        val snapshot: Array<PopupIterator>
        val positions: IntArray
        synchronized(source) {
            snapshot = source.toTypedArray()
            positions = IntArray(snapshot.size) { snapshot[it].index }
        }
        val result = ArrayList<WidthComponent>()
        var removed = 0
        for ((index, iterator) in snapshot.withIndex()) {
            if (!synchronized(source) { members.contains(iterator) }) continue
            val position = positions[index] - removed

            // Conditions and renderer callbacks can themselves call the popup API.
            // Neither callback may run while holding the collection monitor.
            val remove = when {
                iterator.markedAsRemoval() || position < 0 -> true
                position > iterator.maxIndex -> !iterator.canSave() ||
                    (iterator.alwaysCheckCondition() && !iterator.available())
                !iterator.available() -> true
                else -> {
                    if (containsIterator(iterator)) {
                        val rendered = render(iterator, position)
                        if (containsIterator(iterator)) result.addAll(rendered)
                    }
                    false
                }
            }
            if (remove && removeIterator(iterator)) removed++
        }
        return result
    }

    override fun contains(name: String): Boolean = synchronized(source) {
        source.any { !it.markedAsRemoval() && it.name() == name }
    }

    override fun getIndex(): Int = synchronized(source) { source.size }
}
