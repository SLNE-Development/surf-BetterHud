package kr.toxicity.hud.text

import kr.toxicity.hud.layout.BackgroundLayout
import kr.toxicity.hud.layout.HudLayout
import kr.toxicity.hud.pack.optimization.SharedTextOffset
import net.kyori.adventure.key.Key

//TODO replace it to proper background in the future.
class BackgroundKey(
    val key: Key,
    val background: BackgroundLayout?
) {
    // Set during layout construction; legacy constructors and public API stay unchanged.
    internal var sharedOffset: SharedTextOffset? = null
    internal var textKey: Key = key
        private set

    /** Keep the legacy background glyphs and their metrics, but draw the text with its shared font. */
    internal fun withSharedText(shared: BackgroundKey): BackgroundKey {
        require(background != null && shared.background == null && shared.sharedOffset != null)
        return BackgroundKey(key, background).also {
            it.textKey = shared.textKey
            it.sharedOffset = shared.sharedOffset
        }
    }
}

/** A background-only provider cannot be reused as a full legacy text font. */
internal data class BackgroundOnlyIdentifier(val delegate: HudLayout.Identifier) : HudLayout.Identifier by delegate