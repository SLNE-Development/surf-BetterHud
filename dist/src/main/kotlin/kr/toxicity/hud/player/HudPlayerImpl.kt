package kr.toxicity.hud.player

import kr.toxicity.command.SenderType
import kr.toxicity.hud.animation.smooth.ClientShaderClock
import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.configuration.HudComponentSupplier
import kr.toxicity.hud.api.configuration.HudObject
import kr.toxicity.hud.api.configuration.HudObjectType
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.player.HudPlayerHead
import kr.toxicity.hud.api.player.PointedLocation
import kr.toxicity.hud.api.popup.PopupIteratorGroup
import kr.toxicity.hud.api.popup.PopupUpdater
import kr.toxicity.hud.component.WidthComponentAccumulator
import kr.toxicity.hud.popup.PopupGroupRegistry
import kr.toxicity.hud.manager.*
import kr.toxicity.hud.util.*
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import java.util.concurrent.ConcurrentHashMap
import kotlin.collections.forEach

abstract class HudPlayerImpl : HudPlayer {
    internal val shaderClock = ClientShaderClock()
    private val locationSet = HashSet<PointedLocation>()
    private val componentMap = ConcurrentHashMap<HudObject.Identifier, HudComponentSupplier<*>>()

    @Volatile
    private var tick = 0L
    @Volatile
    private var last: WidthComponent = EMPTY_WIDTH_COMPONENT
    @Volatile
    private var additionalComp: WidthComponent? = null
    private val variable = ConcurrentHashMap<String, String>()
    private val popupGroup = ConcurrentHashMap<String, PopupIteratorGroup>()
    private val popupKey = ConcurrentHashMap<Any, PopupUpdater>()
    @Volatile
    private var color: BossBar.Color? = null
    @Volatile
    private var enabled = true
    private val pointers: MutableSet<PointedLocation> = OverridableSet(keyMapper = {
        it.name
    })

    private val bossBarUpdates = BossBarUpdateCache<Component, BossBar.Color>()
    private val updateCoalescer = UpdateCoalescer(::updateNow)

    private val task = HudPlayerTask {
        val speed = ConfigManagerImpl.tickSpeed
        if (speed > 0) asyncTaskTimer(1, speed) {
            update()
        } else null
    }
    private val autoSave = HudPlayerTask {
        asyncTaskTimer(ConfigManagerImpl.autoSaveTime, ConfigManagerImpl.autoSaveTime) {
            save()
        }
    }
    private val locationProvide = HudPlayerTask {
        asyncTaskTimer(ConfigManagerImpl.locationProvideTime, ConfigManagerImpl.locationProvideTime) {
            PlayerManagerImpl.provideLocation(this)
        }
    }

    protected fun inject() {
        HudObjectType.types().forEach { type ->
            type.defaultObjects().forEach { it.add(this) }
        }
        VOLATILE_CODE.inject(this, ShaderManagerImpl.barColor)
        bossBarUpdates.invalidate()
    }

    final override fun getHudComponent(): WidthComponent = last
    final override fun getAdditionalComponent(): WidthComponent? = additionalComp
    final override fun setAdditionalComponent(component: WidthComponent?) {
        additionalComp = component
        bossBarUpdates.invalidate()
    }

    final override fun getHudObjects(): MutableMap<HudObject.Identifier, HudComponentSupplier<*>> = componentMap

    final override fun getBarColor(): BossBar.Color? = color
    final override fun setBarColor(color: BossBar.Color?) {
        this.color = color
    }

    final override fun getPointedLocation(): MutableSet<PointedLocation> = locationSet

    final override fun cancelTick() {
        task.cancel()
    }

    final override fun startTick() {
        task.restart()
    }

    final override fun getPopupGroupIteratorMap(): MutableMap<String, PopupIteratorGroup> = popupGroup
    final override fun getPopupKeyMap(): MutableMap<Any, PopupUpdater> = popupKey

    final override fun getTick(): Long = tick
    final override fun getVariableMap(): MutableMap<String, String> = variable
    final override fun getHead(): HudPlayerHead = PlayerHeadManager.provideHead(name())
    final override fun isHudEnabled(): Boolean = enabled
    final override fun setHudEnabled(toEnable: Boolean) {
        enabled = toEnable
    }

    final override fun save() {
        val current = DatabaseManagerImpl.currentDatabase
        if (!current.isClosed) current.save(this)
    }

    protected abstract fun updatePlaceholder()

    final override fun update() {
        updateCoalescer.request()
    }

    // Retain the player monitor for existing integrations which synchronize on HudPlayer.
    // Contending update requests are coalesced before reaching this monitor.
    @Synchronized
    private fun updateNow() {
        if (updateCoalescer.isClosed) return
        updatePlaceholder()
        if (updateCoalescer.isClosed) return
        tick++
        val compList = ArrayList<WidthComponent>()

        if (enabled && !PLUGIN.isOnReload) {
            componentMap.entries.removeIf { (k, v) ->
                runCatching {
                    compList.addAll(v.get())
                    false
                }.handleFailure {
                    "Unable to update ${k}."
                }.getOrDefault(true)
            }
            popupGroup.forEach { (name, group) ->
                compList.addAll(PopupGroupRegistry.render(popupGroup, name, group))
            }
        }
        if (updateCoalescer.isClosed) return
        val revision = bossBarUpdates.revision()
        val additional = additionalComp
        if (compList.isNotEmpty() || additional != null) {
            additional?.let {
                compList += (-it.width / 2).toSpaceComponent() + it
            }
            val accumulator = WidthComponentAccumulator(NEGATIVE_ONE_SPACE_COMPONENT)
            for (component in compList) {
                accumulator.append(component)
                accumulator.appendSpace(-component.width)
            }
            val comp = accumulator.build().finalizeFont()
            last = comp

            sendBossBar(revision, comp.component.build())
        } else sendBossBar(revision, EMPTY_COMPONENT)
    }

    private fun sendBossBar(revision: Long, raw: Component) {
        val component = bossBarUpdates.compact(raw) { it.compact() }
        if (updateCoalescer.isClosed) return
        val targetColor = color ?: ShaderManagerImpl.barColor
        if (bossBarUpdates.isUnchanged(revision, component, targetColor)) return
        VOLATILE_CODE.showBossBar(this, targetColor, component)
        bossBarUpdates.recordSent(revision, component, targetColor)
    }

    override fun reload() {
        if (updateCoalescer.isClosed) return
        val popupNames = popups.toNonDefaultNames()
        val hudNames = huds.toNonDefaultNames()
        val compassNames = compasses.toNonDefaultNames()
        popupKey.clear()
        componentMap.clear()
        popupGroup.clear()

        HudObjectType.types().forEach { type ->
            type.defaultObjects().forEach { it.add(this) }
        }
        hudNames.toNonDefaultHud().forEach { it.add(this) }
        popupNames.toNonDefaultPopup().forEach { it.add(this) }
        compassNames.toNonDefaultCompass().forEach { it.add(this) }
        bossBarUpdates.invalidate()
        autoSave.restart()
        locationProvide.restart()
        startTick()
    }

    final override fun cancel() {
        updateCoalescer.close()
        task.close()
        autoSave.close()
        locationProvide.close()
        popupGroup.forEach {
            it.value.clear()
        }
        popupGroup.clear()
        popupKey.clear()
        VOLATILE_CODE.removeBossBar(this)
    }

    override fun type(): SenderType = SenderType.PLAYER

    override fun pointers(): MutableSet<PointedLocation> = pointers
}
