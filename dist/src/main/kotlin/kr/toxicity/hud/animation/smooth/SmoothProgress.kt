package kr.toxicity.hud.animation.smooth

import com.google.gson.JsonArray
import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.shader.HudShader
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.update.UpdateEvent
import kr.toxicity.hud.image.ImageComponent
import kr.toxicity.hud.layout.ImageLayout
import kr.toxicity.hud.util.*
import net.kyori.adventure.text.format.TextColor
import kotlin.math.roundToInt

/** A single player's listener. RGB carries the two fill levels and a cyclic start or settled sentinel. */
internal class SmoothProgress(private val duration: Int, private val delay: Int) {
    companion object {
        const val PERIOD = 240
        private const val SETTLE_MARGIN = 5
    }
    private var from = 0
    private var to = -1
    private var start = 0L
    private var previous: ClientShaderClock.Reading? = null

    fun reset() { previous = null }

    fun sample(value: Double, clock: ClientShaderClock.Reading): Int {
        val target = (value.coerceIn(0.0, 1.0) * 255).roundToInt()
        val last = previous
        previous = clock
        val now = clock.gameTime
        if (last == null || last.epoch != clock.epoch || last.revision != clock.revision || now < last.gameTime) {
            from = target
            to = target
        } else if (target != to) {
            val next = now + delay
            val fraction = ((next - start).toDouble() / duration).coerceIn(0.0, 1.0)
            from = (from + (to - from) * fraction).roundToInt()
            to = target
            start = next
        }
        if (now - start >= duration + SETTLE_MARGIN) from = to
        val stamp = if (from == to) PERIOD else (start % PERIOD).toInt()
        return (from shl 16) or (to shl 8) or stamp
    }
}

internal fun ImageLayout.supportsProgress(): Boolean {
    val scale = renderScale.scale
    return SmoothEntryRendering.animatesProgress(source.id) && source.leftSplit &&
        source.listener != null && source.children.isEmpty() && source.follow == null && follow == null &&
        stack == null && maxStack == null && property == 0 && outline == 0 && color.value() == 0xffffff &&
        scale.x == 1.0 && scale.y == 1.0 && !scale.staticScale && tick in 1..20
}

internal fun ImageLayout.progressRenderer(
    original: ImageComponent, shader: HudShader, ascent: Int, font: Key,
    array: JsonArray, negativeSpace: String, nextChar: () -> String
): ProgressRenderer? {
    if (!supportsProgress()) return null
    val full = original.images.last()
    val width = full.component.width
    if (width !in 4..255 || full.pixel !in -2048..2048) return null
    val texture = source.image.last()
    val height = (texture.image.image.height * scale * source.scale).roundToInt()
    val char = nextChar()
    val smooth = shader.copy(progressCenter = full.pixel + width / 2 - 1)
    createAscent(smooth, ascent) { y ->
        array += jsonObjectOf(
            "type" to "bitmap", "file" to "$NAME_SPACE_ENCODED:${texture.name}",
            "ascent" to y, "height" to height, "chars" to jsonArrayOf(char)
        )
    }
    info("Smooth progress: registered ${source.id} ($width px).")
    val glyph = WidthComponent(Component.text().font(font).content("$char$negativeSpace"), width)
    return ProgressRenderer(this, original, glyph.toPixelComponent(full.pixel))
}

internal class ProgressRenderer(
    private val layout: ImageLayout,
    private val original: ImageComponent,
    private val glyph: PixelComponent
) {
    private val duration = SmoothEntryRendering.progressTicks
    private val delay = SmoothEntryRendering.presentationDelay

    fun bind(event: UpdateEvent, player: HudPlayer): (Long) -> PixelComponent {
        val visible = layout.conditions build event
        val tint = layout.colorOverrides(event)
        val listener = original.listener(event)
        val progress = SmoothProgress(duration, delay)
        var last = -1
        var cached = EMPTY_PIXEL_COMPONENT
        return tickProvide<HudPlayer, PixelComponent>(layout.tick) render@ { _, frame ->
            if (!visible(player)) {
                if (layout.clearListener) listener.clear(player)
                progress.reset()
                return@render EMPTY_PIXEL_COMPONENT
            }
            val value = listener.getValue(player)
            val color = tint(player)
            val clock = SmoothClockObserver.read(player)
            if (clock == null || !value.isFinite() || value < 0 || color != null && color.value() != 0xffffff) {
                progress.reset()
                val index = if (value.isNaN()) 0 else (value * original.images.lastIndex).roundToInt()
                val image = if (index < 0) original choose frame else original.images[index.coerceAtMost(original.images.lastIndex)]
                return@render image.copy().shadow(0).applyColor(color)
            }
            val payload = progress.sample(value, clock)
            if (payload != last) {
                cached = glyph.copy().shadow(0)
                cached.component.component.color(TextColor.color(payload))
                last = payload
            }
            cached
        }(player)
    }
}
