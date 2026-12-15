package kr.toxicity.hud.animation.smooth

/** The existing applyColor varying is zero on ordinary text and on the camera guard's early return. */
internal object SmoothProgressShader {
    fun vertex(lines: List<String>, duration: Int): List<String> {
        require(lines.count { it.trim() == "applyColor = 0;" } == 1 &&
            lines.count { it.trim() == "void main() {" } == 1) { "Missing progress vertex anchors" }
        return buildList {
            for (line in lines) {
                if (line.trim() == "void main() {") {
                    add("void surfProgress(float x, float center) {")
                    add("vec3 data = round(vertexColor.rgb * 255.0);")
                    add("float age = mod(GameTime * 24000.0 - data.b, ${SmoothProgress.PERIOD}.0);")
                    add("if (age >= ${SmoothProgress.PERIOD - 5}.0) age = 0.0;")
                    add("float t = data.b >= ${SmoothProgress.PERIOD}.0 ? 1.0 : clamp(age / $duration.0, 0.0, 1.0);")
                    add("float fill = mix(data.r, data.g, t) / 255.0;")
                    add("applyColor = step(center, x) - fill;")
                    add("vertexColor.rgb = vec3(1.0);")
                    add("}")
                }
                add(line)
            }
        }
    }

    fun fragment(lines: List<String>): List<String> {
        val input = lines.single { it.trim().endsWith("in vec4 vertexColor;") }
        require(lines.count { it.trim() == "void main() {" } == 1 && lines.none { "applyColor" in it }) {
            "Incompatible progress fragment shader"
        }
        return buildList {
            for (line in lines) {
                add(line)
                if (line == input) add(if ("layout(" in input) "layout(location = 4) in float applyColor;" else "in float applyColor;")
                if (line.trim() == "void main() {") add("if (applyColor > 0.0) discard;")
            }
        }
    }
}
