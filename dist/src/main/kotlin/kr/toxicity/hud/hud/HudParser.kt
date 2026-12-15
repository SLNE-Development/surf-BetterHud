package kr.toxicity.hud.hud

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.update.UpdateEvent
import kr.toxicity.hud.component.LayoutComponentContainer
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.layout.LayoutGroup
import kr.toxicity.hud.layout.enums.LayoutAlign
import kr.toxicity.hud.layout.enums.LayoutOffset
import kr.toxicity.hud.location.GuiLocation
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.util.EMPTY_WIDTH_COMPONENT
import kr.toxicity.hud.util.Runner

class HudParser(
    hud: HudImpl,
    resource: GlobalResource,
    private val layout: LayoutGroup,
    gui: GuiLocation,
    pixel: PixelLocation
) {
    private val imageElement = layout.image.map { image ->
        HudImageParser(hud, image, gui, pixel, layout.align == LayoutAlign.LEFT &&
            layout.offset == LayoutOffset.LEFT && layout.animation.location.size == 1)
    }
    private val textElement = layout.text.mapIndexed { index, textLayout ->
        HudTextParser(index + 1, hud, resource, textLayout, gui, pixel)
    }
    private val headElement = layout.head.map { image ->
        HudHeadParser(hud, image, gui, pixel)
    }

    private val elements = listOf(
        imageElement,
        textElement,
        headElement
    ).flatten()

    val conditions = layout.conditions build UpdateEvent.EMPTY

    private val max = imageElement.maxOfOrNull {
        it.max
    } ?: 0

    fun getComponent(player: HudPlayer): Runner<WidthComponent> {
        val renderer = elements.map {
            it.render(player)
        }
        return Runner {
            if (conditions(player)) {
                val f = player.tick
                LayoutComponentContainer(layout.offset, layout.align, max)
                    .appendRendered(renderer, f)
                    .build()
            } else EMPTY_WIDTH_COMPONENT
        }
    }
}
