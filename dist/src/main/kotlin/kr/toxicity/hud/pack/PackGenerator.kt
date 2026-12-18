package kr.toxicity.hud.pack

import kr.toxicity.hud.api.plugin.ReloadInfo
import kr.toxicity.hud.manager.ConfigManagerImpl
import kr.toxicity.hud.pack.optimization.FontResourcePool
import kr.toxicity.hud.pack.optimization.FontSubsetRegistry
import kr.toxicity.hud.util.*
import kr.toxicity.hud.util.forEach
import java.io.File
import java.util.*
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

object PackGenerator {
    private val tasks = TreeMap<String, PackFile>()
    private val fontPages = HashSet<String>()
    private val backgroundFonts = BackgroundFonts()
    private val backgroundPages = HashSet<String>()
    private val fontDefinitions = HashSet<String>()

    fun generate(info: ReloadInfo): Map<String, ByteArray> {
        val sender = info.sender
        return try {
            var meta = PackMeta.default
            ConfigManagerImpl.mergeOtherFolders.forEach {
                val mergeTarget = DATA_FOLDER.parentFile.subFolder(it)
                when {
                    mergeTarget.isDirectory -> mergeFolder(mergeTarget) { subMeta ->
                        meta += subMeta
                    }
                    mergeTarget.extension == "zip" -> mergeZip(mergeTarget) { subMeta ->
                        meta += subMeta
                    }
                }
            }
            PackOverlay.entries.forEach {
                it.loadAssets()
            }
            addTask(listOf("pack.mcmeta")) {
                meta.toByteArray()
            }
            BOOTSTRAP.resource("icon.png")?.buffered()?.use {
                val read = it.readAllBytes()
                addTask(listOf("pack.png")) {
                    read
                }
            }
            TreeMap<String, ByteArray>().apply {
                tasks.values.forEachAsync {
                    val get = it()
                    synchronized(this) {
                        put(it.path, get)
                    }
                }
                check(size == tasks.size) { "Resource pack generation did not complete." }
                val settings = ConfigManagerImpl.surf
                if (FontSubsetRegistry.enabled) {
                    runCatching {
                        TreeMap(this).apply {
                            val stats = FontSubsetRegistry.optimize(this, fontPages, fontDefinitions, settings.compactFontPages)
                            info("Font subsetting: ${stats.fonts} fonts, ${stats.removedProviders} removed providers, ${stats.maskedGlyphs} omitted glyphs.")
                        }
                    }.handleFailure(sender) { "Unable to subset fonts; retaining original character sets." }
                        .onSuccess { subset ->
                            fontPages.addAll(subset.keys - keys)
                            clear()
                            putAll(subset)
                        }
                }
                if (settings.deduplicateFontTextures || settings.deduplicateFontProviders) {
                    // Work on a shallow copy. A failed optimization must not damage the original pack.
                    runCatching {
                        TreeMap(this).apply {
                            FontResourcePool.optimize(this, fontPages, fontDefinitions,
                                settings.deduplicateFontTextures, settings.deduplicateFontProviders,
                                mergePages = settings.compactFontPages && settings.deduplicateFontProviders,
                                backgrounds = backgroundPages)
                        }
                    }.handleFailure(sender) { "Unable to optimize fonts; retaining original resources." }
                        .onSuccess { optimized ->
                            clear()
                            putAll(optimized)
                        }
                }
            }
        } finally {
            clearTasks()
        }
    }

    internal fun clearTasks() {
        FontSubsetRegistry.clearUsage()
        synchronized(tasks) {
            tasks.clear()
            fontPages.clear()
            backgroundPages.clear()
            backgroundFonts.clear()
            fontDefinitions.clear()
        }
    }

    private fun mergeFolder(mergeTarget: File, metaBlock: (PackMeta) -> Unit) {
        val mergeLength = mergeTarget.path.length + 1
        fun addFile(target: File) {
            if (target.isDirectory) target.forEach { t ->
                addFile(t)
            } else {
                addTask(target.path.substring(mergeLength).split(File.separatorChar)) {
                    target.inputStream().buffered().use { stream ->
                        stream.readAllBytes()
                    }
                }
            }
        }
        mergeTarget.forEach { target ->
            if (target.name == "pack.mcmeta") {
                runCatching {
                    metaBlock(target.toMcmeta())
                }.getOrElse { e ->
                    e.handle("Invalid pack.mcmeta: ${target.path}")
                }
            } else addFile(target)
        }
    }

    private fun mergeZip(mergeTarget: File, metaBlock: (PackMeta) -> Unit) {
        ZipInputStream(mergeTarget.inputStream().buffered()).use {
            var entry: ZipEntry?
            do {
                entry = it.nextEntry
                entry?.let { e ->
                    val read = it.readAllBytes()
                    if (e.name == "pack.mcmeta") {
                        runCatching {
                            metaBlock(read.toMcmeta())
                        }.getOrElse { e ->
                            e.handle("Invalid pack.mcmeta: ${mergeTarget.path}")
                        }
                    } else {
                        addTask(e.name.split("[/,\\\\]".toRegex())) {
                            read
                        }
                    }
                    it.closeEntry()
                }
            } while (entry != null)
        }
    }

    fun addTask(dir: Iterable<String>, byteArray: () -> ByteArray) = register(dir, null, byteArray)

    internal fun addFontPage(dir: Iterable<String>, byteArray: () -> ByteArray) =
        register(dir, fontPages, byteArray)

    internal fun backgroundSlot(directory: List<String>): BackgroundFonts.Slot? {
        if (!ConfigManagerImpl.surf.batchBackgroundFonts) return null
        return synchronized(tasks) { backgroundFonts.allocate(directory, ::addFontDefinition) }
    }

    internal fun addBackgroundPage(dir: Iterable<String>, byteArray: () -> ByteArray) =
        register(dir, backgroundPages, byteArray)

    internal fun addFontDefinition(dir: Iterable<String>, byteArray: () -> ByteArray) =
        register(dir, fontDefinitions, byteArray)

    private fun register(dir: Iterable<String>, kind: MutableSet<String>?, byteArray: () -> ByteArray) {
        val str = dir.joinToString("/")
        synchronized(tasks) {
            tasks.computeIfAbsent(str) {
                kind?.add(str)
                PackFile(str, byteArray)
            }
        }
    }
}
