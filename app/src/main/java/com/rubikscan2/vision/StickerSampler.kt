package com.rubikscan2.vision

import com.rubikscan2.core.Face
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class LabColor(val l: Double, val a: Double, val b: Double)

object ColorSpace {
    private fun srgbChannelToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun labF(t: Double): Double =
        if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116.0

    fun rgbToLab(rgb: Int): LabColor {
        val r = srgbChannelToLinear(((rgb shr 16) and 0xFF) / 255.0)
        val g = srgbChannelToLinear(((rgb shr 8) and 0xFF) / 255.0)
        val b = srgbChannelToLinear((rgb and 0xFF) / 255.0)

        // D65 reference white
        val x = (r * 0.4124564 + g * 0.3575761 + b * 0.1804375) / 0.95047
        val y = (r * 0.2126729 + g * 0.7151522 + b * 0.0721750) / 1.00000
        val z = (r * 0.0193339 + g * 0.1191920 + b * 0.9503041) / 1.08883

        val fx = labF(x)
        val fy = labF(y)
        val fz = labF(z)

        return LabColor(
            l = 116.0 * fy - 16.0,
            a = 500.0 * (fx - fy),
            b = 200.0 * (fy - fz),
        )
    }

    /**
     * Standard CIEDE2000 perceptual color difference (ΔE2000).
     */
    fun deltaE2000(c1: LabColor, c2: LabColor): Double {
        val c1ab = hypot(c1.a, c1.b)
        val c2ab = hypot(c2.a, c2.b)
        val cabAvg = (c1ab + c2ab) / 2.0
        val cabAvg7 = cabAvg.pow(7)
        val p25_7 = 25.0.pow(7)
        val g = 0.5 * (1.0 - sqrt(cabAvg7 / (cabAvg7 + p25_7)))

        val a1p = c1.a * (1.0 + g)
        val a2p = c2.a * (1.0 + g)
        val c1p = hypot(a1p, c1.b)
        val c2p = hypot(a2p, c2.b)

        val h1p = hueAngleDeg(a1p, c1.b)
        val h2p = hueAngleDeg(a2p, c2.b)

        val dLp = c2.l - c1.l
        val dCp = c2p - c1p
        val dhp = when {
            c1p * c2p == 0.0 -> 0.0
            abs(h2p - h1p) <= 180.0 -> h2p - h1p
            h2p - h1p > 180.0 -> h2p - h1p - 360.0
            else -> h2p - h1p + 360.0
        }
        val dHp = 2.0 * sqrt(c1p * c2p) * sin(Math.toRadians(dhp / 2.0))

        val lpAvg = (c1.l + c2.l) / 2.0
        val cpAvg = (c1p + c2p) / 2.0
        val hpAvg = when {
            c1p * c2p == 0.0 -> h1p + h2p
            abs(h1p - h2p) <= 180.0 -> (h1p + h2p) / 2.0
            h1p + h2p < 360.0 -> (h1p + h2p + 360.0) / 2.0
            else -> (h1p + h2p - 360.0) / 2.0
        }

        val t = 1.0 -
            0.17 * cos(Math.toRadians(hpAvg - 30.0)) +
            0.24 * cos(Math.toRadians(2.0 * hpAvg)) +
            0.32 * cos(Math.toRadians(3.0 * hpAvg + 6.0)) -
            0.20 * cos(Math.toRadians(4.0 * hpAvg - 63.0))

        val dTheta = 30.0 * exp(-((hpAvg - 275.0) / 25.0).pow(2))
        val cpAvg7 = cpAvg.pow(7)
        val rc = 2.0 * sqrt(cpAvg7 / (cpAvg7 + p25_7))
        val sl = 1.0 + (0.015 * (lpAvg - 50.0).pow(2)) / sqrt(20.0 + (lpAvg - 50.0).pow(2))
        val sc = 1.0 + 0.045 * cpAvg
        val sh = 1.0 + 0.015 * cpAvg * t
        val rt = -sin(Math.toRadians(2.0 * dTheta)) * rc

        val lTerm = dLp / sl
        val cTerm = dCp / sc
        val hTerm = dHp / sh
        return sqrt((lTerm * lTerm + cTerm * cTerm + hTerm * hTerm + rt * cTerm * hTerm).coerceAtLeast(0.0))
    }

    private fun hueAngleDeg(a: Double, b: Double): Double {
        if (a == 0.0 && b == 0.0) return 0.0
        val deg = Math.toDegrees(kotlin.math.atan2(b, a))
        return if (deg >= 0.0) deg else deg + 360.0
    }
}

data class SampledPatch(
    val rgb: Int,
    val lab: LabColor,
    val intraVariance: Float,
)

object StickerSampler {
    /**
     * Samples the 9 stickers of a single face quad using projective homography.
     * Takes a 5x5 grid inside the central 40% of each sticker, discards top 15% glare & bottom 15% shadow,
     * and computes median RGB + CIELAB + intra-patch color spread.
     */
    fun sampleFace(image: RgbImage, quad: FaceQuad): List<SampledPatch> {
        val h = Homography3x3.fromUnitSquare(quad)
        val patches = ArrayList<SampledPatch>(9)
        val sampleRs = IntArray(25)
        val sampleGs = IntArray(25)
        val sampleBs = IntArray(25)
        val sampleLums = DoubleArray(25)

        for (row in 0 until 3) {
            for (col in 0 until 3) {
                var n = 0
                for (sy in 0 until 5) {
                    val v = (row + 0.30f + sy * 0.10f) / 3f
                    for (sx in 0 until 5) {
                        val u = (col + 0.30f + sx * 0.10f) / 3f
                        val p = h.project(u, v)
                        val rgb = image.getPixelRgb(p.x.toInt(), p.y.toInt())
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

                // Trim top 15% brightest (specular glare) and bottom 15% darkest (shadow/bevel)
                val indices = (0 until n).sortedBy { sampleLums[it] }
                val lo = 4
                val hi = n - 4 // keep 17 middle samples
                val keptRs = IntArray(hi - lo) { sampleRs[indices[lo + it]] }.also { it.sort() }
                val keptGs = IntArray(hi - lo) { sampleGs[indices[lo + it]] }.also { it.sort() }
                val keptBs = IntArray(hi - lo) { sampleBs[indices[lo + it]] }.also { it.sort() }
                val mid = (hi - lo) / 2
                val medR = keptRs[mid]
                val medG = keptGs[mid]
                val medB = keptBs[mid]
                val medRgb = (0xFF shl 24) or (medR shl 16) or (medG shl 8) or medB
                val medLab = ColorSpace.rgbToLab(medRgb)

                // Compute mean color spread relative to median
                var spreadSum = 0.0
                for (k in lo until hi) {
                    val idx = indices[k]
                    val dr = (sampleRs[idx] - medR).toDouble()
                    val dg = (sampleGs[idx] - medG).toDouble()
                    val db = (sampleBs[idx] - medB).toDouble()
                    spreadSum += sqrt(dr * dr + dg * dg + db * db)
                }
                val variance = (spreadSum / (hi - lo)).toFloat()
                patches.add(SampledPatch(medRgb, medLab, variance))
            }
        }
        return patches
    }

    /** Computes lightweight gradient sharpness score inside the hexagon region. */
    fun estimateSharpness(image: RgbImage, rig: HexRig): Float {
        val c = rig.center
        val r = abs(rig.center.y - rig.outer[0].y) * 0.65f
        val x0 = (c.x - r).toInt().coerceAtLeast(1)
        val x1 = (c.x + r).toInt().coerceAtMost(image.width - 2)
        val y0 = (c.y - r).toInt().coerceAtLeast(1)
        val y1 = (c.y + r).toInt().coerceAtMost(image.height - 2)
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

    /**
     * Multi-frame temporal median fusion to cancel sensor noise and 50Hz indoor LED flicker.
     */
    fun medianFuse(frames: List<List<SampledPatch>>): List<SampledPatch> {
        require(frames.isNotEmpty()) { "Cannot fuse empty frame list" }
        val count = frames[0].size
        return List(count) { idx ->
            val rs = IntArray(frames.size) { (frames[it][idx].rgb shr 16) and 0xFF }.also { it.sort() }
            val gs = IntArray(frames.size) { (frames[it][idx].rgb shr 8) and 0xFF }.also { it.sort() }
            val bs = IntArray(frames.size) { frames[it][idx].rgb and 0xFF }.also { it.sort() }
            val vs = FloatArray(frames.size) { frames[it][idx].intraVariance }.also { it.sort() }
            val mid = frames.size / 2
            val rgb = (0xFF shl 24) or (rs[mid] shl 16) or (gs[mid] shl 8) or bs[mid]
            SampledPatch(rgb, ColorSpace.rgbToLab(rgb), vs[mid])
        }
    }

    /**
     * Maps raw rhombus patches (TOP, RIGHT, LEFT) from a Photo 2 image directly into Kociemba (D, B, L)
     * faces by resampling using the exact rotated homography quads.
     */
    fun samplePhoto1(image: RgbImage, rig: HexRig): Map<Face, List<SampledPatch>> = mapOf(
        Face.U to sampleFace(image, rig.photo1FaceQuad(Face.U)),
        Face.R to sampleFace(image, rig.photo1FaceQuad(Face.R)),
        Face.F to sampleFace(image, rig.photo1FaceQuad(Face.F)),
    )

    fun samplePhoto2(image: RgbImage, rig: HexRig, rot: Int): Map<Face, List<SampledPatch>> = mapOf(
        Face.D to sampleFace(image, rig.photo2FaceQuad(Face.D, rot)),
        Face.B to sampleFace(image, rig.photo2FaceQuad(Face.B, rot)),
        Face.L to sampleFace(image, rig.photo2FaceQuad(Face.L, rot)),
    )

    /**
     * Remaps a cached 27-patch raw rhombus capture (captured in Photo 2 slot order) into
     * Kociemba-oriented D, B, L faces for a given cyclic 120° rotation without needing the Bitmap!
     */
    fun remapCachedRhombusToPhoto2Faces(rawTop: List<SampledPatch>, rawRight: List<SampledPatch>, rawLeft: List<SampledPatch>, rot: Int): Map<Face, List<SampledPatch>> {
        // Rotate 3x3 face sticker grid cleanly to match each physical 120° rotation around DBL
        fun rotateCCW90(g: List<SampledPatch>): List<SampledPatch> = List(9) { i ->
            val r = i / 3; val c = i % 3
            g[c * 3 + (2 - r)]
        }
        fun rotateCW90(g: List<SampledPatch>): List<SampledPatch> = List(9) { i ->
            val r = i / 3; val c = i % 3
            g[(2 - c) * 3 + r]
        }
        fun rotate180(g: List<SampledPatch>): List<SampledPatch> = g.reversed()

        // Verify exact grid orientations matching HexGeometry.photo2FaceQuad:
        // rawTOP: TL=V5, TR=V0, BR=C, BL=V1 (Wait! rawQuad(TOP) is (V0,V1,C,V5) -> rotated CW90 gives (V5,V0,V1,C) = D!)
        // rawRIGHT: (C,V1,V2,V3) -> 180° gives (V2,V3,C,V1) = B!
        // rawLEFT: (V5,C,V3,V4) -> rotate180 gives (V3,V4,V5,C) = L!
        // When rot=0: TOP->D, RIGHT->B, LEFT->L
        // When rot=1 (+120° CW shift of labels): RIGHT->D, LEFT->B, TOP->L
        // When rot=2 (+240° CW shift): LEFT->D, TOP->B, RIGHT->L
        return when (((rot % 3) + 3) % 3) {
            // rot = 0: D=TOP (V5,V0,V1,C), B=RIGHT (V2,V3,C,V1), L=LEFT (V3,V4,V5,C)
            0 -> mapOf(
                Face.D to rotateCW90(rawTop),
                Face.B to rotate180(rawRight),
                Face.L to rotate180(rawLeft),
            )
            // rot = 1: D=RIGHT (V1,V2,V3,C), B=LEFT (V4,V5,C,V3), L=TOP (V5,V0,V1,C)
            1 -> mapOf(
                Face.D to rotateCCW90(rawRight),
                Face.B to rotateCW90(rawLeft),
                Face.L to rotateCW90(rawTop),
            )
            // rot = 2: D=LEFT (V3,V4,V5,C), B=TOP (V0,V1,C,V5), L=RIGHT (V1,V2,V3,C)
            else -> mapOf(
                Face.D to rotate180(rawLeft),
                Face.B to rawTop,
                Face.L to rotateCCW90(rawRight),
            )
        }
    }
}
