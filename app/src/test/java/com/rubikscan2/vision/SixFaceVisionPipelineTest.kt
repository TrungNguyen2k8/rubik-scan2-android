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

class SixFaceVisionPipelineTest {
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

    private fun renderFlatFace(
        state: CubeState,
        face: Face,
        box: SquareBox,
        brightnessFactor: Double,
        rng: Random,
        includeGlare: Boolean = true,
        imgSize: Int = 300,
    ): ArrayRgbImage {
        val pixels = IntArray(imgSize * imgSize) { 0xFF1A2030.toInt() }
        val facelets = CubeEngine.toFaceletString(state)
        val colorForFace = Face.ORDERED.associateWith { StickerColor.forFace(it) }
        val faceOffset = Face.ORDERED.indexOf(face) * 9

        val x0 = box.left.toInt().coerceIn(0, imgSize - 1)
        val y0 = box.top.toInt().coerceIn(0, imgSize - 1)
        val x1 = (box.left + box.size).toInt().coerceIn(0, imgSize)
        val y1 = (box.top + box.size).toInt().coerceIn(0, imgSize)

        for (y in y0 until y1) {
            val v = (y - box.top) / box.size
            val row = (v * 3f).toInt().coerceIn(0, 2)
            val localV = v * 3f - row
            for (x in x0 until x1) {
                val u = (x - box.left) / box.size
                val col = (u * 3f).toInt().coerceIn(0, 2)
                val localU = u * 3f - col

                val isSeam = localU < 0.05f || localU > 0.95f || localV < 0.05f || localV > 0.95f
                if (isSeam) {
                    pixels[y * imgSize + x] = 0xFF0E121C.toInt()
                    continue
                }

                val faceChar = facelets[faceOffset + row * 3 + col]
                val stickerColor = colorForFace.getValue(Face.fromChar(faceChar))
                val base = baseColors.getValue(stickerColor)

                // Inject a localized specular glare spot covering ~1-3 samples of the 5x5 central patch
                // and a small dark shadow edge inside the sampling area to verify trimming.
                val isGlare = includeGlare && row == 1 && col == 1 &&
                    abs(localU - 0.30f) < 0.06f && abs(localV - 0.30f) < 0.06f
                val isShadow = includeGlare && row == 0 && col == 2 &&
                    abs(localU - 0.70f) < 0.05f && abs(localV - 0.70f) < 0.05f
                pixels[y * imgSize + x] = when {
                    isGlare -> 0xFFFFFFFF.toInt()
                    isShadow -> 0xFF101010.toInt()
                    else -> shadeRgb(base, brightnessFactor, rng.nextInt(-3, 4))
                }
            }
        }
        return ArrayRgbImage(imgSize, imgSize, pixels)
    }

    private fun lumOf(rgb: Int): Int {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    @Test
    fun yuvSamplerImageRotationsAndTightBufferBoundsSafety() {
        // 4x4 grayscale luma gradient (U=V=128 neutral) with distinct corners:
        // TL(0,0)=20, TR(3,0)=100, BL(0,3)=180, BR(3,3)=250
        val w = 4
        val h = 4
        val y = ByteArray(w * h)
        y[0 * w + 0] = 20.toByte()
        y[0 * w + 3] = 100.toByte()
        y[3 * w + 0] = 180.toByte()
        y[3 * w + 3] = 250.toByte()
        val u = ByteArray(4) { 128.toByte() }
        val v = ByteArray(4) { 128.toByte() }

        fun make(rot: Int) = YuvSamplerImage(
            rawWidth = w,
            rawHeight = h,
            yBytes = y,
            yRowStride = w,
            uBytes = u,
            uRowStride = 2,
            uPixelStride = 1,
            vBytes = v,
            vRowStride = 2,
            vPixelStride = 1,
            rotationDegrees = rot,
        )

        val img0 = make(0)
        assertEquals(4, img0.width)
        assertEquals(4, img0.height)
        assertEquals(20, lumOf(img0.getPixelRgb(0, 0)))
        assertEquals(100, lumOf(img0.getPixelRgb(3, 0)))
        assertEquals(180, lumOf(img0.getPixelRgb(0, 3)))
        assertEquals(250, lumOf(img0.getPixelRgb(3, 3)))

        // 90° CW: raw BL -> TL, raw TL -> TR, raw BR -> BL, raw TR -> BR
        val img90 = make(90)
        assertEquals(4, img90.width)
        assertEquals(4, img90.height)
        assertEquals(180, lumOf(img90.getPixelRgb(0, 0)))
        assertEquals(20, lumOf(img90.getPixelRgb(3, 0)))
        assertEquals(250, lumOf(img90.getPixelRgb(0, 3)))
        assertEquals(100, lumOf(img90.getPixelRgb(3, 3)))

        // 180°: raw BR -> TL, raw BL -> TR, raw TR -> BL, raw TL -> BR
        val img180 = make(180)
        assertEquals(250, lumOf(img180.getPixelRgb(0, 0)))
        assertEquals(180, lumOf(img180.getPixelRgb(3, 0)))
        assertEquals(100, lumOf(img180.getPixelRgb(0, 3)))
        assertEquals(20, lumOf(img180.getPixelRgb(3, 3)))

        // 270° CW (90° CCW): raw TR -> TL, raw BR -> TR, raw TL -> BL, raw BL -> BR
        val img270 = make(270)
        assertEquals(100, lumOf(img270.getPixelRgb(0, 0)))
        assertEquals(250, lumOf(img270.getPixelRgb(3, 0)))
        assertEquals(20, lumOf(img270.getPixelRgb(0, 3)))
        assertEquals(180, lumOf(img270.getPixelRgb(3, 3)))

        // Negative rotation normalization (-90° == 270°)
        val imgNeg90 = make(-90)
        assertEquals(100, lumOf(imgNeg90.getPixelRgb(0, 0)))
        assertEquals(180, lumOf(imgNeg90.getPixelRgb(3, 3)))

        // Tight / truncated buffers with inflated rowStride and out-of-range coordinates must never throw
        val tight = YuvSamplerImage(
            rawWidth = 8,
            rawHeight = 6,
            yBytes = ByteArray(10) { 120.toByte() },
            yRowStride = 16,
            uBytes = ByteArray(2) { 128.toByte() },
            uRowStride = 8,
            uPixelStride = 2,
            vBytes = ByteArray(0),
            vRowStride = 8,
            vPixelStride = 2,
            rotationDegrees = 90,
        )
        assertEquals(0xFF, (tight.getPixelRgb(999, 999) ushr 24) and 0xFF)
        assertEquals(0xFF, (tight.getPixelRgb(-50, -10) ushr 24) and 0xFF)
        assertEquals(0xFF, (tight.getPixelRgb(0, 0) ushr 24) and 0xFF)
    }

    @Test
    fun boxFromViewSquareExactRoundtripMatchesCoordinateMapper() {
        val cases = listOf(
            // Portrait phone preview with 4:3 rotated image (cropped horizontally)
            arrayOf(1080f, 2400f, 480f, 640f, 0.64f),
            // Landscape preview with tall image (cropped vertically)
            arrayOf(1920f, 1080f, 1280f, 960f, 0.58f),
            // Matching aspect ratio
            arrayOf(720f, 1280f, 360f, 640f, 0.64f),
        )
        for ((viewW, viewH, imgW, imgH, frac) in cases) {
            val box = SquareGridSampler.boxFromViewSquare(viewW, viewH, imgW, imgH, frac)
            val expectedViewSide = minOf(viewW, viewH) * frac
            val expectedViewLeft = (viewW - expectedViewSide) / 2f
            val expectedViewTop = (viewH - expectedViewSide) / 2f

            val mappedTl = CoordinateMapper.imageToView(Point2D(box.left, box.top), imgW, imgH, viewW, viewH)
            val mappedBr = CoordinateMapper.imageToView(
                Point2D(box.left + box.size, box.top + box.size),
                imgW,
                imgH,
                viewW,
                viewH,
            )

            assertEquals(expectedViewLeft, mappedTl.x, 0.5f)
            assertEquals(expectedViewTop, mappedTl.y, 0.5f)
            assertEquals(expectedViewLeft + expectedViewSide, mappedBr.x, 0.5f)
            assertEquals(expectedViewTop + expectedViewSide, mappedBr.y, 0.5f)
        }
    }

    @Test
    fun rotateFaceCharsCw90RotatesCorrectlyAndFourTimesReturnsIdentity() {
        // Build 54-char string where face F (indices 18..26) holds unique chars "ABCDEFGHI"
        val base = buildString {
            repeat(18) { append('U') }
            append("ABCDEFGHI")
            repeat(27) { append('D') }
        }
        // CW 90° of:
        // A B C      G D A
        // D E F  ->  H E B
        // G H I      I F C
        val rot90 = SquareGridSampler.rotateFaceCharsCw90(base, Face.F)
        assertEquals("GDAHEBIFC", rot90.substring(18, 27))
        // Untouched faces remain identical
        assertEquals(base.substring(0, 18), rot90.substring(0, 18))
        assertEquals(base.substring(27, 54), rot90.substring(27, 54))

        val rot180 = SquareGridSampler.rotateFaceCharsCw90(rot90, Face.F)
        assertEquals("IHGFEDCBA", rot180.substring(18, 27))

        val rot270 = SquareGridSampler.rotateFaceCharsCw90(rot180, Face.F)
        assertEquals("CFIBEHADG", rot270.substring(18, 27))

        val rot360 = SquareGridSampler.rotateFaceCharsCw90(rot270, Face.F)
        assertEquals(base, rot360)
    }

    private fun injectCellOutlier(
        source: ArrayRgbImage,
        box: SquareBox,
        row: Int,
        col: Int,
        outlierRgb: Int,
    ): ArrayRgbImage {
        val pixels = IntArray(source.width * source.height)
        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                pixels[y * source.width + x] = source.getPixelRgb(x, y)
            }
        }
        val cellSize = box.size / 3f
        val x0 = (box.left + col * cellSize + cellSize * 0.10f).toInt().coerceIn(0, source.width - 1)
        val x1 = (box.left + (col + 1) * cellSize - cellSize * 0.10f).toInt().coerceIn(0, source.width)
        val y0 = (box.top + row * cellSize + cellSize * 0.10f).toInt().coerceIn(0, source.height - 1)
        val y1 = (box.top + (row + 1) * cellSize - cellSize * 0.10f).toInt().coerceIn(0, source.height)
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                pixels[y * source.width + x] = outlierRgb
            }
        }
        return ArrayRgbImage(source.width, source.height, pixels)
    }

    @Test
    fun fullSixFaceManualCaptureWithMedianFusionReconstructsAndSolvesEndToEnd() = runTest {
        val solver = KociembaSolverService()
        solver.preload()
        val box = SquareBox(60f, 60f, 180f)
        val rng = Random(42)
        val scramble = "R U R' U' F2 D L' B2 U R2 D' F L U2"
        val cube = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), scramble)
        val expected = CubeEngine.toFaceletString(cube)

        // Distinct per-face brightness shifts simulating uneven indoor lighting
        val brightnessByFace = mapOf(
            Face.F to 1.04,
            Face.R to 0.88,
            Face.B to 0.96,
            Face.L to 1.08,
            Face.U to 0.84,
            Face.D to 0.94,
        )

        val analyzer = SixFaceCaptureAnalyzer(
            fusionWindowSize = 5,
            minCenterDistinctDeltaE = 18.0,
            bufferResetDeltaE = 12.0,
        )

        var lastEval: SixFaceFrameEvaluation? = null
        for ((faceIndex, face) in SixFaceCaptureAnalyzer.SCAN_ORDER.withIndex()) {
            assertEquals(face, analyzer.currentGuide().face)
            val cleanImg = renderFlatFace(cube, face, box, brightnessByFace.getValue(face), rng, includeGlare = true)
            // Single-sticker full-cell glare outlier: keeps mean ΔE across 9 stickers < bufferResetDeltaE (12.0)
            // while severely corrupting that one patch so only rolling median fusion restores it.
            val outlierRgb = if (face == Face.U) 0xFF121212.toInt() else 0xFFFFFFFF.toInt()
            val outlierImg = injectCellOutlier(cleanImg, box, row = 0, col = 0, outlierRgb = outlierRgb)

            if (faceIndex == 0) {
                // Verify processFrame NEVER auto-captures even after 15 steady frames.
                repeat(15) {
                    val ev = analyzer.processFrame(cleanImg, box)
                    assertNull("processFrame must never auto-capture", ev.justCapturedFace)
                    assertTrue(ev.capturedFaces.isEmpty())
                }
            }

            // Feed 5-frame window with 1 outlier frame inside the window.
            val windowFrames = listOf(cleanImg, cleanImg, outlierImg, cleanImg, cleanImg)
            for (frame in windowFrames) {
                val ev = analyzer.processFrame(frame, box)
                assertNull("processFrame must never auto-capture for face $face", ev.justCapturedFace)
                assertFalse(ev.statusMessageVi.contains("tự động", ignoreCase = true))
            }

            val capturedEval = analyzer.triggerManualCapture()
            assertNotNull("Expected manual capture to succeed for face $face", capturedEval)
            assertEquals(face, capturedEval!!.justCapturedFace)
            assertNull("Immediate double-tap must return null", analyzer.triggerManualCapture())
            lastEval = capturedEval
        }

        assertNotNull(lastEval)
        assertTrue(lastEval!!.isComplete)
        assertEquals(6, lastEval!!.capturedFaces.size)

        val recon = SixFaceReconstructor.reconstruct(lastEval!!.capturedFaces)
        assertTrue("Expected Valid reconstruction, got ${recon.validation}", recon.validation is ValidationResult.Valid)
        assertEquals(expected, recon.faceletString)
        assertEquals(0, recon.matchedRotation)

        val sol = solver.solve(recon.faceletString, maxDepth = 21, minProbes = 200L).getOrThrow()
        assertTrue(sol.htm <= 21)
        assertTrue(CubeEngine.isSolved(CubeEngine.applyAlgorithm(cube, sol.moves)))
    }

    @Test
    fun duplicateCenterWarningIsNonBlockingAndRetakeStepBackWork() {
        val box = SquareBox(60f, 60f, 180f)
        val rng = Random(11)
        val cube = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), "F R U' L2 D B'")
        val analyzer = SixFaceCaptureAnalyzer(
            fusionWindowSize = 5,
            minCenterDistinctDeltaE = 18.0,
            bufferResetDeltaE = 12.0,
        )

        val imgF = renderFlatFace(cube, Face.F, box, 1.0, rng)
        val imgR = renderFlatFace(cube, Face.R, box, 1.0, rng)
        val imgB = renderFlatFace(cube, Face.B, box, 1.0, rng)

        // Capture F manually
        val beforeF = analyzer.processFrame(imgF, box)
        assertNull(beforeF.justCapturedFace)
        assertFalse(beforeF.isDuplicateCenterWarning)
        val evF = analyzer.triggerManualCapture()
        assertNotNull("Face F should capture", evF)
        assertEquals(Face.F, evF!!.justCapturedFace)
        assertEquals(Face.R, analyzer.currentGuide().face)

        // Feeding F again raises non-blocking duplicate warning and never auto-captures
        val dupEval = analyzer.processFrame(imgF, box)
        assertTrue("Expected duplicate center warning", dupEval.isDuplicateCenterWarning)
        assertNull("processFrame must never auto-capture", dupEval.justCapturedFace)
        assertFalse(dupEval.statusMessageVi.contains("tự động", ignoreCase = true))

        // Duplicate warning does NOT block manual capture if user insists
        val forcedR = analyzer.triggerManualCapture()
        assertNotNull("Manual capture must remain allowed despite duplicate warning", forcedR)
        assertEquals(Face.R, forcedR!!.justCapturedFace)
        assertEquals(Face.B, analyzer.currentGuide().face)

        // Capture B
        val beforeB = analyzer.processFrame(imgB, box)
        assertFalse(beforeB.isDuplicateCenterWarning)
        assertEquals(Face.B, analyzer.triggerManualCapture()?.justCapturedFace)
        assertEquals(Face.L, analyzer.currentGuide().face)

        // retakeFace(R) rewinds target to R while keeping F and B captured
        analyzer.retakeFace(Face.R)
        assertEquals(Face.R, analyzer.currentGuide().face)
        val afterRetake = analyzer.processFrame(imgR, box)
        assertTrue(afterRetake.capturedFaces.containsKey(Face.F))
        assertTrue(afterRetake.capturedFaces.containsKey(Face.B))
        assertFalse(afterRetake.capturedFaces.containsKey(Face.R))
        assertFalse(afterRetake.isDuplicateCenterWarning)

        // Re-capture R -> currentGuide jumps straight to L (next uncaptured)
        assertEquals(Face.R, analyzer.triggerManualCapture()?.justCapturedFace)
        assertEquals(Face.L, analyzer.currentGuide().face)

        // stepBack removes the last captured face (B), leaving F and R
        analyzer.stepBack()
        assertEquals(Face.B, analyzer.currentGuide().face)
        val afterStepBack = analyzer.processFrame(imgB, box)
        assertTrue(afterStepBack.capturedFaces.containsKey(Face.F))
        assertTrue(afterStepBack.capturedFaces.containsKey(Face.R))
        assertFalse(afterStepBack.capturedFaces.containsKey(Face.B))

        // reset clears all captured faces and latestSample
        analyzer.reset()
        assertEquals(Face.F, analyzer.currentGuide().face)
        assertNull("reset must clear latestSample so immediate capture returns null", analyzer.triggerManualCapture())
    }

    @Test
    fun sceneChangeResetsRollingBufferBeforeMedianFusion() {
        val box = SquareBox(60f, 60f, 180f)
        val rng = Random(99)
        val cube = CubeEngine.createSolvedCube()
        val analyzer = SixFaceCaptureAnalyzer(
            fusionWindowSize = 5,
            minCenterDistinctDeltaE = 18.0,
            bufferResetDeltaE = 12.0,
        )

        val imgF = renderFlatFace(cube, Face.F, box, 1.0, rng, includeGlare = false)
        val imgR = renderFlatFace(cube, Face.R, box, 1.0, rng, includeGlare = false)
        val refF = SquareGridSampler.sample3x3(imgF, box)
        val refR = SquareGridSampler.sample3x3(imgR, box)

        // Fill rolling buffer with 4 frames of F
        repeat(4) {
            analyzer.processFrame(imgF, box)
        }
        // Switch abruptly to R and capture immediately
        analyzer.processFrame(imgR, box)
        val captured = analyzer.triggerManualCapture()
        assertNotNull(captured)
        val storedPatches = captured!!.capturedFaces.getValue(Face.F)
        val distToR = ColorSpace.deltaE2000(storedPatches[4].lab, refR[4].lab)
        val distToF = ColorSpace.deltaE2000(storedPatches[4].lab, refF[4].lab)
        assertTrue("Expected buffer reset to preserve R (distToR=$distToR)", distToR < 5.0)
        assertTrue("Expected captured median NOT polluted by F (distToF=$distToF)", distToF > 18.0)
    }

    @Test
    fun singleFaceRotationRescueRecoversDUBAt90And180And270() {
        val box = SquareBox(60f, 60f, 180f)
        val rng = Random(29)
        val cube = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), "R U' F2 D L B2 R' D2")
        val expected = CubeEngine.toFaceletString(cube)

        val baseCaptured: Map<Face, List<SampledPatch>> = Face.ORDERED.associateWith { face ->
            val img = renderFlatFace(cube, face, box, 0.98, rng, includeGlare = false)
            SquareGridSampler.sample3x3(img, box)
        }

        val testCases = listOf(
            Face.D to 1,
            Face.D to 2,
            Face.D to 3,
            Face.U to 1,
            Face.U to 2,
            Face.B to 1,
            Face.B to 2,
        )

        for ((face, cwSteps) in testCases) {
            var corruptedPatches = baseCaptured.getValue(face)
            repeat(cwSteps) {
                corruptedPatches = SquareGridSampler.rotateFaceCw90(corruptedPatches)
            }
            val corrupted = baseCaptured.toMutableMap().apply { put(face, corruptedPatches) }

            val recon = SixFaceReconstructor.reconstruct(corrupted)
            assertTrue(
                "Expected rotation rescue Valid for face=$face cwSteps=$cwSteps, got ${recon.validation}",
                recon.validation is ValidationResult.Valid,
            )
            assertEquals("Exact state mismatch for face=$face cwSteps=$cwSteps", expected, recon.faceletString)
            assertTrue("Expected matchedRotation > 0 for rescued face=$face", recon.matchedRotation in 1..3)
        }
    }

    @Test
    fun twoSwapAutoRepairFixesLowConfidenceSwappedStickerPair() {
        val box = SquareBox(60f, 60f, 180f)
        val rng = Random(53)
        val cube = CubeEngine.createSolvedCube()
        val captured: MutableMap<Face, List<SampledPatch>> = Face.ORDERED.associateWith { face ->
            val img = renderFlatFace(cube, face, box, 1.0, rng, includeGlare = false)
            SquareGridSampler.sample3x3(img, box)
        }.toMutableMap()

        // Swap two non-center edge stickers between R[1] and L[1] to create an invalid piece/parity state
        val rFace = captured.getValue(Face.R).toMutableList()
        val lFace = captured.getValue(Face.L).toMutableList()
        val tmp = rFace[1]
        rFace[1] = lFace[1]
        lFace[1] = tmp
        captured[Face.R] = rFace
        captured[Face.L] = lFace

        val recon = SixFaceReconstructor.reconstruct(captured)
        assertTrue("Expected auto-repaired Valid state, got ${recon.validation}", recon.validation is ValidationResult.Valid)
        assertEquals(2, recon.autoRepairedIndices.size)
        assertTrue(CubeValidator.validate(recon.faceletString) is ValidationResult.Valid)
    }

    @Test
    fun twoSwapAutoRepairSortsBadIndicesByConfidenceOnEdgeFlip() {
        val box = SquareBox(60f, 60f, 180f)
        val rng = Random(71)
        val cube = CubeEngine.createSolvedCube()
        val captured: MutableMap<Face, List<SampledPatch>> = Face.ORDERED.associateWith { face ->
            val img = renderFlatFace(cube, face, box, 1.0, rng, includeGlare = false)
            SquareGridSampler.sample3x3(img, box)
        }.toMutableMap()

        // Flip BR edge (facelet 48 = B[3], facelet 14 = R[5]) — sits at the very end of EDGE_FACELETS (past index 16).
        // Slightly nudge both patches toward each other so they have the lowest confidence margin among all 24 edge stickers.
        val bFace = captured.getValue(Face.B).toMutableList()
        val rFace = captured.getValue(Face.R).toMutableList()
        fun blendRgb(a: Int, b: Int, t: Double): Int {
            val ar = (a shr 16) and 0xFF
            val ag = (a shr 8) and 0xFF
            val ab = a and 0xFF
            val br = (b shr 16) and 0xFF
            val bg = (b shr 8) and 0xFF
            val bb = b and 0xFF
            val rr = (ar * (1 - t) + br * t).toInt().coerceIn(0, 255)
            val rg = (ag * (1 - t) + bg * t).toInt().coerceIn(0, 255)
            val rb = (ab * (1 - t) + bb * t).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (rr shl 16) or (rg shl 8) or rb
        }
        val origB3 = bFace[3].rgb
        val origR5 = rFace[5].rgb
        val swappedB3Rgb = blendRgb(origR5, origB3, 0.30)
        val swappedR5Rgb = blendRgb(origB3, origR5, 0.30)
        bFace[3] = SampledPatch(swappedB3Rgb, ColorSpace.rgbToLab(swappedB3Rgb), 1.0f)
        rFace[5] = SampledPatch(swappedR5Rgb, ColorSpace.rgbToLab(swappedR5Rgb), 1.0f)
        captured[Face.B] = bFace
        captured[Face.R] = rFace

        val recon = SixFaceReconstructor.reconstruct(captured)
        assertTrue(
            "Expected auto-repaired Valid state for BR edge flip, got ${recon.validation}",
            recon.validation is ValidationResult.Valid,
        )
        assertEquals(setOf(48, 14), recon.autoRepairedIndices)
        assertEquals(CubeEngine.toFaceletString(cube), recon.faceletString)
    }
}
