package kr.toxicity.hud.pack

import kr.toxicity.hud.manager.ConfigManagerImpl
import kr.toxicity.hud.util.DATA_FOLDER
import kr.toxicity.hud.util.forEachAsync
import kr.toxicity.hud.util.info
import kr.toxicity.hud.util.subFolder
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger
import java.nio.file.Files
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.text.DecimalFormat
import java.util.*
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class PackType {
    FOLDER {
        override fun generate(byteMap: Map<String, ByteArray>): File {
            if (PackUploader.stop()) info("Resource pack host is stopped.")
            require(byteMap.containsKey("pack.mcmeta")) { "Incomplete resource pack." }
            val file = File(DATA_FOLDER.parentFile, ConfigManagerImpl.buildFolderLocation)
            val root = file.toPath().toAbsolutePath().normalize()
            Files.createDirectories(root)
            // A previous upstream run must not mistake the new output for its cached pack.
            invalidateLegacyHash()
            val pathMap = TreeMap<String, File>(Comparator.reverseOrder())
            Files.walk(root).use { stream ->
                stream.filter { it != root }.forEach { path ->
                    pathMap[root.relativize(path).toString().replace(File.separatorChar, '/')] = path.toFile()
                }
            }
            fun String.toFile(): File {
                return synchronized(pathMap) {
                    pathMap.remove(this)
                } ?: File(file, replace('/', File.separatorChar)).apply {
                    parentFile.mkdirs()
                }
            }
            byteMap.entries.forEachAsync { (path, bytes) ->
                val target = path.toFile()
                if (!PackFileContent.matches(target.toPath(), bytes)) {
                    target.outputStream().buffered().use { it.write(bytes) }
                }
            }
            if (ConfigManagerImpl.clearBuildFolder) pathMap.entries
                .asSequence()
                .filter { (key, _) ->  !key.startsWith("assets/${ConfigManagerImpl.namespace}") }
                .forEach { (_, value) -> value.delete() }
            info("File packed: ${byteMap.values.sumOf { it.size.toLong() }.mbFormat()}")
            return file
        }
    },
    ZIP {
        override fun generate(byteMap: Map<String, ByteArray>): File {
            require(byteMap.containsKey("pack.mcmeta")) { "Incomplete resource pack." }
            val file = File(DATA_FOLDER.parentFile, "${ConfigManagerImpl.buildFolderLocation}.zip")
            val cache = PackBuildCache(DATA_FOLDER.subFolder(".cache").toPath().resolve("pack-build-v1.txt"),
                file.toPath(), byteMap, ConfigManagerImpl.enableProtection)
            val previousDigest = cache.currentDigest()
            val packUuid = if (previousDigest == null) {
                invalidateLegacyHash()
                file.parentFile?.mkdirs()
                val digest = MessageDigest.getInstance("SHA-1")
                file.outputStream()
                    .buffered()
                    .let { DigestOutputStream(it, digest) }
                    .let { ZipOutputStream(it) }
                    .use { zip ->
                        zip.setComment("BetterHud's resource pack.")
                        zip.setLevel(Deflater.BEST_COMPRESSION)
                        byteMap.forEach {
                            val entry = ZipEntry(it.key)
                            zip.putNextEntry(entry)
                            zip.write(it.value)
                            zip.closeEntry()
                            if (ConfigManagerImpl.enableProtection) {
                                entry.crc = it.value.size.toLong()
                                entry.size = BigInteger(it.value).mod(BigInteger.valueOf(Long.MAX_VALUE)).toLong()
                            }
                        }
                    }
                info("Zip packed: ${file.length().mbFormat()}")
                PackUUID.from(digest).also { uuid ->
                    uuid.save()
                    cache.commit(uuid.digest)
                }
            } else PackUUID.fromDigest(previousDigest).also { uuid ->
                if (PackUUID.previous != uuid) uuid.save()
            }
            if (ConfigManagerImpl.enableSelfHost) {
                PackUploader.upload(packUuid, file.inputStream().buffered().use {
                    it.readAllBytes()
                })
            }
            return file
        }
    },
    NONE {
        override fun generate(byteMap: Map<String, ByteArray>): File? {
            if (PackUploader.stop()) info("Resource pack host is stopped.")
            return null
        }
    },
    ;
    companion object {
        private val decimal = DecimalFormat("#,###.###")

        private fun Long.mbFormat(): String {
            return "${decimal.format(BigDecimal("$this.000") / BigDecimal("1048576.000"))}MB"
        }

        private fun invalidateLegacyHash() {
            Files.deleteIfExists(DATA_FOLDER.subFolder(".cache").toPath().resolve("zip-hash.txt"))
        }
    }

    abstract fun generate(byteMap: Map<String, ByteArray>): File?
}
