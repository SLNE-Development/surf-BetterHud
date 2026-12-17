# Surf settings

The fork creates [surf.yml](../common-resources/surf.yml) beside BetterHud's `config.yml`. On first creation it moves the former global Surf keys, including character sets and comments, into this file. If `surf.yml` already exists, its values take precedence and any old keys in `config.yml` are ignored. Layout-specific opt-outs stay in the layouts.

`pack-optimizations: true` preserves the fork's default ZIP timestamps and unchanged-file checks. Font deduplication, compact pages, [shared Unicode](shared-unicode.md) and [subsetting](font-subsetting.md) each require explicit opt-in. The master switch leaves the individual choices intact.

## Space providers

With `pack-optimizations: true`, BetterHud writes up to 256 offsets per generated space provider.
This bounds the cost of checking for duplicate keys while Minecraft decodes each map.
The global offset font, compass, HUD, popup, shared Unicode and smooth animation fonts keep
the same character assignments and advances. Imported fonts are untouched. Regenerate the
pack on the resource-pack server. No renderer update is required for this change alone.

## Bitmap atlases

Enabling both `deduplicate-font-providers` and `compact-font-pages` on the generator combines
adjacent generated text pages or background pieces with matching ascent, display height and
source cell height. Narrow glyphs get transparent padding on the right. Minecraft determines
advance from the rightmost visible pixel. The original textures remain available.
Animated textures, overlay overrides and untracked pages are excluded.

Regenerate the merged pack after changing either setting. To disable atlas packing while
keeping sparse font pages, turn off `deduplicate-font-providers`. Compare the debug mod's
`font.bitmapLoad` call count and the reload duration with the same client and rendering backend.

## Rollback

1. Set `pack-optimizations: false` in `surf.yml` on the generator and every server. Reload or restart. This disables the Surf font passes, shared text renderer, shader decoder and fixed ZIP timestamps. Atomic writes and archive integrity checks remain active.
2. Regenerate and redistribute the final merged resource pack, or restore a known compatible pack. With folder output use a fresh destination to avoid unrelated leftovers, especially with `clear-build-folder: false`.
3. Use the matching pack on all clients before returning to upstream BetterHud. The fork's runtime optimizations work in either mode.

## Nexo pack imports

Use one import path. With `merge-with-external-resources: true`, BetterHud supplies the
generated ZIP to Nexo during `NexoPrePackGenerateEvent`. Set `build-folder-location: BetterHud/build`
and `pack-type: zip` in BetterHud's `config.yml`. Keep Nexo's external imports enabled for other packs.

When migrating, stop the generator and move the old `Nexo/pack/external_packs/betterhud.zip`
outside Nexo's import folder before regenerating. Changing the output path leaves the old ZIP
in place. Check the fresh Nexo ZIP before distribution. For this event pack each HUD font
should contain one provider block followed by a single `surf:shift` reference.

The separate surf-resourcepack-builder project checks older exports automatically during
`stage-dir`, independently of `surf.yml`. A positive cleanup count warrants checking the
generator for a second import.
