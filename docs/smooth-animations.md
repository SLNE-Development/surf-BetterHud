# Client-side popup and progress animations

The Paper renderer estimates the client clock from existing outbound time and tick-state packets.
The shader samples `GameTime` every frame. Rendering uses the normal BetterHud update and
bossbar cache. Interpolation schedules no tasks and emits no intermediate animation packets.
A settled payload replaces a moving one on a normal HUD update to avoid replay at clock wrap.

## Collect-All setup

Use the same plugin, layouts, `smooth-animation.yml` and `surf.yml` on the generator and runtime.
Rebuild the client pack after changing the exclusions, transition durations, layouts or shader templates.
Do not mix this build with an upstream BetterHud pack. All eligible layouts are animated by default.
An existing `enabled: false` still disables both categories. Remove the obsolete `popups` and
`progress-images` keys. Their lists are ignored so that previously selected IDs stay animated.
Exclusions match popup IDs and image IDs independently. For example, `excluded-popups: ['hns_*']`
skips Hide and Seek popups. Use `['*']` to skip an entire category.

```yaml
enabled: true
excluded-popups: []
excluded-progress-images: []
stack-duration-ticks: 5
progress-duration-ticks: 5
presentation-delay-ticks: 1
observe-client-clock: true
clock-diagnostics: true
entry-diagnostics: true
```

With Nexo, supply the pack once through the event and keep the build output outside
`external_packs`. See [Nexo pack imports](surf.md#nexo-pack-imports). The Surf builder
ports the 26.3 text shaders to 26.4 and merges the camera guard and depth fix. Keep the
`applyColor = 0;` assignment on the camera guard's early return.

## Paper smoke test

1. Replace the BetterHud JAR on the generator and event server. Keep the existing event
   layouts and assets. Generate the Nexo pack, run the Surf builder and load its final ZIP.
2. Check for the four Collect-All popup profiles with `stack=true` and three 60-pixel progress bars.
   After joining, wait for `Smooth clock: session ... ready` (two consistent time samples).
3. Use `/collecthud showcase` if the event build provides it. Otherwise collect four new
   items in under three seconds to push the stack. Check mob, advancement and milestone
   notifications as well.
4. Look for `Smooth entry: rendering` and inspect the fade, movement, glyph colors and progress
   at several GUI scales. A render log confirms the server selected the shader path.
   Check the first and last pixels at 0 and 100 percent, rapid reversals, multiple players,
   reconnect, dimension change and reload. Test at different frame rates.
5. Turn off both diagnostic switches after testing. Client frame time and Folia behavior
   require separate measurements.

## Protocol and limits

- Each local PLAY_ONCE instance owns one clock anchor per layout across slot changes.
  The shader interpolates fractional equation samples, including opacity. The final sample
  matches the ordinary renderer. A pair of opposite space advances encodes a start tick
  modulo 1200 at stride 2048. Smooth glyphs use separate shader IDs. Shared Unicode retains
  its ID-zero address space for other text.
- Popup selection requires 2–201 samples and excludes heads, special properties, stacked
  images, negative text spacing and render scaling. Bounds include alignment and offset.
  Clock invalidation, unsupported component styles, unsafe
  geometry and unsupported update intervals select discrete rendering.
- For a horizontal or vertical stack spanning up to 127 pixels with a common GUI anchor
  and opacity, a reversed marker encodes movement start. RGB carries entry age, signed
  displacement and the original tint index. Outlines and unlisted colors retain entry animation without
  the slide. A new target starts at the current interpolated position. Set
  `stack-duration-ticks: 0` to disable movement.
- Progress uses a full-width white left-split listener image in a static left/left layout,
  4–255 pixels wide, without outlines, children, follow, stack or render effects.
  RGB carries two 8-bit fill levels and a timestamp modulo 240 (240 means settled).
  The vertex shader restores white and computes the signed clipping distance. The fragment
  shader discards the unfilled portion. Conditional tints and missing clocks use ordinary
  split frames. State belongs to the individual renderer and player.
- Time estimates cannot compensate for arbitrary jitter, client stalls or frozen worlds.
  Long stalls beyond the protocol period can replay an unretired stamp. No server API
  extension or client mod is required.
