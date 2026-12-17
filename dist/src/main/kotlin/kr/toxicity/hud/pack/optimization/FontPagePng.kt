package kr.toxicity.hud.pack.optimization

import java.awt.image.BufferedImage
import java.awt.image.IndexColorModel
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import javax.imageio.ImageIO

/** Lossless 1-bit encoding for generated white glyph pages with binary alpha. */
internal object FontPagePng {
    private const val WHITE = -1

    fun store(
        image: BufferedImage,
        namespace: String,
        folder: String,
        files: MutableMap<String, ByteArray>,
        overrides: Set<String>
    ): String? {
        val output = ByteArrayOutputStream()
        if (!ImageIO.write(image, "png", output)) return null
        val bytes = compact(image, output.toByteArray())
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString(0, 16)
        val name = "$folder/$digest.png"
        val path = "assets/$namespace/textures/$name"
        if (path in overrides || "$path.mcmeta" in overrides || "$path.mcmeta" in files) return null
        if (path in files && !files.getValue(path).contentEquals(bytes)) return null
        files[path] = bytes
        return "$namespace:$name"
    }

    fun compact(image: BufferedImage, original: ByteArray): ByteArray {
        val width = image.width
        val height = image.height
        val row = IntArray(width)
        var transparent: Int? = null
        // Keep the entire ARGB value, even for fully transparent pixels.
        for (y in 0 until height) {
            image.getRGB(0, y, width, 1, row, 0, width)
            for (pixel in row) {
                if (pixel == WHITE) continue
                if (pixel ushr 24 != 0) return original
                if (transparent != null && transparent != pixel) return original
                transparent = pixel
            }
        }
        val palette = intArrayOf(transparent ?: 0, WHITE)
        val model = IndexColorModel(1, 2, palette, 0, true, 0, java.awt.image.DataBuffer.TYPE_BYTE)
        val compact = BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY, model)
        for (y in 0 until height) {
            image.getRGB(0, y, width, 1, row, 0, width)
            for (x in row.indices) row[x] = if (row[x] == WHITE) 1 else 0
            compact.raster.setSamples(0, y, width, 1, 0, row)
        }

        return try {
            val encoded = ByteArrayOutputStream().use { out ->
                if (!ImageIO.write(compact, "png", out)) return original
                out.toByteArray()
            }
            if (encoded.size < original.size) encoded else original
        } catch (_: IOException) {
            original
        }
    }
}
