package com.rubikscan2.vision

interface RgbImage {
    val width: Int
    val height: Int
    fun getPixelRgb(x: Int, y: Int): Int
}

class ArrayRgbImage(
    override val width: Int,
    override val height: Int,
    private val pixels: IntArray,
) : RgbImage {
    init {
        require(pixels.size == width * height) { "Pixel buffer size mismatch" }
    }

    override fun getPixelRgb(x: Int, y: Int): Int {
        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)
        return pixels[cy * width + cx]
    }
}

/**
 * Direct YUV_420_888 plane sampler with display rotation handling.
 * Avoids allocating a full-frame Bitmap on every CameraX analysis frame!
 */
class YuvSamplerImage(
    private val rawWidth: Int,
    private val rawHeight: Int,
    private val yBytes: ByteArray,
    private val yRowStride: Int,
    private val uBytes: ByteArray,
    private val uRowStride: Int,
    private val uPixelStride: Int,
    private val vBytes: ByteArray,
    private val vRowStride: Int,
    private val vPixelStride: Int,
    private val rotationDegrees: Int,
) : RgbImage {
    private val rotated90or270 = rotationDegrees == 90 || rotationDegrees == 270
    override val width: Int = if (rotated90or270) rawHeight else rawWidth
    override val height: Int = if (rotated90or270) rawWidth else rawHeight

    override fun getPixelRgb(x: Int, y: Int): Int {
        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)

        val sx: Int
        val sy: Int
        when (rotationDegrees) {
            90 -> {
                sx = cy
                sy = rawHeight - 1 - cx
            }
            180 -> {
                sx = rawWidth - 1 - cx
                sy = rawHeight - 1 - cy
            }
            270 -> {
                sx = rawWidth - 1 - cy
                sy = cx
            }
            else -> {
                sx = cx
                sy = cy
            }
        }

        val yVal = yBytes[sy * yRowStride + sx].toInt() and 0xFF
        val uvX = sx ushr 1
        val uvY = sy ushr 1
        val uVal = (uBytes[uvY * uRowStride + uvX * uPixelStride].toInt() and 0xFF) - 128
        val vVal = (vBytes[uvY * vRowStride + uvX * vPixelStride].toInt() and 0xFF) - 128

        val r = (yVal + 1.402f * vVal).toInt().coerceIn(0, 255)
        val g = (yVal - 0.344136f * uVal - 0.714136f * vVal).toInt().coerceIn(0, 255)
        val b = (yVal + 1.772f * uVal).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
