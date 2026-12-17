package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.shader.HudShader

/** Replaces the stock layout switch so drivers compile the animation functions once per shader. */
internal object ShaderLayoutTable {
    fun patch(lines: List<String>, layouts: List<HudShader>): List<String> {
        if (layouts.isEmpty()) return lines
        val tag = lines.indexOfFirst { it.trim() == "#CreateLayout" }
        if (lines.getOrNull(tag - 1)?.trim() != "switch (id) {" ||
            lines.getOrNull(tag + 1)?.trim() != "}") return lines

        return buildList {
            addAll(lines.take(tag - 1))
            add("if (id >= 1 && id <= ${layouts.size}) {")
            val styles = linkedMapOf<String, Int>()
            val entries = layouts.map { shader ->
                val opacity = if (shader.opacity < 1.0) shader.opacity.toFloat() else 1f
                val style = "vec4(${shader.gui.x.toFloat()},${shader.gui.y.toFloat()},${shader.layer}.0,$opacity)"
                val index = styles.getOrPut(style) { styles.size }
                val center = if (shader.progressCenter == Int.MIN_VALUE) "(-2147483647-1)" else shader.progressCenter.toString()
                "ivec4($index,${shader.property.coerceAtLeast(0)},${shader.smoothEntry},$center)"
            }
            add("const vec4 surfStyles[${styles.size}] = vec4[](${styles.keys.joinToString(",")});")
            add("const ivec4 surfLayouts[${layouts.size}] = ivec4[](${entries.joinToString(",")});")
            add("ivec4 surfLayout = surfLayouts[id - 1];")
            add("vec4 surfStyle = surfStyles[surfLayout.x];")
            if (layouts.any { it.property > 0 }) add("property = surfLayout.y;")
            add("opacity = surfStyle.w;")
            if (layouts.any { it.smoothEntry != 0 }) {
                add("if (surfLayout.z != 0) surfSmoothEntry(surfLayout.z, pos, opacity);")
            }
            if (layouts.any { it.progressCenter != Int.MIN_VALUE }) {
                add("if (surfLayout.w != (-2147483647-1)) surfProgress(pos.x, float(surfLayout.w));")
            }
            layouts.forEachIndexed { index, shader ->
                val scale = scaleLines(shader)
                if (scale.isNotEmpty()) {
                    add("if (id == ${index + 1}) {")
                    addAll(scale)
                    add("}")
                }
            }
            add("xGui = ui.x * surfStyle.x / 100.0;")
            add("yGui = ui.y * surfStyle.y / 100.0;")
            add("layer = surfStyle.z;")
            add("}")
            addAll(lines.drop(tag + 2))
        }
    }

    fun scaleLines(shader: HudShader): List<String> = buildList {
        val (x, y, static) = shader.renderScale.scale
        val offset = shader.renderScale.relativeOffset
        fun axis(name: String, origin: Int, factor: Double) {
            if (factor == 1.0 && !static) return
            val multiplier = if (static) "${factor.toFloat()} * uiScreen.$name" else factor.toFloat().toString()
            add("    pos.$name = (pos.$name - ($origin)) * $multiplier + ($origin);")
        }
        axis("x", offset.x, x)
        axis("y", offset.y, y)
    }
}
