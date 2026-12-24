package com.rubikscan2.vision

import com.rubikscan2.core.Face
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SquareBox(
    val left: Float,
    val top: Float,
    val size: Float,
)

object SquareGridSampler {
    private const val GRID_CELLS = 3
    private const val SAMPLE_STEPS = 5
    private const val CENTRAL_FRACTION = 0.42f
    private const val TRIM_TOP_GLARE_FRACTION = 0.20f
    private const val TRIM_BOTTOM_SHADOW_FRACTION = 0.15f

    /**
     * Samples the 9 stickers of a flat axis-aligned square box in row-major order (0..8).
     * Uses a 5x5 grid inside the central 42% of each cell, trims the top 20% brightest
     * (specular glare) and bottom 15% darkest (shadow/bevel) pixels by luminance, and
     * computes median RGB, CIELAB, and intra-patch color spread.
     */
    fun sample3x3(image: RgbImage, box: SquareBox): List<SampledPatch> {
        val patches = ArrayList<SampledPatch>(9)
        val totalSamples = SAMPLE_STEPS * SAMPLE_STEPS // 25
        val sampleRs = IntArray(totalSamples)
        val sampleGs = IntArray(totalSamples)
        val sampleBs = IntArray(totalSamples)
        val sampleLums = DoubleArray(totalSamples)

        val margin = (1f - CENTRAL_FRACTION) / 2f // 0.29
        val stepFrac = CENTRAL_FRACTION / (SAMPLE_STEPS - 1) // 0.105
        val safeSize = box.size.coerceAtLeast(0f)

        val lo = (totalSamples * TRIM_BOTTOM_SHADOW_FRACTION).roundToInt() // 4
        val hi = totalSamples - (totalSamples * TRIM_TOP_GLARE_FRACTION).roundToInt() // 20
        val keepCount = (hi - lo).coerceAtLeast(1)

        for (row in 0 until GRID_CELLS) {
            for (col in 0 until GRID_CELLS) {
                var n = 0
                for (sy in 0 until SAMPLE_STEPS) {
                    val v = (row + margin + sy * stepFrac) / GRID_CELLS
                    val py = (box.top + v * safeSize).toInt()
                    for (sx in 0 until SAMPLE_STEPS) {
                        val u = (col + margin + sx * stepFrac) / GRID_CELLS
                        val px = (box.left + u * safeSize).toInt()
                        val rgb = image.getPixelRgb(px, py)
                        val r = (rgb shr 16) and 0xFF
                        val g = (rgb shr 8) and 0xFF
                        val b = rgb and 0xFF
                        sampleRs[n] = r
                        sampleGs[n] = g
                        sampleBs[n] = b
                        sampleLums[n] = 0.299 * r + 0.587 * g + 0.114 * b
                        n++
                    }
                }

                val indices = (0 until n).sortedBy { sampleLums[it] }
                val keptRs = IntArray(keepCount) { sampleRs[indices[lo + it]] }.also { it.sort() }
                val keptGs = IntArray(keepCount) { sampleGs[indices[lo + it]] }.also { it.sort() }
                val keptBs = IntArray(keepCount) { sampleBs[indices[lo + it]] }.also { it.sort() }
                val mid = keepCount / 2
                val medR = keptRs[mid]
                val medG = keptGs[mid]
                val medB = keptBs[mid]
                val medRgb = (0xFF shl 24) or (medR shl 16) or (medG shl 8) or medB
                val medLab = ColorSpace.rgbToLab(medRgb)

                var spreadSum = 0.0
                for (k in lo until hi) {
                    val idx = indices[k]
                    val dr = (sampleRs[idx] - medR).toDouble()
                    val dg = (sampleGs[idx] - medG).toDouble()
                    val db = (sampleBs[idx] - medB).toDouble()
                    spreadSum += sqrt(dr * dr + dg * dg + db * db)
                }
                val variance = (spreadSum / keepCount).toFloat()
                patches.add(SampledPatch(medRgb, medLab, variance))
            }
        }
        return patches
    }

    /** Lightweight gradient sharpness score inside the square reticle region. */
    fun estimateSharpness(image: RgbImage, box: SquareBox): Float {
        if (image.width < 3 || image.height < 3 || box.size <= 2f) return 0f
        val x0 = box.left.toInt().coerceAtLeast(1)
        val x1 = (box.left + box.size).toInt().coerceAtMost(image.width - 2)
        val y0 = box.top.toInt().coerceAtLeast(1)
        val y1 = (box.top + box.size).toInt().coerceAtMost(image.height - 2)
        if (x1 <= x0 || y1 <= y0) return 0f

        val step = ((x1 - x0) / 20).coerceAtLeast(2)
        var sum = 0.0
        var count = 0
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                val p0 = lum(image.getPixelRgb(x, y))
                val px = lum(image.getPixelRgb(x + 1, y))
                val py = lum(image.getPixelRgb(x, y + 1))
                sum += abs(px - p0) + abs(py - p0)
                count++
                x += step
            }
            y += step
        }
        return if (count == 0) 0f else (sum / count).toFloat()
    }

    private fun lum(rgb: Int): Int {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    /** Rotates a 3x3 list of face patches 90° clockwise. */
    fun rotateFaceCw90(face: List<SampledPatch>): List<SampledPatch> {
        require(face.size == 9) { "Face patch list must contain exactly 9 patches" }
        return List(9) { i ->
            val r = i / 3
            val c = i % 3
            face[(2 - c) * 3 + r]
        }
    }

    /** Rotates the 9 facelet characters belonging to [face] 90° clockwise inside a 54-char URFDLB string. */
    fun rotateFaceCharsCw90(facelets: String, face: Face): String {
        require(facelets.length == 54) { "Facelet string must contain exactly 54 characters" }
        val offset = Face.ORDERED.indexOf(face) * 9
        val out = facelets.toCharArray()
        for (i in 0 until 9) {
            val r = i / 3
            val c = i % 3
            out[offset + i] = facelets[offset + (2 - c) * 3 + r]
        }
        return out.concatToString()
    }

    /**
     * Maps a centered square reticle in CameraX PreviewView coordinates to image coordinates
     * using exact FILL_CENTER projection via [CoordinateMapper.viewToImage].
     */
    fun boxFromViewSquare(
        viewW: Float,
        viewH: Float,
        imgW: Float,
        imgH: Float,
        sideFraction: Float = 0.64f,
    ): SquareBox {
        if (viewW <= 0f || viewH <= 0f || imgW <= 0f || imgH <= 0f) {
            return SquareBox(0f, 0f, 0f)
        }
        val sideView = min(viewW, viewH) * sideFraction
        val viewLeft = (viewW - sideView) / 2f
        val viewTop = (viewH - sideView) / 2f
        val tl = CoordinateMapper.viewToImage(Point2D(viewLeft, viewTop), imgW, imgH, viewW, viewH)
        val br = CoordinateMapper.viewToImage(
            Point2D(viewLeft + sideView, viewTop + sideView),
            imgW,
            imgH,
            viewW,
            viewH,
        )
        val size = min(br.x - tl.x, br.y - tl.y).coerceAtLeast(0f)
        return SquareBox(left = tl.x, top = tl.y, size = size)
    }
}
