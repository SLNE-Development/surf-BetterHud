package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.location.PixelLocation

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

    fun patchVertex(lines: List<String>, profiles: Map<Int, List<PixelLocation>>): List<String> {
        if (profiles.isEmpty()) return lines
        validateVertex(lines)
        fun number(value: Double): String {
            require(value.isFinite())
            return value.toFloat().toString()
        }
        val functions = buildList {
            add("vec3 surfEntryCurve(int profile, float age) {")
            add("switch (profile) {")
            for ((id, points) in profiles.toSortedMap()) {
                require(id > 0 && points.size in 2..201)
                val coordinates = points.joinToString(",") {
                    "vec3(${number(it.x.toDouble())},${number(it.y.toDouble())},${number(it.opacity)})"
                }
                add("case $id: {")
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
            add("if (address < 1.0 || address > ${SmoothEntryEncoding.PERIOD}.0) { opacity = 0.0; return; }")
            add("pos.x -= address * ${SmoothEntryEncoding.STRIDE}.0;")
            add("float age = mod(GameTime * 24000.0 - (address - 1.0), ${SmoothEntryEncoding.PERIOD}.0);")
            add("if (age >= ${SmoothEntryEncoding.PERIOD - 5}.0) age = 0.0;")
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
