package kr.toxicity.hud.configuration

import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.pack.AtomicFileOutput
import kr.toxicity.hud.util.BOOTSTRAP
import kr.toxicity.hud.util.DATA_FOLDER
import kr.toxicity.hud.util.ifNull
import kr.toxicity.hud.util.toYaml
import java.io.File
import java.nio.file.Files

enum class PluginConfiguration(
    private val dir: String
) {
    CONFIG("config.yml"),
    DATABASE("database.yml"),
    FONT("font.yml"),
    SHADER("shader.yml"),
    SMOOTH_ANIMATION("smooth-animation.yml")
    ;

    @Synchronized
    fun create(): YamlObject {
        val file = File(DATA_FOLDER, dir)
        val defaults = bundled(dir)
        val original = if (file.exists()) file.readText(Charsets.UTF_8) else null
        return update(file, original, CommentedYamlDefaults.merge(original, defaults))
    }

    companion object {
        private fun bundled(name: String) = BOOTSTRAP.resource(name)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        }.ifNull { "Resource '$name' not found." }

        internal fun loadSurf() = loadSurf(DATA_FOLDER, bundled("surf.yml"))

        internal fun loadSurf(directory: File, defaults: String): YamlObject {
            val surf = File(directory, "surf.yml")
            val config = File(directory, "config.yml")
            val existing = surf.takeIf { it.exists() }?.readText()
            if (existing != null || !config.exists()) {
                return update(surf, existing, CommentedYamlDefaults.merge(existing, defaults))
            }
            val original = config.readText()
            val (standard, legacy) = CommentedYamlDefaults.splitSurf(original, defaults)
            // Publish the destination first. A failed second write leaves the user's settings in both files.
            val result = update(surf, null, CommentedYamlDefaults.merge(legacy, defaults))
            if (legacy != null) update(config, original, standard)
            return result
        }

        private fun update(file: File, original: String?, merged: String): YamlObject {
            val yaml = merged.byteInputStream().use { it.toYaml() }
            if (original != merged) {
                val path = file.toPath()
                val target = if (Files.exists(path)) path.toRealPath() else path
                AtomicFileOutput.replace(target) { temporary ->
                    Files.writeString(temporary, merged)
                }
            }
            return yaml
        }
    }
}
