package kr.toxicity.hud.pack

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat

/** Cache completed ZIP builds, not the intermediate pack-generation tasks. */
internal class PackBuildCache(
    private val marker: Path,
    target: Path,
    files: Map<String, ByteArray>,
    protection: Boolean,
    deterministic: Boolean = true
) {
    private val target = target.toAbsolutePath().normalize()
    private val inputHash: String

    init {
        val digest = MessageDigest.getInstance("SHA-256")
        val length = ByteBuffer.allocate(Int.SIZE_BYTES)
        fun field(bytes: ByteArray) {
            length.clear()
            length.putInt(bytes.size)
            digest.update(length.array())
            digest.update(bytes)
        }
        val format = if (deterministic) "betterhud-zip-v2-deterministic" else "betterhud-zip-v2-upstream"
        field(format.encodeToByteArray())
        field(this.target.toString().encodeToByteArray())
        field(protection.toString().encodeToByteArray())
        for ((path, bytes) in files.toSortedMap()) {
            field(path.encodeToByteArray())
            field(bytes)
        }
        inputHash = HexFormat.of().formatHex(digest.digest())
    }

    /** Verify the actual archive against the previously completed write. */
    fun currentDigest(): ByteArray? = runCatching {
        if (!Files.isRegularFile(marker) || !Files.isRegularFile(target)) return null
        val lines = Files.readAllLines(marker)
        if (lines.size != 2 || lines[0] != inputHash) return null
        val digest = MessageDigest.getInstance("SHA-1")
        DigestInputStream(Files.newInputStream(target).buffered(), digest).use {
            it.transferTo(OutputStream.nullOutputStream())
        }
        val actual = digest.digest()
        if (HexFormat.of().formatHex(actual) != lines[1]) null else actual
    }.getOrNull()

    fun commit(outputDigest: ByteArray) {
        AtomicFileOutput.replace(marker) {
            Files.writeString(it, inputHash + "\n" + HexFormat.of().formatHex(outputDigest) + "\n")
        }
    }
}
