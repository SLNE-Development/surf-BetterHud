package kr.toxicity.hud.popup

import com.google.gson.JsonArray
import kr.toxicity.hud.api.configuration.HudObjectType
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.popup.Popup
import kr.toxicity.hud.api.popup.Popup.FrameType
import kr.toxicity.hud.api.popup.PopupIteratorGroup
import kr.toxicity.hud.api.popup.PopupSortType
import kr.toxicity.hud.api.popup.PopupUpdater
import kr.toxicity.hud.api.update.UpdateEvent
import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.configuration.HudConfiguration
import kr.toxicity.hud.equation.EquationPairLocation
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.manager.*
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.location.GuiLocation
import kr.toxicity.hud.placeholder.PlaceholderSource
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.util.*
import java.util.*
import java.util.concurrent.atomic.AtomicInteger

class PopupImpl(
    override val id: String,
    resource: GlobalResource,
    section: YamlObject
) : Popup, HudConfiguration, PlaceholderSource by PlaceholderSource.Impl(section) {
    val gui = GuiLocation(section)
    val move = section["move"]?.asObject()?.let {
        EquationPairLocation(it)
    } ?: EquationPairLocation.zero
    private val duration = section.getAsInt("duration", -1)
    private val group = section["group"]?.asString() ?: id
    private val unique = section.getAsBoolean("unique", false)
    private val queue = duration > 0 && section.getAsBoolean("queue", false)
    private val push = !queue && section.getAsBoolean("push", false)
    private val alwaysCheckCondition = queue && section.getAsBoolean("always-check-condition", true)
    private val default = ConfigManagerImpl.defaultPopup.contains(id) || section.getAsBoolean("default", false)
    private val keyMapping = section.getAsBoolean("key-mapping", false)
    private val index: ((UpdateEvent) -> (HudPlayer) -> Int)? = section["index"]?.asString()?.let {
        PlaceholderManagerImpl.find(it, this).assertNumber {
            "this index is not a number. it is ${clazz.simpleName}."
        }.let { placeholderBuilder ->
            { reason ->
                (placeholderBuilder build reason).let { placeholder ->
                    { player ->
                        (placeholder(player) as Number).toInt()
                    }
                }
            }
        }
    }
    private val tick = section.getAsLong("tick", 1)
    private val frameType = section.getAsString("frame-type", "local").uppercase().run {
        FrameType.valueOf(this)
    }

    private val imageEncoded = "popup_${name}_image".encodeKey(EncodeManager.EncodeNamespace.FONT)
    var array: JsonArray? = JsonArray()
    val imageKey = createAdventureKey(imageEncoded)

    private val spaces = intKeyMapOf<String>()
    private var imageChar = 0xCE000

    fun getOrCreateSpace(int: Int): String = spaces.computeIfAbsent(int) {
        newChar
    }

    val newChar
        get() = (++imageChar).parseChar()

    private val sortType = section["sort"]?.asString()?.let {
        PopupSortType.valueOf(it.uppercase())
    } ?: PopupSortType.LAST

    private val layouts = section["layouts"]?.asObject()?.let {
        val json = array.ifNull { "error is occurred." }
        var i = 0
        it.mapSubConfiguration { _, yamlObject ->
            val layout = yamlObject["name"]?.asString().ifNull { "name value not set." }
            var loc = GuiLocation(yamlObject)
            yamlObject["gui"]?.asObject()?.let { gui ->
                loc += GuiLocation(gui)
            }
            PopupLayout(
                ++i,
                json,
                LayoutManager.getLayout(layout).ifNull { "this layout doesn't exist: $layout" },
                this@PopupImpl,
                loc,
                yamlObject["pixel"]?.asObject()?.let { pixel ->
                    PixelLocation(pixel)
                } ?: PixelLocation.zero,
                resource.font,
            )
        }
    }.ifNull { "layouts configuration not set." }.ifEmpty {
        throw RuntimeException("layouts is empty.")
    }

    private val conditions = section.toConditions(this)

    init {
        val task = { event: UpdateEvent, uuid: UUID ->
            PlayerManagerImpl.getHudPlayer(uuid)?.let { player ->
                show(event, player)
            }
        }
        section["triggers"]?.asObject()?.forEachSubConfiguration { _, yamlObject ->
            TriggerManagerImpl.getTrigger(yamlObject).registerEvent { t, u ->
                task(u, t)
            }
        }
        section["hide-triggers"]?.asObject()?.forEachSubConfiguration { _, yamlObject ->
            TriggerManagerImpl.getTrigger(yamlObject).registerEvent { t, u ->
                PlayerManagerImpl.getHudPlayer(t)?.let {
                    hide(it)
                } == true
                task(u, t)
            }
        }
        array?.let { arr ->
            if (spaces.isNotEmpty()) arr.add(jsonObjectOf(
                "type" to "space",
                "advances" to jsonObjectOf(*spaces.map {
                    it.value to it.key
                }.toTypedArray())
            ))
            PackGenerator.addTask(resource.font + "$imageEncoded.json") {
                jsonObjectOf("providers" to arr).toByteArray()
            }
        }
        array = null
    }

    override fun getType(): HudObjectType<*> = HudObjectType.POPUP
    override fun tick(): Long = tick
    override fun frameType(): FrameType = frameType

    override fun getMaxStack(): Int = move.locations.size
    override fun show(reason: UpdateEvent, player: HudPlayer): PopupUpdater? {
        if (!keyMapping) return show0(reason, player)
        val key = reason.key
        val keys = player.popupKeyMap
        while (true) {
            val existing = keys[key] ?: break
            if (existing.update()) return null
            keys.remove(key, existing)
        }

        val candidate = show0(reason, player) ?: return null
        // Never hold the key-map lock while attaching/updating a popup group.
        // A concurrent show may have published another updater in the meantime.
        while (true) {
            val existing = keys.putIfAbsent(key, candidate)
            if (existing == null) {
                if (candidate.isAttached()) return candidate
                keys.remove(key, candidate)
                return null
            }
            if (existing.update()) {
                candidate.remove()
                return null
            }
            keys.remove(key, existing)
        }
    }

    private interface AttachedUpdater : PopupUpdater {
        fun isAttached(): Boolean
    }

    private fun show0(reason: UpdateEvent, player: HudPlayer): AttachedUpdater? {
        val key = reason.key
        val buildCondition = conditions build reason
        if (!buildCondition(player)) return null
        val elapsed = AtomicInteger()
        val cond = {
            (duration <= 0 || elapsed.incrementAndGet() < duration) && buildCondition(player)
        }
        val value = index?.invoke(reason)?.invoke(player) ?: -1
        lateinit var handle: AttachedUpdater
        val iterator = PopupIteratorImpl(
            reason,
            player,
            layouts,
            this,
            unique,
            lastIndex,
            key,
            sortType,
            id,
            queue,
            push,
            alwaysCheckCondition,
            value,
            cond,
            {
                if (keyMapping) player.popupKeyMap.remove(key, handle)
            }
        )
        var attached: PopupIteratorGroup? = null
        val groups = player.popupGroupIteratorMap
        handle = object : AttachedUpdater {
            override fun isAttached(): Boolean {
                val current = attached ?: return false
                return PopupGroupRegistry.isAttached(groups, group, current, iterator)
            }

            override fun update(): Boolean {
                val current = attached ?: return false
                return PopupGroupRegistry.update(groups, group, current, iterator) {
                    elapsed.set(0)
                }
            }

            override fun remove() {
                val current = attached
                if (current == null) iterator.remove()
                else PopupGroupRegistry.remove(groups, group, current, iterator)
            }

            override fun getIndex(): Int = iterator.index
            override fun setIndex(index: Int) {
                iterator.priority = index.coerceAtMost(iterator.maxIndex)
            }
        }
        attached = PopupGroupRegistry.attach(groups, group, iterator) ?: return null
        return handle
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as PopupImpl

        return id == other.id
    }

    override fun getName(): String = id
    override fun getGroupName(): String = group
    override fun hashCode(): Int = id.hashCode()
    override fun isDefault(): Boolean = default
}
