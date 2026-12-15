package kr.toxicity.hud.pack

import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object PackZipWriter {
    // A fixed local DOS timestamp avoids machine-timezone-dependent ZIP entry metadata.
    private val timestamp = LocalDateTime.of(1980, 1, 2, 0, 0)

    fun write(target: Path, files: Map<String, ByteArray>, protection: Boolean, deterministic: Boolean = true): ByteArray {
        val digest = MessageDigest.getInstance("SHA-1")
        AtomicFileOutput.replace(target, publicOutput = true) { staging ->
            ZipOutputStream(DigestOutputStream(Files.newOutputStream(staging).buffered(), digest)).use { zip ->
                zip.setComment("BetterHud's resource pack.")
                zip.setLevel(Deflater.BEST_COMPRESSION)
                for ((path, bytes) in files.toSortedMap()) {
                    val entry = ZipEntry(path).apply { if (deterministic) setTimeLocal(timestamp) }
                    zip.putNextEntry(entry)
                    zip.write(bytes)
                    zip.closeEntry()
                    // Preserve the existing optional upstream pack-protection behavior.
                    if (protection) {
                        entry.crc = bytes.size.toLong()
                        entry.size = if (bytes.isEmpty()) 0L
                        else BigInteger(bytes).mod(BigInteger.valueOf(Long.MAX_VALUE)).toLong()
                    }
                }
            }
        }
        return digest.digest()
    }
}
