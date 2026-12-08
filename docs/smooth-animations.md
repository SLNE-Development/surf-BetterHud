# Smooth animations — design and staged implementation

Base: the tested 2.2.0-surf.5 branch. Reference: [BetterHud-FOTIA](https://github.com/Ti-Avanti/BetterHud-FOTIA). No public BetterHud API change, no merge into surf, and no release from this branch without approval.

## Analysis

FOTIA captures player world time using a synchronous Bukkit repeating task and disables that task and smooth animations on Folia. Its shader uses GameTime, modulo periods 240/400, packed shadow-color payloads, a color palette and a horizontal marker to distinguish normal text from animation metadata. Its profiles are restricted to local, left-aligned/unscaled popups and have ordinary frame-based fallbacks. Progress is a special shader path with full-width image clipping. See the upstream SmoothMotionState, SmoothProgressState, SmoothComponentCodec, SmoothAnimationShader and BukkitShaderClock.

Folia's global game time and region-local tick counters are different ([Folia overview](https://docs.papermc.io/folia/reference/overview/)). A classic Bukkit main-thread timer is not an appropriate solution, and accessing player/world state on the asynchronous HUD update worker is not a substitute.

## Clock and protocol

Observe the existing outbound ClientboundSetTimePacket in the connection's BetterHud Netty handler. The real packet's gameTime (not daylight time) is the relevant clock. Capture with monotonic nanoTime and estimate elapsed normal 20 TPS ticks. This is an estimate, not a read of the client clock; network jitter and client stalls require actual client tests. Do not send time packets or change world time. No additional repeating task, map of online players, or asynchronous Bukkit access.

One clock per HudPlayer; immutable volatile snapshots and short serialized writes on rare packet observations. Reject stale clocks, freeze/changed tick rate, discontinuities, old reload revisions. Invalidate on login/respawn/configuration transitions, and on disconnect through session ownership. A fresh clock needs two consistent samples. Unsupported platforms and uncertain clocks use legacy rendering. Sample ages and tolerances are deliberately conservative.

Shader protocol periods must divide the vanilla 24000-tick world-time cycle. Always replace a completed cyclic animation stamp with a distinct settled sentinel on the existing HUD update path; otherwise an old packet could replay after wraparound. Account for small presentation delays. Avoid using player.tick or the number of renderer invocations as a time source.

## Stages

1. Clock + timestamp foundation and regression tests; wire to existing packet handlers and expose opt-in diagnostics on the test branch. Verify that gameTime agrees with the client, including normal ticks, low TPS, reconnect, world change, and freezing. No new public API.
2. Opt-in popup entry only: reuse the existing discrete frames as fallback and register a continuous curve for eligible layouts. Start with local PLAY_ONCE, left/left alignment, no outline/properties or scaling, bounded geometry. Carry an immutable timestamp per popup instance; preserve stable payloads between state changes and send a settled payload once through existing packet suppression/coalescing. Do not override lifetimes or event logic.
3. Stack position interpolation: retarget from the current interpolated position, including rapid reorders; use the actual render slot/priority. Keep the existing collection locks and popup lifecycle.
4. Progress: only eligible single left-to-right listener images; one state per player/popup renderer (not a shared renderer-wide mutable state), clamp to listener values, preserve true 0 and 1, use fragment clipping and fall back for unsupported geometry/colors.
5. Verify five shader overlays, shared Unicode decoding, Nexo/PackSquash and the final merged pack. The marker must be decoded in the correct order relative to SharedGlyphAddress; do not reduce its address stride or increase float offsets without tests. Preserve external fonts/bossbars and normal shadow/style behavior. Unsupported custom shaders must fall back or reject the opt-in build, not silently generate broken glyphs.

Before merging, test real Paper and Folia clients, reload, reconnect, multiple regions, repeated popups, low update frequencies and stalled/restarted animations. Measure actual server allocations, packet rates and client frame time. No production deployment until verified.

## Clock-only test (feature branch)

The first integration observes time packets, tick-rate/freeze packets and world/configuration transitions in the existing Bukkit NMS outbound handlers. The settings file is generated with comments. Set `observe-client-clock: true` and `clock-diagnostics: true` in smooth-animation.yml, restart/reload, and join. A `Smooth clock: session ... ready` log requires two consistent samples; `invalidated` is expected on world transitions or nonstandard/frozen ticking. Rejoining creates a fresh session. The stage does not change font resources or the HUD renderer, and does not yet activate animations. Real clock precision must be validated on clients, not inferred from ready logs. Time packet observation is gated by this opt-in, so if a nonstandard tick rate was already set before enabling, return to normal 20 TPS and reconnect before testing. Fabric and Velocity have no clock observer and will retain legacy rendering.

The feature branch has a separate test-only CI workflow. It runs the regression suite and builds the Bukkit JAR for download as an Actions artifact, without publishing Maven artifacts, changing the project version, or overwriting the stable release. Do not confuse the artifact's embedded version (still 2.2.0-surf.5) with the tested surf release. If an observer fails, it disables itself and the existing outbound packet path remains unchanged.

## First entry-animation implementation

Enable `enabled: true` and explicitly list popup IDs/globs under `popups` in smooth-animation.yml. Match settings and rebuild the final resource pack on the generator and every runtime. Only local PLAY_ONCE layouts with 2–201 samples, left/left alignment, no heads, outline, shader properties or nontrivial render scale, no stacked images or negative text spacing, bounded geometry and a normal update interval are eligible. At most 16 profiles are registered; inspect the registered/skipped logs. Unsupported dynamic fonts, visible decorations and unsafe widths fall back to the existing renderer for that popup instance. The regular final animation frame is used after completion, including dynamic content updates. Ordinary popup lifetimes and group positions are unchanged.

Unlike FOTIA, this initial implementation does not encode animation metadata in shadow colors. A pair of invisible space glyphs carries the start tick modulo 1200 (60 seconds), with stride 2048 and a conservative geometry guard. Dedicated smooth-only shader IDs decode the address after centering, linearly sample the existing integer XY/opacity keyframes per client frame, and preserve the original vertex color. This avoids palette quantization and shadow-color repurposing. Legacy frames keep Shared Unicode; the extra smooth variants use ordinary font definitions, so the pack may grow. The shader profile uses separate IDs and must fit the existing shader address limit; if it does not, reduce the allowlist. No stack-position or progress interpolation yet. The clock is an estimate; after a sufficiently long stall an unsuperseded cyclic payload could replay (60-second period). On the existing update path we switch to the normal final frame after a five-tick settling margin. No new repeating tasks.

Test with only one allowed popup at first, a freshly generated merged pack, normal 20 TPS, and several GUI scales/FPS. Compare against disabled mode, check text/images/backgrounds, colors and the final position, and verify normal entries, reload/reconnect, mixed eligible and ineligible popups, and external bossbars. Successful server tests do not establish client GLSL correctness or Folia compatibility.

Set `entry-diagnostics: true` temporarily to distinguish `Smooth entry: rendering ...` from runtime fallback. It logs at most one start and one fallback per popup/layout instance. The pack profile set deliberately does not depend on the generator's global tick-speed. The runtime checks that its normal update interval (tick-speed times popup tick) is at most 20 ticks; otherwise the ordinary frame-based renderer is used. Change the allowlist only together with the generated pack.
