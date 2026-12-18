package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.animation.AnimationLocation.Sample

/** Injected only when at least one smooth popup profile was registered. */
internal object SmoothEntryShader {
    fun validateVertex(lines: List<String>) {
        val trimmed = lines.map(String::trim)
        val anchors = listOf("void main() {", "pos.x -= 0.5 * ui.x;", "float opacity = 1;",
            "switch (id) {", "#CreateLayout", "vertexColor *= vec4(1, 1, 1, opacity);")
        require(anchors.all { anchor -> trimmed.count { it == anchor } == 1 } &&
            anchors.zipWithNext().all { (a, b) -> trimmed.indexOf(a) < trimmed.indexOf(b) } &&
            lines.none { "surfSmoothEntry" in it || "surfEntryCurve" in it }) {
            "Incompatible vertex shader template for smooth popup entries."
        }
    }

    class Tables(
        profiles: Map<Int, List<Sample>>,
        stacks: Map<Int, SmoothStack> = emptyMap(),
        pixelAlignedX: Set<Int> = emptySet()
    ) {
        private val indices = mutableMapOf<Int, Int>()
        private val rows = linkedMapOf<String, Int>()
        private val knots = mutableListOf<String>()
        private val colors = mutableListOf<String>()

        init {
            val curves = mutableMapOf<List<Sample>, IntRange>()
            val palettes = mutableMapOf<List<Int>, Int>()
            for ((id, points) in profiles.toSortedMap()) {
                require(id > 0 && points.size in 2..201)
                val range = curves.getOrPut(points) { appendCurve(points) }
                val stack = stacks[id]
                val palette = if (stack == null) 0 else palettes.getOrPut(stack.colors) {
                    val offset = colors.size
                    for (rgb in stack.colors) {
                        colors.add("vec3(${rgb shr 16}.0,${(rgb shr 8) and 255}.0,${rgb and 255}.0)")
                    }
                    offset
                }
                // Sign selects the axis. Zero disables stack motion. The low byte holds the last palette index.
                val motion = if (stack == null) 0 else
                    ((stack.ticks shl 8) or stack.colors.lastIndex) * if (stack.horizontal) 1 else -1
                // Complementing the first knot also distinguishes aligned curves starting at zero.
                val first = if (id in pixelAlignedX) range.first.inv() else range.first
                val row = "ivec4($first,${range.last},$palette,$motion)"
                indices[id] = rows.getOrPut(row) { rows.size + 1 }
            }
        }

        /** Only the generated shader uses dense indices. Zero denotes a static layout. */
        fun index(id: Int) = if (id == 0) 0 else indices.getValue(id)

        private fun appendCurve(points: List<Sample>): IntRange {
            val start = knots.size
            for (i in points.indices) {
                val point = points[i]
                if (i > 0 && i < points.lastIndex) {
                    val a = points[i - 1]
                    val c = points[i + 1]
                    fun linear(x: Double, y: Double, z: Double) = kotlin.math.abs(x - 2*y + z) <= 1e-10
                    if (linear(a.x, point.x, c.x) && linear(a.y, point.y, c.y) &&
                        linear(a.opacity, point.opacity, c.opacity)) continue
                }
                fun number(value: Double) = value.toFloat().also { require(it.isFinite()) }
                knots.add("vec4(${number(point.x)},${number(point.y)},${number(point.opacity)},$i.0)")
            }
            return start..knots.lastIndex
        }

        private val functions by lazy {
            buildList {
                add("vec3 surfEntryCurve(ivec2 bounds, float age) {")
                add("const vec4 knots[${knots.size}] = vec4[](${knots.joinToString(",")});")
                add("int lo = bounds.x;")
                add("int hi = bounds.y;")
                add("while (hi - lo > 1) {")
                add("int mid = (lo + hi) / 2;")
                add("if (age <= knots[mid].w) hi = mid; else lo = mid;")
                add("}")
                add("vec4 a = knots[lo];")
                add("vec4 b = knots[hi];")
                add("return mix(a.xyz, b.xyz, clamp((age - a.w) / (b.w - a.w), 0.0, 1.0));")
                add("}")
                add("void surfSmoothEntry(int profile, inout vec3 pos, inout float opacity) {")
                add("const ivec4 entries[${rows.size}] = ivec4[](${rows.keys.joinToString(",")});")
                add("ivec4 entry = entries[profile - 1];")
                add("float address = floor((pos.x + ${SmoothEntryEncoding.STRIDE / 2}.0) / ${SmoothEntryEncoding.STRIDE}.0);")
                add("if (abs(address) < 1.0 || abs(address) > ${SmoothEntryEncoding.PERIOD}.0) { opacity = 0.0; return; }")
                add("pos.x -= address * ${SmoothEntryEncoding.STRIDE}.0;")
                add("float age = mod(GameTime * 24000.0 - (abs(address) - 1.0), ${SmoothEntryEncoding.PERIOD}.0);")
                add("if (age >= ${SmoothEntryEncoding.PERIOD - 5}.0) age = 0.0;")
                if (colors.isNotEmpty()) {
                    add("vec2 stackOffset = vec2(0.0);")
                    add("if (address < 0.0 && entry.w != 0) {")
                    add("const vec3 colors[${colors.size}] = vec3[](${colors.joinToString(",")});")
                    add("ivec3 data = ivec3(round(vertexColor.rgb * 255.0));")
                    add("int motion = abs(entry.w);")
                    add("vertexColor.rgb = colors[entry.z + clamp(data.b, 0, motion & 255)] / 255.0;")
                    add("float delta = float(data.g - 128) * (1.0 - clamp(age / float(motion >> 8), 0.0, 1.0));")
                    add("stackOffset = entry.w > 0 ? vec2(delta, 0.0) : vec2(0.0, delta);")
                    add("age += float(data.r);")
                    add("}")
                }
                if (pixelAlignedX.isNotEmpty()) {
                    add("bool snapX = entry.x < 0;")
                    add("if (snapX) entry.x = ~entry.x;")
                }
                add("vec3 curve = surfEntryCurve(entry.xy, age);")
                if (colors.isNotEmpty()) add("curve.xy += stackOffset;")
                if (pixelAlignedX.isNotEmpty()) {
                    // A fractional translation can sample transparent padding between tiled background glyphs.
                    add("if (snapX) {")
                    add("float pixelsPerUnit = max(0.5 * abs(ProjMat[0][0]) * ScreenSize.x, 0.0001);")
                    add("curve.x = floor(curve.x * pixelsPerUnit + 0.5) / pixelsPerUnit;")
                    add("}")
                }
                add("pos.xy += curve.xy; opacity *= clamp(curve.z, 0.0, 1.0);")
                add("}")
            }
        }

        fun patchVertex(lines: List<String>): List<String> {
            if (rows.isEmpty()) return lines
            validateVertex(lines)
            return buildList {
                for (line in lines) {
                    if (line.trim() == "void main() {") addAll(functions)
                    add(line)
                }
            }
        }
    }
}
