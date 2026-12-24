package com.rubikscan2.vision

import com.rubikscan2.core.CubeEngine
import com.rubikscan2.core.CubeState
import com.rubikscan2.core.Face
import com.rubikscan2.core.StickerColor
import com.rubikscan2.core.ValidationResult
import com.rubikscan2.solver.KociembaSolverService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class AutoPoseTrackerTest {
    private val baseColors: Map<StickerColor, Triple<Int, Int, Int>> = mapOf(
        StickerColor.W to Triple(244, 245, 247),
        StickerColor.Y to Triple(246, 204, 24),
        StickerColor.G to Triple(26, 162, 74),
        StickerColor.B to Triple(36, 102, 232),
        StickerColor.R to Triple(216, 36, 36),
        StickerColor.O to Triple(244, 118, 22),
    )

    private fun shadeRgb(rgb: Triple<Int, Int, Int>, factor: Double, noise: Int): Int {
        val r = (rgb.first * factor + noise).toInt().coerceIn(0, 255)
        val g = (rgb.second * factor + noise).toInt().coerceIn(0, 255)
        val b = (rgb.third * factor + noise).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun renderFreePose(
        state: CubeState,
        w: Int,
        h: Int,
        pose: CubePose,
        isPhoto2: Boolean,
        photo2Rot: Int,
        rng: Random,
        bgColor: Int = 0xFF28303D.toInt(),
    ): ArrayRgbImage {
        val pixels = IntArray(w * h) { bgColor }
        val rig = HexRig.fromPose(pose)
        val facelets = CubeEngine.toFaceletString(state)
        val colorForFace = Face.ORDERED.associateWith { StickerColor.forFace(it) }

        val entries: List<Pair<Face, FaceQuad>> = if (!isPhoto2) {
            listOf(
                Face.U to rig.photo1FaceQuad(Face.U),
                Face.R to rig.photo1FaceQuad(Face.R),
                Face.F to rig.photo1FaceQuad(Face.F),
            )
        } else {
            listOf(
                Face.D to rig.photo2FaceQuad(Face.D, photo2Rot),
                Face.B to rig.photo2FaceQuad(Face.B, photo2Rot),
                Face.L to rig.photo2FaceQuad(Face.L, photo2Rot),
            )
        }

        val shading = listOf(1.06, 0.87, 0.96)
        entries.forEachIndexed { idx, (face, quad) ->
            val hom = Homography3x3.fromUnitSquare(quad)
            val faceOffset = Face.ORDERED.indexOf(face) * 9
            val steps = 220
            for (sv in 0..steps) {
                val v = sv.toFloat() / steps
                for (su in 0..steps) {
                    val u = su.toFloat() / steps
                    val p = hom.project(u, v)
                    val px = p.x.toInt()
                    val py = p.y.toInt()
                    if (px !in 0 until w || py !in 0 until h) continue

                    val cellRow = (v * 3f).toInt().coerceIn(0, 2)
                    val cellCol = (u * 3f).toInt().coerceIn(0, 2)
                    val localU = u * 3f - cellCol
                    val localV = v * 3f - cellRow
                    if (localU < 0.045f || localU > 0.955f || localV < 0.045f || localV > 0.955f) {
                        pixels[py * w + px] = 0xFF101522.toInt()
                        continue
                    }

                    val faceChar = facelets[faceOffset + cellRow * 3 + cellCol]
                    val stickerColor = colorForFace.getValue(Face.fromChar(faceChar))
                    pixels[py * w + px] = shadeRgb(baseColors.getValue(stickerColor), shading[idx], rng.nextInt(-3, 4))
                }
            }
        }
        return ArrayRgbImage(w, h, pixels)
    }

    @Test
    fun coordinateMapperRoundtripsFillCenter() {
        val pt = Point2D(180f, 320f)
        val viewPt = CoordinateMapper.imageToView(pt, 480f, 640f, 1080f, 2400f)
        val back = CoordinateMapper.viewToImage(viewPt, 480f, 640f, 1080f, 2400f)
        assertEquals(pt.x, back.x, 0.01f)
        assertEquals(pt.y, back.y, 0.01f)
    }

    @Test
    fun trackerRejectsBlankAndUniformWall() {
        val tracker = AutoPoseTracker()
        val blank = ArrayRgbImage(360, 480, IntArray(360 * 480) { 0xFF77808C.toInt() })
        assertNull(tracker.detect(blank))
    }

    @Test
    fun freePoseDetectionReconstructsAndSolvesEndToEndWithoutFixedReticle() = runTest {
        val solver = KociembaSolverService()
        solver.preload()
        val rng = Random(2026)

        val testPoses = listOf(
            Triple(CubePose(cx = 165f, cy = 205f, radius = 112f, angleDeg = -14f), CubePose(cx = 202f, cy = 265f, radius = 128f, angleDeg = 12f), 0),
            Triple(CubePose(cx = 195f, cy = 280f, radius = 120f, angleDeg = 16f), CubePose(cx = 168f, cy = 210f, radius = 115f, angleDeg = -12f), 1),
        )

        val scrambles = listOf(
            "R U R' U' F2 D L' B2 R'",
            "D2 L' F U2 R B' D R2 U",
        )

        testPoses.forEachIndexed { i, (pose1, pose2, rot) ->
            val cube = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), scrambles[i])
            val expected = CubeEngine.toFaceletString(cube)

            val img1 = renderFreePose(cube, 360, 480, pose1, isPhoto2 = false, photo2Rot = 0, rng = rng)
            val img2 = renderFreePose(cube, 360, 480, pose2, isPhoto2 = true, photo2Rot = rot, rng = rng)

            val tracker = AutoPoseTracker()
            val analyzer = AutoCaptureAnalyzer(requiredStableFrames = 4, cooldownFrames = 2, minSharpness = 1.0f)

            var cap1: CapturedCorner? = null
            var detected1: DetectedPose? = null
            var lastEv1: FrameEvaluation? = null
            repeat(8) {
                if (cap1 == null) {
                    val det = tracker.detect(img1)
                    detected1 = det
                    val ev = analyzer.processDynamicFrame(img1, det)
                    lastEv1 = ev
                    if (ev.capturedPhoto1 != null) cap1 = ev.capturedPhoto1
                }
            }
            assertNotNull("Case $i: failed to detect Photo 1", detected1)
            assertNotNull(
                "Case $i: failed to auto-capture Photo 1 | last=${lastEv1?.statusMessageVi} flags=${lastEv1?.gateFlags} " +
                    "det=${detected1?.pose} conf=${detected1?.confidence}",
                cap1,
            )
            val err1 = hypot(detected1!!.pose.cx - pose1.cx, detected1!!.pose.cy - pose1.cy)
            val gtScore = tracker.scorePose(img1, pose1)
            assertTrue(
                "Case $i: Photo 1 center error too large: $err1 vs r=${pose1.radius} | det=${detected1!!.pose}(${detected1!!.confidence}) gt=$pose1($gtScore)",
                err1 < pose1.radius * 0.14f,
            )
            assertTrue("Case $i: Photo 1 angle error too large: ${abs(detected1!!.pose.angleDeg - pose1.angleDeg)}", abs(detected1!!.pose.angleDeg - pose1.angleDeg) < 8f)

            // Cooldown + flip to Photo 2 (reset tracker to simulate quick flip)
            tracker.reset()
            repeat(3) { analyzer.processDynamicFrame(img1, null) }

            var cap2: CapturedCorner? = null
            var detected2: DetectedPose? = null
            repeat(6) {
                if (cap2 == null) {
                    val det = tracker.detect(img2)
                    detected2 = det
                    val ev = analyzer.processDynamicFrame(img2, det)
                    if (ev.capturedPhoto2 != null) cap2 = ev.capturedPhoto2
                }
            }
            assertNotNull("Case $i: failed to detect Photo 2", detected2)
            assertNotNull("Case $i: failed to auto-capture Photo 2", cap2)

            val recon = TwoPhotoReconstructor.reconstruct(cap1!!, cap2!!)
            assertTrue("Case $i: invalid reconstruction ${recon.validation}", recon.validation is ValidationResult.Valid)
            assertEquals("Case $i: 54-sticker mismatch", expected, recon.faceletString)

            val sol = solver.solve(recon.faceletString, maxDepth = 21, minProbes = 200L).getOrThrow()
            assertTrue(CubeEngine.isSolved(CubeEngine.applyAlgorithm(cube, sol.moves)))
        }
    }

    @Test
    fun tapToLockFindsOffCenterCubeWithDistractor() {
        val rng = Random(5)
        val cube = CubeEngine.createSolvedCube()
        val pose = CubePose(cx = 150f, cy = 320f, radius = 98f, angleDeg = 10f)
        val img = renderFreePose(cube, 360, 480, pose, isPhoto2 = false, photo2Rot = 0, rng = rng)

        val tracker = AutoPoseTracker()
        val det = tracker.detect(img, tapHint = Point2D(152f, 318f))
        assertNotNull("Tap-to-Lock must detect cube", det)
        val dist = hypot(det!!.pose.cx - pose.cx, det.pose.cy - pose.cy)
        assertTrue("Expected tight lock around tapHint, dist=$dist", dist < pose.radius * 0.16f)
    }
}
