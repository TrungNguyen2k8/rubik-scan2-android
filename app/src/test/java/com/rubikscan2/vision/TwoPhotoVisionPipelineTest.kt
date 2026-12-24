package com.rubikscan2.vision

import com.rubikscan2.core.CubeEngine
import com.rubikscan2.core.CubeState
import com.rubikscan2.core.CubeValidator
import com.rubikscan2.core.Face
import com.rubikscan2.core.StickerColor
import com.rubikscan2.core.ValidationResult
import com.rubikscan2.solver.KociembaSolverService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class TwoPhotoVisionPipelineTest {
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

    /** Renders a synthetic isometric 3-face image with illumination shading + specular glare spot. */
    private fun renderSyntheticCorner(
        state: CubeState,
        rig: HexRig,
        isPhoto2: Boolean,
        photo2Rot: Int,
        rng: Random,
    ): ArrayRgbImage {
        val w = 360
        val h = 360
        val pixels = IntArray(w * h) { 0xFF182032.toInt() }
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

        val shading = listOf(1.06, 0.88, 0.96)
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

                    // Subtle stickerless seam between pieces
                    val isSeam = localU < 0.04f || localU > 0.96f || localV < 0.04f || localV > 0.96f
                    if (isSeam) {
                        pixels[py * w + px] = 0xFF101522.toInt()
                        continue
                    }

                    val faceChar = facelets[faceOffset + cellRow * 3 + cellCol]
                    val stickerColor = colorForFace.getValue(Face.fromChar(faceChar))
                    val base = baseColors.getValue(stickerColor)

                    // Inject a bright specular glare hotspot inside one sticker edge
                    val isGlare = idx == 0 && cellRow == 1 && cellCol == 1 &&
                        abs(localU - 0.34f) < 0.07f && abs(localV - 0.34f) < 0.07f
                    pixels[py * w + px] = if (isGlare) {
                        0xFFFFFFFF.toInt()
                    } else {
                        shadeRgb(base, shading[idx], rng.nextInt(-3, 4))
                    }
                }
            }
        }
        return ArrayRgbImage(w, h, pixels)
    }

    @Test
    fun reconstructsAndSolvesAll3Photo2RotationsEndToEnd() = runTest {
        val solver = KociembaSolverService()
        solver.preload()
        val rig = HexRig.defaultForViewport(360f, 360f, 0.40f)
        val rng = Random(99)
        val faces = arrayOf("U", "D", "R", "L", "F", "B")
        val mods = arrayOf("", "'", "2")

        repeat(6) { idx ->
            val rot = idx % 3
            val scramble = (0 until 20).joinToString(" ") {
                faces[rng.nextInt(faces.size)] + mods[rng.nextInt(mods.size)]
            }
            val cube = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), scramble)
            val expected = CubeEngine.toFaceletString(cube)

            val img1 = renderSyntheticCorner(cube, rig, isPhoto2 = false, photo2Rot = 0, rng = rng)
            val img2 = renderSyntheticCorner(cube, rig, isPhoto2 = true, photo2Rot = rot, rng = rng)

            val p1 = CapturedCorner(
                topPatches = StickerSampler.sampleFace(img1, rig.rawQuad(RhombusSlot.TOP)),
                rightPatches = StickerSampler.sampleFace(img1, rig.rawQuad(RhombusSlot.RIGHT)),
                leftPatches = StickerSampler.sampleFace(img1, rig.rawQuad(RhombusSlot.LEFT)),
            )
            val p2 = CapturedCorner(
                topPatches = StickerSampler.sampleFace(img2, rig.rawQuad(RhombusSlot.TOP)),
                rightPatches = StickerSampler.sampleFace(img2, rig.rawQuad(RhombusSlot.RIGHT)),
                leftPatches = StickerSampler.sampleFace(img2, rig.rawQuad(RhombusSlot.LEFT)),
            )

            val recon = TwoPhotoReconstructor.reconstruct(p1, p2)
            assertTrue("Expected Valid for rot=$rot, got ${recon.validation}", recon.validation is ValidationResult.Valid)
            assertEquals("Exact 54-sticker mismatch for rot=$rot", expected, recon.faceletString)

            val sol = solver.solve(recon.faceletString, maxDepth = 21, minProbes = 200L).getOrThrow()
            assertTrue(sol.htm <= 21)
            assertTrue(CubeEngine.isSolved(CubeEngine.applyAlgorithm(cube, sol.moves)))
        }
    }

    @Test
    fun autoCaptureRejectsDuplicateCornerAndLocksAfterFlip() {
        val rig = HexRig.defaultForViewport(360f, 360f, 0.40f)
        val rng = Random(7)
        val cube = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), "R U R' F2 D' L")
        val img1 = renderSyntheticCorner(cube, rig, isPhoto2 = false, photo2Rot = 0, rng = rng)
        val img2 = renderSyntheticCorner(cube, rig, isPhoto2 = true, photo2Rot = 1, rng = rng)
        val blank = ArrayRgbImage(360, 360, IntArray(360 * 360) { 0xFF808080.toInt() })

        val analyzer = AutoCaptureAnalyzer(requiredStableFrames = 4, cooldownFrames = 2, minSharpness = 1.0f)

        // Blank wall must never lock
        repeat(8) {
            val ev = analyzer.processFrame(blank, rig)
            assertNull(ev.capturedPhoto1)
            assertFalse(ev.gateFlags.centersDistinct)
        }

        // Photo 1 steady frames must lock and capture
        var locked1: CapturedCorner? = null
        for (i in 0 until 6) {
            val ev = analyzer.processFrame(img1, rig)
            if (ev.capturedPhoto1 != null) {
                locked1 = ev.capturedPhoto1
                break
            }
        }
        assertNotNull("Photo 1 should auto-capture", locked1)
        assertEquals(CaptureStep.FLIP_COOLDOWN, analyzer.getStep())

        // Wait out cooldown while STILL holding Photo 1 -> Anti-Duplicate Flip Gate must block Photo 2!
        repeat(10) {
            val ev = analyzer.processFrame(img1, rig)
            assertNull("Anti-duplicate gate must block Photo 1 as Photo 2", ev.capturedPhoto2)
        }
        assertEquals(CaptureStep.PHOTO_2_DBL, analyzer.getStep())

        // Flip to Photo 2 -> locks cleanly and completes!
        var locked2: CapturedCorner? = null
        repeat(8) {
            val ev = analyzer.processFrame(img2, rig)
            if (ev.capturedPhoto2 != null) locked2 = ev.capturedPhoto2
        }
        assertNotNull("Photo 2 should auto-capture after flip", locked2)
        assertEquals(CaptureStep.COMPLETE, analyzer.getStep())

        val recon = TwoPhotoReconstructor.reconstruct(locked1!!, locked2!!)
        assertTrue(recon.validation is ValidationResult.Valid)
        assertEquals(CubeEngine.toFaceletString(cube), recon.faceletString)
    }

    @Test
    fun autoRepairFixesSingleLowConfidenceColorSwap() {
        val rig = HexRig.defaultForViewport(360f, 360f, 0.40f)
        val rng = Random(13)
        val cube = CubeEngine.createSolvedCube()
        val img1 = renderSyntheticCorner(cube, rig, isPhoto2 = false, photo2Rot = 0, rng = rng)
        val img2 = renderSyntheticCorner(cube, rig, isPhoto2 = true, photo2Rot = 0, rng = rng)

        // Swap two non-center stickers between R(right of photo1) and L(left of photo2) -> creates invalid edge parity/piece
        val p1Right = StickerSampler.sampleFace(img1, rig.rawQuad(RhombusSlot.RIGHT)).toMutableList()
        val p2Left = StickerSampler.sampleFace(img2, rig.rawQuad(RhombusSlot.LEFT)).toMutableList()
        val tmp = p1Right[1]
        p1Right[1] = p2Left[1]
        p2Left[1] = tmp

        val p1 = CapturedCorner(
            StickerSampler.sampleFace(img1, rig.rawQuad(RhombusSlot.TOP)),
            p1Right,
            StickerSampler.sampleFace(img1, rig.rawQuad(RhombusSlot.LEFT)),
        )
        val p2 = CapturedCorner(
            StickerSampler.sampleFace(img2, rig.rawQuad(RhombusSlot.TOP)),
            StickerSampler.sampleFace(img2, rig.rawQuad(RhombusSlot.RIGHT)),
            p2Left,
        )

        val recon = TwoPhotoReconstructor.reconstruct(p1, p2)
        assertTrue("Expected auto-repaired valid state, got ${recon.validation}", recon.validation is ValidationResult.Valid)
        assertEquals(2, recon.autoRepairedIndices.size)
        assertTrue(CubeValidator.validate(recon.faceletString) is ValidationResult.Valid)
    }
}
