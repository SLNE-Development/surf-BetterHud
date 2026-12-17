package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/** Packs consecutive generated providers without crossing a font fallback or changing glyph advances. */
internal class BitmapAtlas(
    private val files: MutableMap<String, ByteArray>,
    private val pages: Set<String>,
    private val overrides: Set<String>
) {
    private data class Grid(val path: String, val rows: List<String>)
    private data class Sheet(val grid: Grid, val image: BufferedImage, val columns: Int, val codes: List<Int>) {
        val width = image.width / columns
        val height = image.height / grid.rows.size
        val count = codes.count { it != 0 }
    }
    private data class Atlas(val file: String, val chars: JsonArray)

    private val sheets = mutableMapOf<Grid, Sheet>()
    private val atlases = mutableMapOf<List<Grid>, Atlas>()

    fun merge(entries: JsonArray): JsonArray {
        val result = JsonArray()
        var start = 0
        while (start < entries.size()) {
            val first = entries[start].asJsonObject
            val run = mutableListOf<Sheet>()
            var count = 0
            var best = 0
            var width = 0
            var area = 0L
            val seen = HashSet<Int>()
            for (index in start until entries.size()) {
                val next = entries[index].asJsonObject
                if (next["ascent"] != first["ascent"] || next["height"] != first["height"]) break
                val sheet = sheet(next) ?: break
                if (run.isNotEmpty() && run.first().height != sheet.height) break
                if (count + sheet.count > 256 || sheet.codes.any { it != 0 && !seen.add(it) }) break
                run.add(sheet)
                count += sheet.count
                width = maxOf(width, sheet.width)
                area += sheet.width.toLong() * sheet.height * sheet.count
                val columns = columns(count, width, sheet.height) ?: break
                val lines = (count + columns - 1) / columns
                val packed = width.toLong() * columns * sheet.height * lines
                // Allow small three-piece backgrounds, but bound the cost of transparent padding.
                if (packed <= area + maxOf(1024L, area / 4)) best = run.size
            }

            val atlas = if (best > 1) pack(run.take(best)) else null
            if (atlas == null) {
                result.add(first)
                start++
            } else {
                result.add(first.deepCopy().apply {
                    addProperty("file", atlas.file)
                    add("chars", atlas.chars)
                })
                start += best
            }
        }
        return result
    }

    private fun sheet(provider: JsonObject): Sheet? {
        val path = FontResourcePool.texturePath(provider) ?: return null
        if (path !in pages || path in overrides || "$path.mcmeta" in files || "$path.mcmeta" in overrides ||
            provider.keySet() != setOf("type", "file", "height", "ascent", "chars")) return null
        val grid = Grid(path, provider.getAsJsonArray("chars").map { it.asString })
        return sheets.getOrPut(grid) {
            val rows = grid.rows.map { it.codePoints().toArray() }
            val columns = rows.firstOrNull()?.size ?: return null
            if (columns == 0 || rows.size * columns >= 256 || rows.any { it.size != columns }) return null
            val codes = rows.flatMap { it.asIterable() }
            if (codes.all { it == 0 }) return null
            val image = ImageIO.read((files[path] ?: return null).inputStream()) ?: return null
            if (image.width % columns != 0 || image.height % rows.size != 0 || image.width / columns > 256) return null
            Sheet(grid, image, columns, codes)
        }
    }

    // Prefer the fewest empty cells, then the fewest rows within a 1024 x 1024 texture.
    private fun columns(count: Int, width: Int, height: Int): Int? {
        val maxRows = 1024 / height
        if (maxRows == 0) return null
        val minimum = (count + maxRows - 1) / maxRows
        return (minOf(count, 1024 / width) downTo minimum).minByOrNull { columns ->
            columns * ((count + columns - 1) / columns)
        }
    }

    private fun pack(run: List<Sheet>): Atlas? = atlases.getOrPut(run.map { it.grid }) {
        val count = run.sumOf { it.count }
        val width = run.maxOf { it.width }
        val height = run.first().height
        val columns = columns(count, width, height) ?: return null
        val lines = (count + columns - 1) / columns
        val image = BufferedImage(width * columns, height * lines, BufferedImage.TYPE_INT_ARGB)
        val chars = JsonArray()
        val pixels = IntArray(width * height)
        val row = StringBuilder()
        var index = 0
        for (sheet in run) {
            sheet.codes.forEachIndexed { cell, code ->
                if (code == 0) return@forEachIndexed
                val w = sheet.width
                sheet.image.getRGB(cell % sheet.columns * w, cell / sheet.columns * height, w, height, pixels, 0, w)
                image.setRGB(index % columns * width, index / columns * height, w, height, pixels, 0, w)
                row.appendCodePoint(code)
                index++
                if (index % columns == 0) {
                    chars.add(row.toString())
                    row.clear()
                }
            }
        }
        if (row.isNotEmpty()) chars.add(row.toString() + "\u0000".repeat(columns - index % columns))
        val namespace = run.first().grid.path.removePrefix("assets/").substringBefore('/')
        val file = FontPagePng.store(image, namespace, "atlas", files, overrides) ?: return null
        Atlas(file, chars)
    }
}
