package kr.toxicity.hud.dependency

import kr.toxicity.hud.api.BetterHudDependency
import kr.toxicity.hud.api.BetterHudLogger
import me.lucko.jarrelocator.JarRelocator
import me.lucko.jarrelocator.Relocation
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLClassLoader
import java.nio.file.Files

class DependencyInjector(@Suppress("UNUSED_PARAMETER") version: String, dataFolder: File, private val logger: BetterHudLogger, classLoader: URLClassLoader) {
    companion object {
        private const val CENTRAL = "https://maven-central.storage-download.googleapis.com/maven2"
    }

    private fun interface UrlProcessor : (URL) -> Unit

    private val addUrl: UrlProcessor = runCatching {
        val method = URLClassLoader::class.java.getDeclaredMethod("addURL", URL::class.java).apply {
            isAccessible = true
        }
        UrlProcessor { p1 -> method(classLoader, p1) }
    }.getOrElse {
        val unsafe = UnsafeURLClassLoader(classLoader)
        UrlProcessor { p1 -> unsafe.addURL(p1) }
    }

    private val cache = DependencyCache(dataFolder.toPath().resolve(".libraries"))

    fun load(dependency: BetterHudDependency) {
        val file = cache.getOrCreate(dependency.toPath(), dependency.isRelocate) { staging ->
            logger.info("Downloading ${dependency.name}-${dependency.version}...")
            val connection = URI.create("$CENTRAL/${dependency.toPath()}").toURL().openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.inputStream.buffered().use { input ->
                    if (dependency.isRelocate) {
                        val tempFile = Files.createTempFile(staging.parent, ".betterhud-library-", ".jar")
                        try {
                            Files.newOutputStream(tempFile).buffered().use { output ->
                                input.copyTo(output)
                            }
                            val target = dependency.group.replace("{}", "/")
                            JarRelocator(
                                tempFile.toFile(),
                                staging.toFile(),
                                listOf(Relocation(target, "kr.toxicity.hud.shaded.$target"))
                            ).run()
                        } finally {
                            Files.deleteIfExists(tempFile)
                        }
                    } else {
                        Files.newOutputStream(staging).buffered().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        addUrl(file.toUri().toURL())
    }

    @Suppress("UNCHECKED_CAST", "DEPRECATION")
    private class UnsafeURLClassLoader(classLoader: URLClassLoader) {
        private val unopenedURLs: MutableCollection<URL>
        private val pathURLs: MutableCollection<URL>

        init {
            val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").run {
                isAccessible = true
                get(null) as sun.misc.Unsafe
            }
            fun fetchField(clazz: Class<*>, any: Any, name: String): Any {
                return unsafe.getObject(any, unsafe.objectFieldOffset(clazz.getDeclaredField(name)))
            }
            try {
                val ucp: Any = fetchField(URLClassLoader::class.java, classLoader, "ucp")
                unopenedURLs = fetchField(ucp.javaClass, ucp, "unopenedUrls") as MutableCollection<URL>
                pathURLs = fetchField(ucp.javaClass, ucp, "path") as MutableCollection<URL>
            } catch (_: Throwable) {
                throw RuntimeException("Unsupported jdk.")
            }
        }

        fun addURL(url: URL) {
            unopenedURLs += url
            pathURLs += url
        }
    }


    private fun BetterHudDependency.toPath(): String = "${group.replace("{}", "/")}/$name/$version/$name-$version.jar"

}