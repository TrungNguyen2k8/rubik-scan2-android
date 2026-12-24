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
    private val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
    private val rotated90or270 = normalizedRotation == 90 || normalizedRotation == 270
    override val width: Int = if (rotated90or270) rawHeight else rawWidth
    override val height: Int = if (rotated90or270) rawWidth else rawHeight

    override fun getPixelRgb(x: Int, y: Int): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || width <= 0 || height <= 0) {
            return 0xFF000000.toInt()
        }
        if (yBytes.isEmpty()) {
            return 0xFF000000.toInt()
        }

        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)

        val rawSx: Int
        val rawSy: Int
        when (normalizedRotation) {
            90 -> {
                rawSx = cy
                rawSy = rawHeight - 1 - cx
            }
            180 -> {
                rawSx = rawWidth - 1 - cx
                rawSy = rawHeight - 1 - cy
            }
            270 -> {
                rawSx = rawWidth - 1 - cy
                rawSy = cx
            }
            else -> {
                rawSx = cx
                rawSy = cy
            }
        }

        val sx = rawSx.coerceIn(0, rawWidth - 1)
        val sy = rawSy.coerceIn(0, rawHeight - 1)

        val yIdx = (sy * yRowStride + sx).coerceIn(0, yBytes.lastIndex)
        val yVal = yBytes[yIdx].toInt() and 0xFF

        val uvX = sx ushr 1
        val uvY = sy ushr 1
        val uVal = if (uBytes.isNotEmpty()) {
            val uIdx = (uvY * uRowStride + uvX * uPixelStride).coerceIn(0, uBytes.lastIndex)
            (uBytes[uIdx].toInt() and 0xFF) - 128
        } else {
            0
        }
        val vVal = if (vBytes.isNotEmpty()) {
            val vIdx = (uvY * vRowStride + uvX * vPixelStride).coerceIn(0, vBytes.lastIndex)
            (vBytes[vIdx].toInt() and 0xFF) - 128
        } else {
            0
        }

        val r = (yVal + 1.402f * vVal).toInt().coerceIn(0, 255)
        val g = (yVal - 0.344136f * uVal - 0.714136f * vVal).toInt().coerceIn(0, 255)
        val b = (yVal + 1.772f * uVal).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
