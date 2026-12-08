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
        val defaults = BOOTSTRAP.resource(dir)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        }.ifNull { "Resource '$dir' not found." }
        val original = if (file.exists()) file.readText(Charsets.UTF_8) else null
        val merged = CommentedYamlDefaults.merge(original, defaults)
        // Keep the existing public YAML API; only the bundled config merge needs comments.
        // Parse before replacing the file, so an invalid result never reaches disk.
        val yaml = merged.byteInputStream(Charsets.UTF_8).use { it.toYaml() }
        if (original != merged) {
            val path = file.toPath()
            val target = if (Files.exists(path)) path.toRealPath() else path
            AtomicFileOutput.replace(target) { temporary ->
                Files.writeString(temporary, merged, Charsets.UTF_8)
            }
        }
        return yaml
    }
}
