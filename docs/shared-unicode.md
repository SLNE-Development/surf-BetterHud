# Shared Unicode rendering (experimental, opt-in)

Enable `pack-optimizations` and `share-unicode-glyphs` in [surf.yml](../common-resources/surf.yml) to share Unicode fonts across compatible HUD and popup placements. This adapts the address-space approach from [BetterHud-FOTIA](https://github.com/Ti-Avanti/BetterHud-FOTIA). Use the same configuration, layouts, BetterHud version and final generated pack on every renderer and resource-pack generator. An upstream plugin requires a pack with shared Unicode disabled.

The generated bitmap providers retain all characters, dimensions and relative ascents. Paired space glyphs carry zero-net-width layout addresses, and the vertex shader decodes those addresses only for the reserved shared glyph band. By default up to 128 distinct placements use the shared renderer; additional placements, custom bitmap fonts, backgrounds (unless enabled separately), large offsets and unusually wide configured split widths keep the old path. An individual text layout can set `share-unicode-glyphs: false`. Use the legacy path for text with unusually long lines, extreme group offsets, custom decorations, or custom shaders that depend on the original encoded coordinates. Visible shared text must stay within +/-4096 logical pixels of the bossbar origin (address stride 8192). Unbounded single-line layouts must enforce that limit in their input.

## Text with backgrounds

Set `share-unicode-backgrounds: true` together with `share-unicode-glyphs: true` on all servers to share the text font of layouts with a background. The background keeps its original left/body/right glyph metrics, shader, color handling and font, without duplicating the full text font. Only the text receives address markers. The same address budget applies; overflow still uses the full legacy renderer. The option defaults to false to preserve existing shared-Unicode packs. Regenerate and test the merged resource pack before deployment.

### Batching background fonts

With shared Unicode text and backgrounds enabled, `batch-background-fonts: true` puts up to
32 background-only layouts in one font. Each layout gets three dedicated characters for
the left edge, right edge and repeating body. Text, smooth-only variants and legacy
fallbacks keep their existing fonts. The generated names `surf_background_<number>`
are reserved for these batches.

This changes font IDs and character assignments. Keep the option off until the generator
and all rendering servers run the same build with identical layout configuration. Enable
it together and distribute a freshly generated merged pack. To roll back, turn it off
everywhere and rebuild or restore the previous matching pack. Check backgrounds on
multi-line HUDs and stacked popups, including when a smooth animation finishes.

## Address budget and diagnostics

`shared-unicode-address-limit: 128` (range 1–512) is an opt-in tuning control, independent of the on/off switch. Use the same value on all renderers and the generator and regenerate the pack when changing it. Try 256 before 512. Nominal float coordinate spacing grows from 0.125 pixel at address 128 to 0.25 at 256 and 0.5 at 512; actual client transformations and decorations can introduce additional rounding. Higher limits are not automatically safer or faster. The log distinguishes shared layout lines, distinct eligible addresses rejected by the cap, repeated uses of those addresses, and layouts rejected for other reasons. If there are no eligible addresses over the limit, raising it offers no benefit.

Existing on-disk shader templates are not edited. Unsupported decode points fail reload before generating shared fonts. The final Nexo/PackSquash merged pack must retain the generated decoder and shared font resources; the built-in template check cannot validate another plugin's shader merger.

## Test and rollback

1. Keep the last working final pack and original plugin JAR.
2. Enable the option on the generator and test server. Rebuild and distribute the final pack using the normal pipeline.
3. Test text positions at multiple GUI scales, mixed Unicode, images, bold/italic, dynamic values, popup stacking/animation, HUD reload and reconnect. Verify custom shaders visually, and compare the number of font providers and final pack size.
4. To roll back all Surf pack changes, follow the [pack rollback procedure](surf.md#rollback).

Automated tests cover address calculation, template insertion and component marker behavior; actual Minecraft shader and client loading tests remain required.
