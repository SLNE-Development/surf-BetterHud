package kr.toxicity.hud.pack

import kr.toxicity.hud.manager.ConfigManagerImpl
import kr.toxicity.hud.util.DATA_FOLDER
import kr.toxicity.hud.util.forEachAsync
import kr.toxicity.hud.util.info
import kr.toxicity.hud.util.subFolder
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.text.DecimalFormat
import java.util.*
import java.util.concurrent.atomic.AtomicInteger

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
            val completed = AtomicInteger()
            byteMap.entries.forEachAsync { (path, bytes) ->
                val target = path.toFile()
                if (!ConfigManagerImpl.surf.enabled || !PackFileContent.matches(target.toPath(), bytes)) {
                    target.outputStream().buffered().use { it.write(bytes) }
                }
                completed.incrementAndGet()
            }
            check(completed.get() == byteMap.size) { "Resource pack folder write did not complete." }
            if (ConfigManagerImpl.clearBuildFolder) pathMap.entries
                .asSequence()
                .filter { (key, _) -> shouldClean(key, ConfigManagerImpl.namespace) }
                .forEach { (_, value) -> value.delete() }
            info("File packed: ${byteMap.values.sumOf { it.size.toLong() }.mbFormat()}")
            return file
        }
    },
    ZIP {
        override fun generate(byteMap: Map<String, ByteArray>): File {
            require(byteMap.containsKey("pack.mcmeta")) { "Incomplete resource pack." }
            val file = File(DATA_FOLDER.parentFile, "${ConfigManagerImpl.buildFolderLocation}.zip")
            val deterministic = ConfigManagerImpl.surf.enabled
            val cache = PackBuildCache(DATA_FOLDER.subFolder(".cache").toPath().resolve("pack-build-v1.txt"),
                file.toPath(), byteMap, ConfigManagerImpl.enableProtection, deterministic)
            val previousDigest = cache.currentDigest()
            val packUuid = if (previousDigest == null) {
                invalidateLegacyHash()
                val digest = PackZipWriter.write(file.toPath(), byteMap, ConfigManagerImpl.enableProtection, deterministic)
                info("Zip packed: ${file.length().mbFormat()}")
                PackUUID.fromDigest(digest).also { uuid ->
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
        private val generatedFont = Regex("surf_(smooth_entry|background_[0-9]+|shared_(offsets|[0-9a-f]{64}))[.]json")

        internal fun shouldClean(path: String, namespace: String): Boolean {
            val prefix = "assets/$namespace"
            if (!path.startsWith(prefix)) return true
            return path.startsWith("$prefix/font/") && generatedFont.matches(path.removePrefix("$prefix/font/"))
        }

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
