package com.rubikscan2.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.tooling.preview.Preview
import com.rubikscan2.core.Axis
import com.rubikscan2.core.CubeEngine
import com.rubikscan2.core.CubeState
import com.rubikscan2.core.Face
import com.rubikscan2.core.ParsedMove
import com.rubikscan2.ui.theme.RubikScanTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class RenderQuad(
    val pts: List<Vec3>,
    val color: Color,
    val isBorder: Boolean,
    val depth: Float,
)

private fun rotateX(v: Vec3, rad: Float): Vec3 {
    val c = cos(rad); val s = sin(rad)
    return Vec3(v.x, v.y * c - v.z * s, v.y * s + v.z * c)
}

private fun rotateY(v: Vec3, rad: Float): Vec3 {
    val c = cos(rad); val s = sin(rad)
    return Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c)
}

private fun rotateZ(v: Vec3, rad: Float): Vec3 {
    val c = cos(rad); val s = sin(rad)
    return Vec3(v.x * c - v.y * s, v.x * s + v.y * c, v.z)
}

private fun rotateAxis(v: Vec3, axis: Axis, rad: Float): Vec3 = when (axis) {
    Axis.X -> rotateX(v, rad)
    Axis.Y -> rotateY(v, rad)
    Axis.Z -> rotateZ(v, rad)
}

private fun faceQuadVertices(face: Face, cx: Float, cy: Float, cz: Float, half: Float, inset: Float): List<Vec3> {
    val s = half - inset
    return when (face) {
        Face.U -> listOf(
            Vec3(cx - s, cy + half, cz - s),
            Vec3(cx + s, cy + half, cz - s),
            Vec3(cx + s, cy + half, cz + s),
            Vec3(cx - s, cy + half, cz + s),
        )
        Face.D -> listOf(
            Vec3(cx - s, cy - half, cz + s),
            Vec3(cx + s, cy - half, cz + s),
            Vec3(cx + s, cy - half, cz - s),
            Vec3(cx - s, cy - half, cz - s),
        )
        Face.F -> listOf(
            Vec3(cx - s, cy + s, cz + half),
            Vec3(cx + s, cy + s, cz + half),
            Vec3(cx + s, cy - s, cz + half),
            Vec3(cx - s, cy - s, cz + half),
        )
        Face.B -> listOf(
            Vec3(cx + s, cy + s, cz - half),
            Vec3(cx - s, cy + s, cz - half),
            Vec3(cx - s, cy - s, cz - half),
            Vec3(cx + s, cy - s, cz - half),
        )
        Face.R -> listOf(
            Vec3(cx + half, cy + s, cz + s),
            Vec3(cx + half, cy + s, cz - s),
            Vec3(cx + half, cy - s, cz - s),
            Vec3(cx + half, cy - s, cz + s),
        )
        Face.L -> listOf(
            Vec3(cx - half, cy + s, cz - s),
            Vec3(cx - half, cy + s, cz + s),
            Vec3(cx - half, cy - s, cz + s),
            Vec3(cx - half, cy - s, cz - s),
        )
    }
}

private fun faceNormal(face: Face): Vec3 = when (face) {
    Face.U -> Vec3(0f, 1f, 0f)
    Face.D -> Vec3(0f, -1f, 0f)
    Face.F -> Vec3(0f, 0f, 1f)
    Face.B -> Vec3(0f, 0f, -1f)
    Face.R -> Vec3(1f, 0f, 0f)
    Face.L -> Vec3(-1f, 0f, 0f)
}

/**
 * Pure-Kotlin 3D projected Rubik's cube rendered with Jetpack Compose Canvas.
 * Supports touch orbit, animated layer rotation, and a glowing directional arrow overlay.
 */
@Composable
fun Cube3DCanvas(
    state: CubeState,
    modifier: Modifier = Modifier,
    activeMove: ParsedMove? = null,
    moveProgress: Float = 0f,
    showArrow: Boolean = true,
) {
    var yaw by remember { mutableFloatStateOf(-0.68f) }
    var pitch by remember { mutableFloatStateOf(0.52f) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    yaw = -0.68f
                    pitch = 0.52f
                })
            }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    yaw += dragAmount.x * 0.009f
                    pitch = (pitch + dragAmount.y * 0.009f).coerceIn(-1.25f, 1.25f)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val scale = min(w, h) * 0.23f
        val camDist = 7.4f
        val centerX = w / 2f
        val centerY = h / 2f

        fun toCamera(v: Vec3): Vec3 = rotateX(rotateY(v, yaw), pitch)
        fun project(v: Vec3): Offset {
            val z = camDist - v.z
            val f = (camDist / z) * scale
            return Offset(centerX + v.x * f, centerY - v.y * f)
        }

        val activeAngle = if (activeMove != null) {
            activeMove.quarterTurns * (PI.toFloat() / 2f) * moveProgress
        } else {
            0f
        }

        val quads = ArrayList<RenderQuad>(180)
        val pitchStep = 0.99f
        val half = 0.485f
        val darkBody = Color(0xFF0B1120)

        for (cubie in state.cubies) {
            val isMoving = activeMove != null && when (activeMove.axis) {
                Axis.X -> cubie.x == activeMove.layer
                Axis.Y -> cubie.y == activeMove.layer
                Axis.Z -> cubie.z == activeMove.layer
            }
            val cx = cubie.x * pitchStep
            val cy = cubie.y * pitchStep
            val cz = cubie.z * pitchStep

            for (face in Face.ORDERED) {
                val baseNormal = faceNormal(face)
                val worldNormal = if (isMoving) {
                    rotateAxis(baseNormal, activeMove!!.axis, activeAngle)
                } else {
                    baseNormal
                }
                val camNormal = toCamera(worldNormal)
                if (camNormal.z <= -0.05f) continue

                val bodyVerts = faceQuadVertices(face, cx, cy, cz, half, 0.0f).map { v ->
                    val wv = if (isMoving) rotateAxis(v, activeMove!!.axis, activeAngle) else v
                    toCamera(wv)
                }
                val bodyDepth = bodyVerts.sumOf { it.z.toDouble() }.toFloat() / 4f
                quads.add(RenderQuad(bodyVerts, darkBody, true, bodyDepth))

                val sticker = cubie.stickers[face]
                if (sticker != null) {
                    val shade = (0.76f + 0.24f * camNormal.z.coerceIn(0f, 1f))
                    val rawColor = Color(sticker.argb)
                    val litColor = Color(
                        red = (rawColor.red * shade).coerceIn(0f, 1f),
                        green = (rawColor.green * shade).coerceIn(0f, 1f),
                        blue = (rawColor.blue * shade).coerceIn(0f, 1f),
                        alpha = 1f,
                    )
                    val stickerVerts = faceQuadVertices(face, cx, cy, cz, half + 0.008f, 0.07f).map { v ->
                        val wv = if (isMoving) rotateAxis(v, activeMove!!.axis, activeAngle) else v
                        toCamera(wv)
                    }
                    quads.add(RenderQuad(stickerVerts, litColor, false, bodyDepth + 0.015f))
                }
            }
        }

        quads.sortBy { it.depth }
        val path = Path()
        for (q in quads) {
            path.reset()
            val p0 = project(q.pts[0])
            path.moveTo(p0.x, p0.y)
            for (i in 1 until 4) {
                val p = project(q.pts[i])
                path.lineTo(p.x, p.y)
            }
            path.close()
            drawPath(path, q.color)
            if (q.isBorder) {
                drawPath(path, Color(0xFF1E293B), style = Stroke(width = 1.2f))
            }
        }

        // Draw curved directional arrow around the turning layer
        if (showArrow && activeMove != null) {
            val radius = 1.72f
            val arcSteps = 18
            val sign = if (activeMove.quarterTurns >= 0) 1f else -1f
            val startAng = -0.65f * sign
            val sweep = 1.35f * sign
            val layerPos = activeMove.layer * 1.0f

            fun ringPoint(theta: Float): Vec3 = when (activeMove.axis) {
                Axis.X -> Vec3(layerPos, radius * cos(theta), radius * sin(theta))
                Axis.Y -> Vec3(radius * cos(theta), layerPos, radius * sin(theta))
                Axis.Z -> Vec3(radius * cos(theta), radius * sin(theta), layerPos)
            }

            val arrowPath = Path()
            for (i in 0..arcSteps) {
                val t = startAng + (sweep * i / arcSteps)
                val p = project(toCamera(ringPoint(t)))
                if (i == 0) arrowPath.moveTo(p.x, p.y) else arrowPath.lineTo(p.x, p.y)
            }
            drawPath(
                arrowPath,
                color = Color(0xFFF59E0B),
                style = Stroke(width = 8f, cap = StrokeCap.Round),
            )

            // Arrowhead at the end of the arc
            val tip = project(toCamera(ringPoint(startAng + sweep)))
            val prev = project(toCamera(ringPoint(startAng + sweep - 0.14f * sign)))
            val dx = tip.x - prev.x
            val dy = tip.y - prev.y
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            val ux = dx / len
            val uy = dy / len
            val px = -uy
            val py = ux
            val head = Path().apply {
                moveTo(tip.x + ux * 10f, tip.y + uy * 10f)
                lineTo(tip.x - ux * 14f + px * 11f, tip.y - uy * 14f + py * 11f)
                lineTo(tip.x - ux * 14f - px * 11f, tip.y - uy * 14f - py * 11f)
                close()
            }
            drawPath(head, Color(0xFFF59E0B))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0F172A, widthDp = 320, heightDp = 320)
@Composable
private fun Cube3DCanvasPreview() {
    RubikScanTheme {
        val state = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), "R U' F2 L D'")
        Cube3DCanvas(
            state = state,
            activeMove = CubeEngine.parseMove("R'"),
            moveProgress = 0.25f,
        )
    }
}
