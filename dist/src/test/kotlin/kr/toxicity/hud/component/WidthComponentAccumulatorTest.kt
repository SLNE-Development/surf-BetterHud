package kr.toxicity.hud.component

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.util.NEGATIVE_ONE_SPACE_COMPONENT
import kr.toxicity.hud.util.toSpaceComponent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import kotlin.test.Test
import kotlin.test.assertEquals

class WidthComponentAccumulatorTest {
    @Test
    fun matchesExistingCompositionIncludingEmptyAndStyledComponents() {
        val components = listOf(
            WidthComponent(Component.text("abc").toBuilder().color(NamedTextColor.RED), 12),
            WidthComponent(Component.text(), 3),
            WidthComponent(Component.text().append(Component.text("nested")), 19),
            WidthComponent(Component.text("zero").toBuilder(), 0)
        )
        var expected = NEGATIVE_ONE_SPACE_COMPONENT
        val actual = WidthComponentAccumulator(NEGATIVE_ONE_SPACE_COMPONENT)
        for (component in components) {
            expected += component
            expected += (-component.width).toSpaceComponent()
            actual.append(component)
            actual.appendSpace(-component.width)
        }
        val result = actual.build()
        assertEquals(expected.width, result.width)
        assertEquals(expected.component.build(), result.component.build())
    }
}
