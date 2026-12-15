# Surf settings

The fork creates [surf.yml](../common-resources/surf.yml) beside BetterHud's `config.yml`. On first creation it moves the former global Surf keys, including character sets and comments, into this file. If `surf.yml` already exists, its values take precedence and any old keys in `config.yml` are ignored. Layout-specific opt-outs stay in the layouts.

`pack-optimizations: true` preserves the fork's default ZIP timestamps and unchanged-file checks. Font deduplication, compact pages, [shared Unicode](shared-unicode.md) and [subsetting](font-subsetting.md) each require explicit opt-in. The master switch leaves the individual choices intact.

## Rollback

1. Set `pack-optimizations: false` in `surf.yml` on the generator and every server. Reload or restart. This disables the Surf font passes, shared text renderer, shader decoder and fixed ZIP timestamps. Atomic writes and archive integrity checks remain active.
2. Regenerate and redistribute the final merged resource pack, or restore a known compatible pack. With folder output use a fresh destination to avoid unrelated leftovers, especially with `clear-build-folder: false`.
3. Use the matching pack on all clients before returning to upstream BetterHud. The fork's runtime optimizations work in either mode.
