package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/** Shares smaller bitmap pages across providers with the same sparse glyph grid. */
internal class SubsetPages {
    private data class Grid(val texture: String, val rows: List<String>)

    private val groups = mutableMapOf<Grid, MutableList<JsonObject>>()

    fun track(texture: String, provider: JsonObject) {
        val grid = Grid(texture, provider.getAsJsonArray("chars").map { it.asString })
        groups.getOrPut(grid) { mutableListOf() }.add(provider)
    }

    fun compact(files: MutableMap<String, ByteArray>, overridden: Set<String>) {
        for ((grid, providers) in groups) {
            if (providers.size < 2) continue
            val rows = grid.rows.map { it.codePoints().toArray() }
            val columns = rows.first().size
            if (columns == 0 || rows.any { it.size != columns }) continue
            val cells = rows.flatMap { it.asIterable() }
            val used = cells.indices.filter { cells[it] != 0 }
            if (used.isEmpty() || used.size * 2 > cells.size) continue

            val source = ImageIO.read(files.getValue(grid.texture).inputStream()) ?: continue
            if (source.width % columns != 0 || source.height % rows.size != 0) continue
            val width = source.width / columns
            val height = source.height / rows.size
            val stride = minOf(columns, used.size)
            val lines = used.chunked(stride)
            val page = BufferedImage(stride * width, lines.size * height, BufferedImage.TYPE_INT_ARGB)
            val chars = JsonArray()
            val pixels = IntArray(width * height)
            lines.forEachIndexed { y, line ->
                val text = StringBuilder()
                line.forEachIndexed { x, index ->
                    source.getRGB(index % columns * width, index / columns * height, width, height, pixels, 0, width)
                    page.setRGB(x * width, y * height, width, height, pixels, 0, width)
                    text.appendCodePoint(cells[index])
                }
                repeat(stride - line.size) { text.append('\u0000') }
                chars.add(text.toString())
            }

            val namespace = grid.texture.removePrefix("assets/").substringBefore('/')
            val file = FontPagePng.store(page, namespace, "subset", files, overridden) ?: continue
            providers.forEach {
                it.addProperty("file", file)
                it.add("chars", chars)
            }
        }
    }
}
