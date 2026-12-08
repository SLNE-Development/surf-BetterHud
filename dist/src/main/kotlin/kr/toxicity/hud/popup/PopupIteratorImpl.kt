package kr.toxicity.hud.popup

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.popup.Popup
import kr.toxicity.hud.api.popup.Popup.FrameType.*
import kr.toxicity.hud.api.popup.PopupIterator
import kr.toxicity.hud.api.popup.PopupSortType
import kr.toxicity.hud.api.update.PopupUpdateEvent
import kr.toxicity.hud.api.update.UpdateEvent
import kr.toxicity.hud.util.Runner
import kr.toxicity.hud.util.runByTick
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean

class PopupIteratorImpl(
    reason: UpdateEvent,
    private val player: HudPlayer,
    layouts: List<PopupLayout>,
    private val parent: Popup,
    private val unique: Boolean,
    private val maxIndex: Int,
    private val key: Any,
    private val sortType: PopupSortType,
    private val name: String,
    private val save: Boolean,
    private val push: Boolean,
    private val alwaysCheckCondition: Boolean,
    @Volatile private var value: Int,
    private val condition: () -> Boolean,
    private val removeTask: () -> Unit,
) : PopupIterator {
    private var tick = 0L
    @Volatile private var i = -1
    private val removal = AtomicBoolean(false)
    private val id = UUID.randomUUID()

    private val valueMap = run {
        val newReason = PopupUpdateEvent(reason, this)
        layouts.map {
            it.getComponent(newReason) {
                tick
            }
        }
    }

    override fun parent(): Popup = parent

    override fun getMaxIndex(): Int = maxIndex
    override fun getUUID(): UUID = id

    override fun getSortType(): PopupSortType {
        return sortType
    }

    override fun isUnique(): Boolean = unique

    override fun push(): Boolean = push

    override fun canSave(): Boolean = save
    override fun alwaysCheckCondition(): Boolean = alwaysCheckCondition
    override fun getIndex(): Int = i
    override fun setIndex(index: Int) {
        i = index
    }
    override fun available() = condition()
    override fun getKey(): Any = key

    private var _i = -1
    private var mappedPriority = Int.MIN_VALUE
    private var _mapper = emptyList<Runner<WidthComponent>>()
    override fun next(): List<WidthComponent> = renderAt(i)

    // Called by the single HUD render worker with a valid snapshot of the slot.
    // Other threads only publish position/priority; they never rebuild the mapper.
    internal fun renderAt(position: Int): List<WidthComponent> {
        if (position !in 0..maxIndex || markedAsRemoval()) return emptyList()
        val priority = value.coerceAtMost(maxIndex)
        if (_i != position || mappedPriority != priority) {
            _i = position
            mappedPriority = priority
            refreshMapper()
        }
        val r = _mapper.map {
            it()
        }
        tick++
        return r
    }

    override fun markedAsRemoval(): Boolean = removal.get()
    override fun remove() {
        if (removal.compareAndSet(false, true)) removeTask()
    }

    override fun getPriority(): Int = value
    override fun setPriority(priority: Int) {
        value = priority
    }
    override fun name(): String = name
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as PopupIteratorImpl

        return id == other.id
    }

    override fun hashCode(): Int {
        return id.hashCode()
    }

    override fun compareTo(other: PopupIterator): Int {
        return i.compareTo(other.index)
    }

    private fun refreshMapper() {
        _mapper = valueMap.map {
            runByTick(parent.tick(), when (parent.frameType()) {
                GLOBAL -> { { player.tick } }
                LOCAL -> { { tick } }
            }, it(player, if (mappedPriority >= 0) mappedPriority else _i))
        }
    }
}
