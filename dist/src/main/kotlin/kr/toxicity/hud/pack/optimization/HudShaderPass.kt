package kr.toxicity.hud.pack.optimization

/** The pack builder ports this exact definition to the unlit text pass on 26.4. */
internal object HudShaderPass {
    private const val WORLD = "#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)"
    private const val HUD = "#ifdef SURF_HUD_PASS"
    private val definition = listOf("#if defined(IS_GUI)", "#define SURF_HUD_PASS 1", "#endif")

    fun vertex(lines: List<String>): List<String> {
        val source = lines.map(String::trim)
        val definitions = source.indexOf("#GenerateOtherDefinedMethod")
        val main = source.indexOf("void main() {")
        val color = source.indexOf("vertexColor = Color;")
        val body = source.indexOf("if (pos.y >= ui.y && ProjMat[3].x == -1) {")
        val world = source.lastIndexOf(WORLD)
        // Custom templates without the stock boundaries retain their original scope.
        if (definitions < 0 || main <= definitions || color <= main || body <= color || world <= body ||
            source.getOrNull(world + 1) != "vertexColor *= sample_lightmap(Sampler2, UV2);") return lines
        return buildList {
            lines.forEachIndexed { index, line ->
                when (index) {
                    definitions -> {
                        add(line)
                        addAll(definition)
                        add(HUD)
                    }
                    main, world -> {
                        add("#endif")
                        add(line)
                    }
                    body -> {
                        add(HUD)
                        add(line)
                    }
                    else -> add(line)
                }
            }
        }
    }

    fun fragment(lines: List<String>): List<String> = buildList {
        for (line in lines) {
            when (line.trim()) {
                "void main() {" -> {
                    addAll(definition)
                    add(line)
                }
                "if (applyColor > 0.0) discard;" -> {
                    add(HUD)
                    add(line)
                    add("#endif")
                }
                else -> add(line)
            }
        }
    }
}
