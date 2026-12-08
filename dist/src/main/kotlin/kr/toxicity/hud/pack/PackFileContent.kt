package kr.toxicity.hud.pack

import java.nio.file.Files
import java.nio.file.Path
import java.util.Arrays

internal object PackFileContent {
    fun matches(path: Path, expected: ByteArray): Boolean = runCatching {
        if (!Files.isRegularFile(path) || Files.size(path) != expected.size.toLong()) return false
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(minOf(8192, expected.size))
            var offset = 0
            while (offset < expected.size) {
                val count = minOf(buffer.size, expected.size - offset)
                if (input.readNBytes(buffer, 0, count) != count ||
                    !Arrays.equals(buffer, 0, count, expected, offset, offset + count)) return false
                offset += count
            }
            input.read() == -1
        }
    }.getOrDefault(false)
}
