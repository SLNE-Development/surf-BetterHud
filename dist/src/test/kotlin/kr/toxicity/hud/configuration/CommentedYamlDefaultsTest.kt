package kr.toxicity.hud.configuration

import org.yaml.snakeyaml.Yaml
import kotlin.test.*

class CommentedYamlDefaultsTest {
    private val defaults = """
        # Default header
        enabled: false # Enable the feature
        # Address budget
        limit: 128
        info:
          # Host to connect to
          host: localhost
          port: 3306
        names: []
    """.trimIndent() + "\n"

    private fun values(source: String) = Yaml().load<Map<String, Any>>(source)

    @Test
    fun aNewFileKeepsTheBundledTemplateExactly() {
        assertEquals(defaults, CommentedYamlDefaults.merge(null, defaults))
        assertEquals(defaults, CommentedYamlDefaults.merge("", defaults))
        val comments = CommentedYamlDefaults.merge("# My server\n", defaults)
        assertTrue(comments.startsWith("# My server\n"))
        assertEquals(values(defaults), values(comments))
    }

    @Test
    fun existingValuesAndCustomCommentsSurviveWhileMissingDefaultsAreAdded() {
        val source = """
            enabled: true # My setting
            info:
              host: example.org
              extra: keep me
            custom:
              - 1
              - 2
        """.trimIndent() + "\n"
        val merged = CommentedYamlDefaults.merge(source, defaults)
        assertEquals(true, values(merged)["enabled"])
        assertEquals(128, values(merged)["limit"])
        assertEquals(mapOf("host" to "example.org", "extra" to "keep me"), values(merged)["info"])
        assertEquals(listOf(1, 2), values(merged)["custom"])
        assertEquals(emptyList<Any>(), values(merged)["names"])
        assertTrue("# My setting" in merged)
        assertTrue("# Address budget" in merged)
        assertTrue("# Host to connect to" in merged)
        assertEquals(merged, CommentedYamlDefaults.merge(merged, defaults))
    }

    @Test
    fun uncommentedExistingKeysReceiveBlockAndInlineDocumentation() {
        val source = "enabled: true\nlimit: 512\ninfo: {host: other}\nnames: []\n"
        val merged = CommentedYamlDefaults.merge(source, defaults)
        assertEquals(values(source), values(merged))
        assertTrue("# Default header" in merged)
        assertTrue("# Enable the feature" in merged)
        assertTrue("# Address budget" in merged)
        assertEquals(merged, CommentedYamlDefaults.merge(merged, defaults))
    }

    @Test
    fun explicitNullReceivesDefaultWithoutDroppingItsComment() {
        val merged = CommentedYamlDefaults.merge("limit: null # My comment\n", defaults)
        assertEquals(128, values(merged)["limit"])
        assertTrue("# My comment" in merged)
    }

    @Test
    fun multilineValuesAndAliasesSurviveAndExistingMergeKeysWin() {
        val source = """
            inherited: &base
              enabled: true
            <<: *base
            note: |-
              a # literal
              b
            info:
              host: example.org
        """.trimIndent() + "\n"
        val merged = CommentedYamlDefaults.merge(source, defaults)
        assertEquals(true, values(merged)["enabled"])
        assertEquals("a # literal\nb", values(merged)["note"])
        assertEquals(mapOf("enabled" to true), values(merged)["inherited"])
        assertEquals(mapOf("host" to "example.org"), values(merged)["info"])
    }

    @Test
    fun invalidOrNonMappingConfigurationsAreNotRewritten() {
        assertFails { CommentedYamlDefaults.merge("enabled: [", defaults) }
        assertFailsWith<IllegalArgumentException> { CommentedYamlDefaults.merge("- not a mapping", defaults) }
    }
}
