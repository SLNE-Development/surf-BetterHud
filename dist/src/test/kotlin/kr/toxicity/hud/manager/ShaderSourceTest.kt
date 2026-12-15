package kr.toxicity.hud.manager

import kotlin.test.Test
import kotlin.test.assertFailsWith

class ShaderSourceTest {
    @Test fun rejectsIncompleteSourcesBeforePublishingThePack() {
        val source = "#version 330\nvoid main() {}"
        validateShaderSource("text.vsh", source)
        for (invalid in listOf("", "#version 330", "void main() {}", "$source\n#CreateLayout",
            "$source\n#GenerateOtherMainMethod")) {
            assertFailsWith<IllegalArgumentException> { validateShaderSource("text.vsh", invalid) }
        }
    }
}
