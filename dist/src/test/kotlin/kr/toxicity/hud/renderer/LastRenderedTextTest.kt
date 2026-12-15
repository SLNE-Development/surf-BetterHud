package kr.toxicity.hud.renderer

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.layout.BackgroundLayout
import kr.toxicity.hud.util.applyColor
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class LastRenderedTextTest {
    @Test fun cacheHitPreservesRootStyleAndNestedComponents() {
        val cache = LastRenderedText {
            render(it).also { value ->
                value.component.component.color(NamedTextColor.GREEN).append(Component.text("child"))
            }
        }
        val original = cache.render("root").component.component.build()
        assertEquals(original, cache.render("root").component.component.build())
    }

    private fun render(text: String) = PixelComponent(WidthComponent(Component.text().content(text), text.length), -3)

    @Test fun playerOverridesNeverMutateCachedTextOrSharedImages() {
        var builds = 0
        val cache = LastRenderedText { builds++; render(it) }
        cache.render("123").applyColor(NamedTextColor.RED)
        val next = cache.render("123")
        assertNull(next.component.component.build().color())
        assertEquals(3, next.component.width)
        assertEquals(-3, next.pixel)
        assertEquals(1, builds)
        assertEquals("456", cache.render("456").component.component.content())
        cache.render("123")
        assertEquals(3, builds)
        val image = render("icon")
        val colored = image.withImageColor(NamedTextColor.BLUE)
        assertEquals(NamedTextColor.BLUE, colored.component.component.build().color())
        assertNull(image.withImageColor(null).component.component.build().color())
        assertSame(image, image.withImageColor(NamedTextColor.WHITE))
    }

    @Test fun concurrentMissesNeverMixPlayers() {
        val cache = LastRenderedText(::render)
        Executors.newFixedThreadPool(6).use { pool ->
            List(300) { index ->
                pool.submit {
                    repeat(20) {
                        val text = "player-$index"
                        val result = cache.render(text).component
                        assertEquals(text, result.component.content())
                        assertEquals(text.length, result.width)
                        result.component.content("mutated")
                    }
                }
            }.forEach { it.get(10, TimeUnit.SECONDS) }
        }
    }

    @Test fun zeroWidthBackgroundCannotHangTheRenderer() {
        val empty = render("").component
        assertFailsWith<IllegalArgumentException> { BackgroundLayout(0, empty, empty, empty) }
    }
}
