package kr.toxicity.hud.pack

import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class PackZipWriterTest {
    @Test
    fun equivalentPacksHaveIdenticalBytesAndEntryContents() {
        val root = createTempDirectory("betterhud-zip").toFile()
        try {
            val a = root.toPath().resolve("a.zip")
            val b = root.toPath().resolve("b.zip")
            val files = linkedMapOf("z" to byteArrayOf(3,4), "a" to byteArrayOf(1,2), "empty" to byteArrayOf())
            val digest = PackZipWriter.write(a, files, false)
            assertContentEquals(digest, PackZipWriter.write(b, files.entries.reversed().associate { it.toPair() }, false))
            assertContentEquals(Files.readAllBytes(a), Files.readAllBytes(b))
            assertContentEquals(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(a)), digest)
            ZipFile(a.toFile()).use { zip ->
                assertEquals(files.keys.sorted(), zip.entries().toList().map { it.name })
                files.forEach { (name, bytes) ->
                    assertContentEquals(bytes, zip.getInputStream(zip.getEntry(name)).use { it.readAllBytes() })
                }
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun failedWriteLeavesPreviousFileAndNoTemporaryFiles() {
        val root = createTempDirectory("betterhud-atomic").toFile()
        try {
            val target = root.toPath().resolve("pack.zip")
            val old = byteArrayOf(1,2,3)
            Files.write(target, old)
            assertFailsWith<IllegalStateException> {
                AtomicFileOutput.replace(target) { staging ->
                    Files.write(staging, byteArrayOf(9))
                    error("simulated failure")
                }
            }
            assertContentEquals(old, Files.readAllBytes(target))
            assertEquals(listOf("pack.zip"), root.list()!!.toList())
        } finally {
            root.deleteRecursively()
        }
    }
}
