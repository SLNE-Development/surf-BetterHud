package kr.toxicity.hud.dependency

import kr.toxicity.hud.pack.AtomicFileOutput
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarFile

/** Cache format independent of the plugin version; bump the relocation key if its rules change. */
internal class DependencyCache(private val root: Path) {
    fun getOrCreate(mavenPath: String, relocated: Boolean, write: (Path) -> Unit): Path {
        // Do not trust legacy files: their paths did not distinguish relocated and raw JARs.
        val target = root.resolve("surf-cache-v1")
            .resolve(if (relocated) "relocated-v1" else "raw")
            .resolve(mavenPath)
        if (isReadableJar(target)) return target

        AtomicFileOutput.replace(target) { staging ->
            write(staging)
            if (!isReadableJar(staging)) throw IOException("Invalid dependency JAR: $mavenPath")
        }
        return target
    }

    private fun isReadableJar(path: Path): Boolean {
        if (!Files.isRegularFile(path)) return false
        return try {
            // Validate the ZIP directory without decompressing every entry on startup.
            JarFile(path.toFile(), false).use { it.size() > 0 }
        } catch (_: IOException) {
            false
        }
    }
}
