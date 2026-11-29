package com.perol.asdpl.pixivez.ui.common.view

import android.graphics.Bitmap
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import java.security.MessageDigest

internal class PixelationTransformation : BitmapTransformation() {
    override fun transform(
        pool: BitmapPool,
        toTransform: Bitmap,
        outWidth: Int,
        outHeight: Int,
    ): Bitmap {
        val width = toTransform.width
        val height = toTransform.height
        val pixels = IntArray(width * height)
        toTransform.getPixels(pixels, 0, width, 0, 0, width, height)
        val mosaic = pixelate(pixels, width, height)
        return pool.get(width, height, Bitmap.Config.ARGB_8888).apply {
            density = toTransform.density
            setPixels(mosaic, 0, width, 0, 0, width, height)
        }
    }

    override fun equals(other: Any?) = other is PixelationTransformation

    override fun hashCode() = ID.hashCode()

    override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        messageDigest.update(ID.toByteArray(Charsets.UTF_8))
    }

    private companion object {
        const val ID = "com.perol.asdpl.pixivez.view.PixelationTransformation"
    }
}

internal fun pixelate(
    pixels: IntArray,
    width: Int,
    height: Int,
): IntArray {
    val mosaic = IntArray(pixels.size)
    val blockSize = 4
    for (top in 0 until height step blockSize) {
        for (left in 0 until width step blockSize) {
            // The original filter bilinearly samples at the top-left grid intersection.
            val previousX = (left - 1).coerceAtLeast(0)
            val previousY = (top - 1).coerceAtLeast(0)
            val topLeft = pixels[previousY * width + previousX]
            val topRight = pixels[previousY * width + left]
            val bottomLeft = pixels[top * width + previousX]
            val bottomRight = pixels[top * width + left]
            var color = 0xff000000.toInt()
            for (shift in 0..16 step 8) {
                val channelSum =
                    ((topLeft ushr shift) and 255) +
                        ((topRight ushr shift) and 255) +
                        ((bottomLeft ushr shift) and 255) +
                        ((bottomRight ushr shift) and 255)
                color = color or (((channelSum + 2) / 4) shl shift)
            }
            val right = minOf(left + blockSize, width)
            val bottom = minOf(top + blockSize, height)
            for (row in top until bottom) {
                mosaic.fill(color, row * width + left, row * width + right)
            }
        }
    }
    return mosaic
}
