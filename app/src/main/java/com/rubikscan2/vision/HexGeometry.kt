package com.rubikscan2.vision

import com.rubikscan2.core.Face
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class Point2D(val x: Float, val y: Float)

data class CubePose(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val angleDeg: Float = 0f,
)

data class FaceQuad(
    val tl: Point2D,
    val tr: Point2D,
    val br: Point2D,
    val bl: Point2D,
)

class Homography3x3(private val m: DoubleArray) {
    fun project(u: Float, v: Float): Point2D {
        val x = u.toDouble()
        val y = v.toDouble()
        val denom = m[6] * x + m[7] * y + m[8]
        val px = (m[0] * x + m[1] * y + m[2]) / denom
        val py = (m[3] * x + m[4] * y + m[5]) / denom
        return Point2D(px.toFloat(), py.toFloat())
    }

    companion object {
        /**
         * Computes projective homography mapping unit square (0,0)->tl, (1,0)->tr, (1,1)->br, (0,1)->bl.
         */
        fun fromUnitSquare(quad: FaceQuad): Homography3x3 {
            val src = arrayOf(
                0.0 to 0.0,
                1.0 to 0.0,
                1.0 to 1.0,
                0.0 to 1.0,
            )
            val dst = arrayOf(
                quad.tl.x.toDouble() to quad.tl.y.toDouble(),
                quad.tr.x.toDouble() to quad.tr.y.toDouble(),
                quad.br.x.toDouble() to quad.br.y.toDouble(),
                quad.bl.x.toDouble() to quad.bl.y.toDouble(),
            )

            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val (sx, sy) = src[i]
                val (dx, dy) = dst[i]
                val r0 = i * 2
                a[r0][0] = sx
                a[r0][1] = sy
                a[r0][2] = 1.0
                a[r0][6] = -dx * sx
                a[r0][7] = -dx * sy
                a[r0][8] = dx

                val r1 = r0 + 1
                a[r1][3] = sx
                a[r1][4] = sy
                a[r1][5] = 1.0
                a[r1][6] = -dy * sx
                a[r1][7] = -dy * sy
                a[r1][8] = dy
            }

            val sol = solveLinear8x8(a)
            return Homography3x3(doubleArrayOf(sol[0], sol[1], sol[2], sol[3], sol[4], sol[5], sol[6], sol[7], 1.0))
        }

        private fun solveLinear8x8(mat: Array<DoubleArray>): DoubleArray {
            val n = 8
            for (col in 0 until n) {
                var pivot = col
                for (row in col + 1 until n) {
                    if (abs(mat[row][col]) > abs(mat[pivot][col])) {
                        pivot = row
                    }
                }
                val tmp = mat[col]
                mat[col] = mat[pivot]
                mat[pivot] = tmp

                val div = mat[col][col]
                require(abs(div) > 1e-12) { "Degenerate homography quad" }
                for (j in col..n) {
                    mat[col][j] /= div
                }
                for (row in 0 until n) {
                    if (row == col) continue
                    val factor = mat[row][col]
                    for (j in col..n) {
                        mat[row][j] -= factor * mat[col][j]
                    }
                }
            }
            return DoubleArray(n) { mat[it][n] }
        }
    }
}

enum class RhombusSlot { TOP, RIGHT, LEFT }

data class HexRig(
    val center: Point2D,
    val outer: List<Point2D>, // V0 (top) .. V5 (top-left) clockwise
) {
    /** Raw 3-rhombus layout used by the live camera overlay & auto-capture analyzer. */
    fun rawQuad(slot: RhombusSlot): FaceQuad = when (slot) {
        RhombusSlot.TOP -> FaceQuad(outer[0], outer[1], center, outer[5])
        RhombusSlot.RIGHT -> FaceQuad(center, outer[1], outer[2], outer[3])
        RhombusSlot.LEFT -> FaceQuad(outer[5], center, outer[3], outer[4])
    }

    /**
     * Exact Kociemba-oriented quad for Photo 1 (UFR vertex at center).
     */
    fun photo1FaceQuad(face: Face): FaceQuad = when (face) {
        Face.U -> FaceQuad(outer[0], outer[1], center, outer[5])
        Face.R -> FaceQuad(center, outer[1], outer[2], outer[3])
        Face.F -> FaceQuad(outer[5], center, outer[3], outer[4])
        else -> throw IllegalArgumentException("Face $face is not in Photo 1 (UFR)")
    }

    /**
     * Exact Kociemba-oriented quad for Photo 2 (DBL vertex at center),
     * trying cyclic 120° rotation `rot ∈ {0, 1, 2}`.
     */
    fun photo2FaceQuad(face: Face, rot: Int): FaceQuad {
        val shift = ((rot % 3) + 3) % 3 * 2
        fun v(idx: Int) = outer[(idx + shift) % 6]
        return when (face) {
            Face.D -> FaceQuad(v(5), v(0), v(1), center)
            Face.B -> FaceQuad(v(2), v(3), center, v(1))
            Face.L -> FaceQuad(v(3), v(4), v(5), center)
            else -> throw IllegalArgumentException("Face $face is not in Photo 2 (DBL)")
        }
    }

    companion object {
        fun fromPose(pose: CubePose): HexRig {
            val outer = List(6) { i ->
                val angle = (-90.0 + pose.angleDeg + i * 60.0) * PI / 180.0
                Point2D(
                    x = pose.cx + (pose.radius * cos(angle)).toFloat(),
                    y = pose.cy + (pose.radius * sin(angle)).toFloat(),
                )
            }
            return HexRig(Point2D(pose.cx, pose.cy), outer)
        }

        fun defaultForViewport(width: Float, height: Float, radiusFactor: Float = 0.39f): HexRig =
            fromPose(CubePose(width / 2f, height / 2f, min(width, height) * radiusFactor, 0f))
    }
}

/**
 * Exact coordinate conversion matching CameraX PreviewView.ScaleType.FILL_CENTER.
 */
object CoordinateMapper {
    fun imageToView(pt: Point2D, imgW: Float, imgH: Float, viewW: Float, viewH: Float): Point2D {
        if (imgW <= 0f || imgH <= 0f || viewW <= 0f || viewH <= 0f) return pt
        val scale = max(viewW / imgW, viewH / imgH)
        val offsetX = (viewW - imgW * scale) / 2f
        val offsetY = (viewH - imgH * scale) / 2f
        return Point2D(pt.x * scale + offsetX, pt.y * scale + offsetY)
    }

    fun viewToImage(pt: Point2D, imgW: Float, imgH: Float, viewW: Float, viewH: Float): Point2D {
        if (imgW <= 0f || imgH <= 0f || viewW <= 0f || viewH <= 0f) return pt
        val scale = max(viewW / imgW, viewH / imgH)
        val offsetX = (viewW - imgW * scale) / 2f
        val offsetY = (viewH - imgH * scale) / 2f
        return Point2D(
            ((pt.x - offsetX) / scale).coerceIn(0f, imgW - 1f),
            ((pt.y - offsetY) / scale).coerceIn(0f, imgH - 1f),
        )
    }

    fun rigImageToView(rig: HexRig, imgW: Float, imgH: Float, viewW: Float, viewH: Float): HexRig =
        HexRig(
            center = imageToView(rig.center, imgW, imgH, viewW, viewH),
            outer = rig.outer.map { imageToView(it, imgW, imgH, viewW, viewH) },
        )
}
