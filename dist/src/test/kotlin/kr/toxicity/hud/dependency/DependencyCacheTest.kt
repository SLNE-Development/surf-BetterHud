package kr.toxicity.hud.dependency

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class DependencyCacheTest {
    private val coordinate = "test/library/1.0/library-1.0.jar"

    @Test
    fun reusesJarAcrossCacheInstances() = withCache { root ->
        val first = DependencyCache(root).getOrCreate(coordinate, false, ::writeJar)
        val second = DependencyCache(root).getOrCreate(coordinate, false) { error("unexpected download") }
        assertEquals(first, second)
    }

    @Test
    fun separatesVersionsAndRelocationModes() = withCache { root ->
        val cache = DependencyCache(root)
        val raw = cache.getOrCreate(coordinate, false, ::writeJar)
        val relocated = cache.getOrCreate(coordinate, true, ::writeJar)
        val newer = cache.getOrCreate("test/library/2.0/library-2.0.jar", false, ::writeJar)
        assertEquals(3, setOf(raw, relocated, newer).size)
        assertTrue(listOf(raw, relocated, newer).all { Files.isRegularFile(it) })
    }

    @Test
    fun replacesCorruptJar() = withCache { root ->
        val cache = DependencyCache(root)
        val target = cache.getOrCreate(coordinate, false, ::writeJar)
        Files.write(target, byteArrayOf(1, 2, 3))
        var rebuilt = false
        assertEquals(target, cache.getOrCreate(coordinate, false) {
            rebuilt = true
            writeJar(it)
        })
        assertTrue(rebuilt)
        cache.getOrCreate(coordinate, false) { error("unexpected download") }
        Unit
    }

    @Test
    fun failedDownloadDoesNotPublishPartialJar() = withCache { root ->
        val cache = DependencyCache(root)
        assertFailsWith<IOException> {
            cache.getOrCreate(coordinate, false) {
                Files.write(it, byteArrayOf(1, 2, 3))
                throw IOException("simulated interruption")
            }
        }
        assertNoFiles(root)
        assertTrue(Files.isRegularFile(cache.getOrCreate(coordinate, false, ::writeJar)))
    }

    @Test
    fun invalidDownloadIsNotPublished() = withCache { root ->
        assertFailsWith<IOException> {
            DependencyCache(root).getOrCreate(coordinate, false) { Files.write(it, byteArrayOf(1, 2, 3)) }
        }
        assertNoFiles(root)
    }

    private fun writeJar(target: Path) {
        JarOutputStream(Files.newOutputStream(target)).use {
            it.putNextEntry(JarEntry("test.txt"))
            it.write(byteArrayOf(1, 2, 3))
            it.closeEntry()
        }
    }

    private fun assertNoFiles(root: Path) {
        Files.walk(root).use { paths -> assertEquals(0L, paths.filter { Files.isRegularFile(it) }.count()) }
    }

    private fun withCache(test: (Path) -> Unit) {
        val root = createTempDirectory("betterhud-dependency-cache")
        try {
            test(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
