package kr.toxicity.hud.pack

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** Publish only a fully written file, with the temporary file on the same filesystem. */
internal object AtomicFileOutput {
    fun replace(target: Path, publicOutput: Boolean = false, write: (Path) -> Unit) {
        val destination = target.toAbsolutePath().normalize()
        val parent = destination.parent
        Files.createDirectories(parent)
        val posix = Files.getFileStore(parent).supportsFileAttributeView("posix")
        val previousPermissions = if (posix && Files.exists(destination))
            Files.getPosixFilePermissions(destination) else null
        // New pack files should have the same default permissions as FileOutputStream,
        // subject to the process umask. Metadata can use the more restrictive default.
        val staging = if (posix && publicOutput) Files.createTempFile(
            parent, ".betterhud-", ".tmp",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-rw-rw-"))
        ) else Files.createTempFile(parent, ".betterhud-", ".tmp")
        try {
            write(staging)
            if (previousPermissions != null) Files.setPosixFilePermissions(staging, previousPermissions)
            try {
                Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(staging, destination, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(staging)
        }
    }
}
