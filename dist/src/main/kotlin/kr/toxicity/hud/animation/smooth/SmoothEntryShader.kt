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

    fun patchVertex(lines: List<String>, profiles: Map<Int, List<Sample>>,
                    stacks: Map<Int, SmoothStack> = emptyMap()): List<String> {
        if (profiles.isEmpty()) return lines
        validateVertex(lines)
        fun number(value: Double): String {
            require(value.isFinite())
            return value.toFloat().toString()
        }
        val functions = buildList {
            add("vec3 surfEntryCurve(int profile, float age) {")
            add("switch (profile) {")
            val curves = profiles.toSortedMap().entries.groupBy({ it.value }, { it.key })
            for ((points, ids) in curves) {
                require(ids.all { it > 0 } && points.size in 2..201)
                fun vector(p: Sample) = "vec3(${number(p.x)},${number(p.y)},${number(p.opacity)})"
                for (id in ids.dropLast(1)) add("case $id:")
                add("case ${ids.last()}: {")
                val knots = points.indices.filter { i ->
                    if (i == 0 || i == points.lastIndex) return@filter true
                    val a = points[i-1]
                    val b = points[i]
                    val c = points[i+1]
                    fun bend(x: Double, y: Double, z: Double) = kotlin.math.abs(x - 2*y + z) > 1e-10
                    bend(a.x, b.x, c.x) || bend(a.y, b.y, c.y) || bend(a.opacity, b.opacity, c.opacity)
                }
                if (knots.size <= 10) {
                    for ((a, b) in knots.zipWithNext()) {
                        val value = if (points[a] == points[b]) vector(points[a]) else
                            "mix(${vector(points[a])},${vector(points[b])},(age-$a.0)/${b-a}.0)"
                        add("if (age <= $b.0) return $value;")
                    }
                    add("return ${vector(points.last())}; }")
                    continue
                }
                val coordinates = points.joinToString(",", transform = ::vector)
                add("const vec3 points[${points.size}] = vec3[]($coordinates);")
                add("float t = clamp(age, 0.0, ${points.lastIndex}.0);")
                add("int i = int(floor(t));")
                add("return mix(points[i], points[min(i + 1, ${points.lastIndex})], fract(t));")
                add("}")
            }
            add("}")
            add("return vec3(0.0, 0.0, 1.0);")
            add("}")
            add("void surfSmoothEntry(int profile, inout vec3 pos, inout float opacity) {")
            add("float address = floor((pos.x + ${SmoothEntryEncoding.STRIDE / 2}.0) / ${SmoothEntryEncoding.STRIDE}.0);")
            add("if (abs(address) < 1.0 || abs(address) > ${SmoothEntryEncoding.PERIOD}.0) { opacity = 0.0; return; }")
            add("pos.x -= address * ${SmoothEntryEncoding.STRIDE}.0;")
            add("float age = mod(GameTime * 24000.0 - (abs(address) - 1.0), ${SmoothEntryEncoding.PERIOD}.0);")
            add("if (age >= ${SmoothEntryEncoding.PERIOD - 5}.0) age = 0.0;")
            if (stacks.isNotEmpty()) {
                add("if (address < 0.0) {")
                add("ivec3 data = ivec3(round(vertexColor.rgb * 255.0));")
                add("switch (profile) {")
                for ((id, stack) in stacks.toSortedMap()) {
                    val axis = if (stack.horizontal) "x" else "y"
                    val colors = stack.colors.joinToString(",") { rgb ->
                        "vec3(${rgb shr 16}.0,${(rgb shr 8) and 255}.0,${rgb and 255}.0)"
                    }
                    add("case $id: {")
                    add("const vec3 colors[${stack.colors.size}] = vec3[]($colors);")
                    add("vertexColor.rgb = colors[min(data.b, ${stack.colors.lastIndex})] / 255.0;")
                    add("pos.$axis += float(data.g - 128) * (1.0 - clamp(age / ${stack.ticks}.0, 0.0, 1.0));")
                    add("age += float(data.r); break; }")
                }
                add("}")
                add("}")
            }
            add("vec3 curve = surfEntryCurve(profile, age);")
            add("pos.xy += curve.xy; opacity *= clamp(curve.z, 0.0, 1.0);")
            add("}")
        }
        return buildList {
            for (line in lines) {
                if (line.trim() == "void main() {") addAll(functions)
                add(line)
            }
        }
    }
}
