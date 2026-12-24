package com.rubikscan2.vision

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
}
