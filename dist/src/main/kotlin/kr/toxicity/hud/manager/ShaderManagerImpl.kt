package kr.toxicity.hud.manager

import kr.toxicity.hud.api.manager.ShaderManager
import kr.toxicity.hud.animation.smooth.SmoothEntryRendering
import kr.toxicity.hud.animation.smooth.SmoothEntryShader
import kr.toxicity.hud.animation.smooth.SmoothProgressShader
import kr.toxicity.hud.api.manager.ShaderManager.*
import kr.toxicity.hud.api.plugin.ReloadInfo
import kr.toxicity.hud.configuration.PluginConfiguration
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.pack.PackOverlay
import kr.toxicity.hud.pack.optimization.SharedTextRendering
import kr.toxicity.hud.pack.optimization.ShaderLayoutTable
import kr.toxicity.hud.pack.optimization.HudShaderPass
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.util.*
import net.kyori.adventure.bossbar.BossBar
import java.awt.image.BufferedImage
import java.io.File
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

object ShaderManagerImpl : BetterHudManager, ShaderManager {

    override val managerName: String = "Shader"
    override val supportExternalPacks: Boolean = false

    var barColor = BossBar.Color.YELLOW
        private set

    private val tagPattern = Pattern.compile("#(?<name>[a-zA-Z]+)")
    private val tagBuilders: MutableMap<String, () -> List<String>> = mutableMapOf(
        "CreateConstant" to {
            constants.map {
                "#define ${it.key} ${it.value}"
            }
        },
        "CreateLayout" to {
            compiledLayout
        },
    )

    private val hudShaders = TreeMap<HudShader, MutableList<(Int) -> Unit>>()
    private var compiledLayout = arrayListOf<String>()

    private val tagSupplierMap = ConcurrentHashMap<ShaderType, ShaderTagSupplier>()


    @Synchronized
    fun addHudShader(shader: HudShader, consumer: (Int) -> Unit) {
        synchronized(hudShaders) {
            hudShaders.computeIfAbsent(shader) {
                ArrayList()
            }.add(consumer)
        }
    }

    override fun addTagSupplier(type: ShaderType, supplier: ShaderTagSupplier) {
        tagSupplierMap[type] = tagSupplierMap[type]?.let {
            it + supplier
        } ?: supplier
    }

    private val constants = mutableMapOf<String, String>()
    private var replaceSet = mutableSetOf<String>()

    private val shaderConstants = mutableMapOf(
        "HEIGHT_BIT" to HUD_DEFAULT_BIT.toString(),
        "MAX_BIT" to HUD_MAX_BIT.toString(),
        "ADD_OFFSET" to HUD_ADD_HEIGHT.toString()
    )

    override fun addConstant(key: String, value: String) {
        shaderConstants[key] = value
    }

    override fun start() {
        ShaderType.entries.forEach {
            addTagSupplier(it, EMPTY_SUPPLIER)
        }
    }

    override fun preReload() {
        synchronized(hudShaders) { hudShaders.clear() }
        compiledLayout.clear()
    }

    override fun reload(workingDirectory: File, info: ReloadInfo, resource: GlobalResource) {
        constants.clear()
        replaceSet = mutableSetOf()
        constants += shaderConstants
        constants["DEFAULT_OFFSET"] = "${10 + 17 * (ConfigManagerImpl.bossbarResourcePackLine - 1)}"
        try {
            val yaml = PluginConfiguration.SHADER.create()
            barColor = yaml["bar-color"]?.asString()?.let {
                runCatching {
                    BossBar.Color.valueOf(it.uppercase())
                }.getOrNull()
            } ?: BossBar.Color.RED
            fun copy(suffix: String) {
                BOOTSTRAP.resource("background.png")?.buffered()?.use { input ->
                    val byte = input.readAllBytes()
                    PackGenerator.addTask(resource.bossBar + listOf("sprites", "boss_bar", "${barColor.name.lowercase()}_$suffix.png")) {
                        byte
                    }
                }
            }
            copy("background")
            copy("progress")
            BOOTSTRAP.resource("bars.png")?.buffered()?.use { target ->
                val oldImage = target.toImage()
                val yAxis = 10 * barColor.ordinal
                PackGenerator.addTask(resource.bossBar + "bars.png") {
                    BufferedImage(oldImage.width, oldImage.height, BufferedImage.TYPE_INT_ARGB).apply {
                        createGraphics().run {
                            if (barColor.ordinal > 0) drawImage(
                                oldImage.getSubimage(
                                    0,
                                    0,
                                    oldImage.width,
                                    yAxis
                                ), 0, 0, null
                            )
                            drawImage(
                                oldImage.getSubimage(
                                    0,
                                    yAxis + 10,
                                    oldImage.width,
                                    oldImage.height - yAxis - 10
                                ), 0, yAxis + 10, null
                            )
                            dispose()
                        }
                    }.toByteArray()
                }
            }
            if (yaml.getAsBoolean("disable-level-text", false)) replaceSet += "HideExp"
            compileShader(resource)
        } catch (failure: Exception) {
            throw IllegalStateException("Unable to generate BetterHud shaders: ${failure.message}", failure)
        }
    }

    private fun compileShader(resource: GlobalResource) {
        require(hudShaders.size < (1 shl HUD_MAX_BIT)) { "Too many HUD shader IDs: ${hudShaders.size}" }
        val tables = SmoothEntryRendering.shaderTables()
        val layouts = hudShaders.keys.map { it.copy(smoothEntry = tables.index(it.smoothEntry)) }
        compiledLayout = hudShaders.entries.foldIndexed(arrayListOf()) { index, arr, entry ->
            val shader = layouts[index]
            val id = index + 1
            arr.add("case ${id}:")
            if (shader.property > 0) arr.add("    property = ${shader.property};")
            if (shader.opacity < 1.0) arr.add("    opacity = ${shader.opacity.toFloat()};")
            if (shader.smoothEntry != 0) arr.add("    surfSmoothEntry(${shader.smoothEntry}, pos, opacity);")
            if (shader.progressCenter != Int.MIN_VALUE) arr.add("    surfProgress(pos.x, ${shader.progressCenter}.0);")
            arr.addAll(ShaderLayoutTable.scaleLines(shader))
            if (shader.gui.x != 0.0) arr.add("    xGui = ui.x * ${shader.gui.x.toFloat()} / 100.0;")
            if (shader.gui.y != 0.0) arr.add("    yGui = ui.y * ${shader.gui.y.toFloat()} / 100.0;")
            if (shader.layer != 0) arr.add("    layer = ${shader.layer};")
            arr.add("    break;")
            entry.value.forEach {
                it(id)
            }
            arr
        }
        SharedTextRendering.compile(resource)
        SmoothEntryRendering.compile(resource)
        for (overlay in PackOverlay.entries) {
            loadShaders(overlay, layouts, tables).forEach { (key, byte) ->
                val path = resource.core + key
                PackGenerator.addTask(listOf(overlay.overlayName) + path) {
                    byte
                }
            }
        }
        compiledLayout = arrayListOf()
        hudShaders.clear()
    }

    private fun loadShaders(overlay: PackOverlay, layouts: List<HudShader>, tables: SmoothEntryShader.Tables): List<Pair<String, ByteArray>> {
        val progress = layouts.any { it.progressCenter != Int.MIN_VALUE }
        val shaders = ShaderType.entries.map {
            val lines = it.lines(overlay.overlayName)
            it to when (it) {
                ShaderType.TEXT_VERTEX -> {
                    val patched = tables.patchVertex(SharedTextRendering.patchVertex(lines))
                    val vertex = if (progress) SmoothProgressShader.vertex(patched, SmoothEntryRendering.progressTicks) else patched
                    if (!ConfigManagerImpl.surf.enabled) vertex else {
                        val optimized = ShaderLayoutTable.patch(vertex, layouts)
                        if (overlay == PackOverlay.V26_3) HudShaderPass.vertex(optimized) else optimized
                    }
                }
                ShaderType.TEXT_FRAGMENT -> if (!progress) lines else {
                    val fragment = SmoothProgressShader.fragment(lines)
                    if (ConfigManagerImpl.surf.enabled && overlay == PackOverlay.V26_3) HudShaderPass.fragment(fragment) else fragment
                }
            }
        }
        return shaders.map { (key, args) ->
            val tagSupplier = (tagSupplierMap[key] ?: EMPTY_SUPPLIER).get()
            val bytes = buildString {
                args.forEach write@ { string ->
                    var s = string
                    if (s.startsWith("//")) {
                        val get = s.substringBefore(' ')
                        if (replaceSet.contains(get.substring(2))) s = s.substring(get.length)
                    }
                    if (s.isEmpty()) return@write
                    val tagMatcher = tagPattern.matcher(s.substringBefore("//").trim())
                    if (tagMatcher.matches()) {
                        val group = tagMatcher.group("name")
                        (tagBuilders[group]?.invoke() ?: tagSupplier[group])?.let {
                            it.forEach apply@ { methodString ->
                                if (methodString.isBlank() || methodString.trimStart().startsWith("//")) return@apply
                                val appendEnter = methodString.trimStart().startsWith('#') ||
                                    "//" in methodString || ConfigManagerImpl.surf.enabled && group == "CreateLayout"
                                if (appendEnter && (isEmpty() || last() != '\n')) append('\n')
                                append(if (group == "CreateLayout" && !appendEnter) methodString.trimStart() else methodString)
                                if (appendEnter) append('\n')
                            }
                            return@write
                        }
                    }
                    var tr = s.substringBefore("//").trim()
                    if (tr.isNotEmpty()) {
                        if (isNotEmpty() && tr.first() == '#') {
                            if (last() != '\n') tr = '\n' + tr
                            tr += '\n'
                        }
                        append(tr)
                    }
                }
            }.also { source ->
                validateShaderSource("${overlay.overlayName}/text.${key.extension}", source)
            }.toByteArray()
            "${overlay.shaderCoreName}.${key.extension}" to bytes
        }
    }

    override fun end() {
    }
}

private val unresolvedTag = Regex("#(?:CreateConstant|CreateLayout|GenerateOtherDefinedMethod|GenerateOtherMainMethod)\\b")

internal fun validateShaderSource(path: String, source: String) {
    require(source.startsWith("#version ") && Regex("\\bvoid\\s+main\\s*\\(").containsMatchIn(source)) {
        "Missing GLSL version or main function in $path"
    }
    val tag = unresolvedTag.find(source)
    require(tag == null) { "Unresolved shader tag ${tag?.value} in $path" }
}
