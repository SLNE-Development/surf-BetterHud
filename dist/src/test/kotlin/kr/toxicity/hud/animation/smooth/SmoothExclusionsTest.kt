package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.configuration.CommentedYamlDefaults
import kr.toxicity.hud.util.toYaml
import java.io.File
import kotlin.test.*

class SmoothExclusionsTest {
    private val defaults = File("../common-resources/smooth-animation.yml").readText()

    @Test
    fun newInstallationsAnimateBothCategories() {
        val yaml = defaults.byteInputStream().toYaml()
        assertTrue(yaml.getAsBoolean("enabled", false))
        val rules = SmoothExclusions(yaml)
        assertFalse(rules.popup("collectall_collect_item"))
        assertFalse(rules.progress("collectall_compact_item_fill"))
    }

    @Test
    fun oldListsNeverBecomeExclusionsAndExplicitDisableSurvives() {
        val old = "enabled: false\npopups: ['collectall_*']\nprogress-images: ['*']"
        val yaml = CommentedYamlDefaults.merge(old, defaults).byteInputStream().toYaml()
        assertFalse(yaml.getAsBoolean("enabled", true))
        val rules = SmoothExclusions(yaml)
        assertFalse(rules.popup("collectall_collect_item"))
        assertFalse(rules.popup("hns_alert_border"))
        assertFalse(rules.progress("collectall_compact_item_fill"))
    }

    @Test
    fun patternsMatchCompleteIdsAndAreIndependent() {
        val rules = SmoothExclusions("""
            excluded-popups: ['hns_*', 'a.b', 'exact']
            excluded-progress-images: ['*_mob_*']
        """.trimIndent().byteInputStream().toYaml())
        assertTrue(rules.popup("hns_alert_border"))
        assertTrue(rules.popup("a.b"))
        assertFalse(rules.popup("axb"))
        assertTrue(rules.popup("exact"))
        assertFalse(rules.popup("exact_suffix"))
        assertFalse(rules.progress("hns_alert_border"))
        assertTrue(rules.progress("collectall_compact_mob_fill"))
        assertFalse(rules.popup("collectall_compact_mob_fill"))
        assertFalse(rules.progress("collectall_compact_item_fill"))
    }

    @Test
    fun starExcludesWholeCategory() {
        val rules = SmoothExclusions("excluded-popups: ['*']".byteInputStream().toYaml())
        assertTrue(rules.popup("collectall_collect_item"))
        assertFalse(rules.progress("collectall_compact_item_fill"))
    }
}
