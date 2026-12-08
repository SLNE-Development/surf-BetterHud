package kr.toxicity.hud.pack

import java.nio.file.Files
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class PackBuildCacheTest {
    @Test
    fun onlyCompletedAndVerifiedOutputCanBeReused() {
        val root = createTempDirectory("betterhud-cache").toFile()
        try {
            val marker = root.toPath().resolve("cache.txt")
            val target = root.toPath().resolve("pack.zip")
            val files = mapOf("a" to byteArrayOf(1), "b" to byteArrayOf(2))
            fun cache(data: Map<String, ByteArray> = files, protection: Boolean = false) =
                PackBuildCache(marker, target, data, protection)
            val output = byteArrayOf(3,4,5)
            val digest = MessageDigest.getInstance("SHA-1").digest(output)
            Files.write(target, output)
            assertNull(cache().currentDigest())
            cache().commit(digest)
            assertContentEquals(digest, cache().currentDigest())
            assertContentEquals(digest, cache(linkedMapOf("b" to byteArrayOf(2), "a" to byteArrayOf(1))).currentDigest())
            assertNull(cache(mapOf("x" to byteArrayOf(1), "b" to byteArrayOf(2))).currentDigest())
            assertNull(cache(mapOf("a" to byteArrayOf(1,2), "b" to byteArrayOf())).currentDigest())
            assertNull(cache(protection = true).currentDigest())
            Files.write(target, byteArrayOf(3,4,6))
            assertNull(cache().currentDigest())
            Files.delete(target)
            assertNull(cache().currentDigest())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun folderComparisonDetectsSameSizeEditsAndEmptyFiles() {
        val root = createTempDirectory("betterhud-folder").toFile()
        try {
            val file = root.toPath().resolve("asset")
            val bytes = ByteArray(17000) { (it % 256).toByte() }
            assertFalse(PackFileContent.matches(file, bytes))
            Files.write(file, bytes)
            assertTrue(PackFileContent.matches(file, bytes))
            Files.write(file, bytes.copyOf().apply { this[lastIndex] = 0 })
            assertFalse(PackFileContent.matches(file, bytes))
            Files.write(file, byteArrayOf())
            assertTrue(PackFileContent.matches(file, byteArrayOf()))
        } finally {
            root.deleteRecursively()
        }
    }
}
