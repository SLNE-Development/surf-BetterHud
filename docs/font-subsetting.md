# Font subsetting (experimental, opt-in)

Configure these options in [surf.yml](../common-resources/surf.yml). The [master switch](surf.md) also controls subsetting.

```yaml
pack-optimizations: true
subset-static-text: true
character-sets:
  numbers:
    characters: '0123456789.,:+-/%×∞ ()[]|—–'
  german:
    ranges: ['0020-003B', '003D', '003F-005B', '005D-007E', '00A0-00FF']
placeholder-character-sets:
  'number:progress': [numbers]
```

This optional pack-generation pass reduces generated bitmap font providers without changing font IDs, glyph grids, texture files, or server-side width calculation. Static text and explicitly bounded placeholder outputs contribute their possible codepoints. All layouts using the same emitted font ID contribute a union; one unknown or unrestricted consumer keeps its entire font. This also applies to shared Unicode fonts. Rules match the actual BetterHud expression between brackets; `*` is a wildcard. There are no automatic placeholder restrictions. Use only a range guaranteed to contain every possible output, including localization, signs, separators, fallback values and error messages. An individual text layout can opt out with `subset-static-text: false`.

Unknown placeholders, malformed expressions, ambiguous MiniMessage tags, legacy formatting, secondary number formatting, and configured alphabets that can generate MiniMessage/escape syntax fall back to the full font. Only explicitly generated TTF/Unifont texture providers are candidates. Hand-authored bitmap fonts, icons, backgrounds, default external bossbar text, external references, animation metadata, and overlay overrides stay untouched. Unused cells become U+0000; completely unused providers are removed. Atlas texture bytes remain unchanged on purpose because other fonts and the final merged pack can still reference them.

This is independent from shared Unicode rendering. Test subsetting with shared Unicode disabled first, then both together. The same font IDs and codepoint meanings are preserved; an original BetterHud plugin can use the subsetted pack only if every displayed character was retained. A previously working full pack is the fallback. Measure provider count and client pack apply time; ZIP size savings are not guaranteed because unused texture files are retained.
