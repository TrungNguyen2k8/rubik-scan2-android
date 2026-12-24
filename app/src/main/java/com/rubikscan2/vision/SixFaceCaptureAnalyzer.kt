package com.rubikscan2.vision

import com.rubikscan2.core.Face

data class FaceGuideSpec(
    val face: Face,
    val stepNumber: Int,
    val titleVi: String,
    val turnHintVi: String,
    val topEdgeRef: Face,
    val bottomEdgeRef: Face,
    val leftEdgeRef: Face,
    val rightEdgeRef: Face,
)

data class SixFaceFrameEvaluation(
    val currentFace: Face,
    val guide: FaceGuideSpec,
    val capturedFaces: Map<Face, List<SampledPatch>>,
    val lockProgress: Float,
    val statusMessageVi: String,
    val livePreviewColors: List<Int>,
    val isComplete: Boolean,
    val justCapturedFace: Face?,
)

/**
 * Sequential 6-face flat guided capture state machine (F -> R -> B -> L -> U -> D).
 * Features:
 * - Anti-duplicate center guard (rejects holding an already-captured face)
 * - 3-signal quality lock (median intra-patch variance, sharpness, frame stability)
 * - Temporal median fusion across stable frames
 * - Per-face retake and step-back controls
 */
class SixFaceCaptureAnalyzer(
    private val requiredStableFrames: Int = 5,
    private val cooldownFrames: Int = 6,
    private val maxMedianVariance: Float = 18.0f,
    private val minSharpness: Float = 2.2f,
    private val maxFrameDeltaE: Double = 4.8,
    private val minCenterDistinctDeltaE: Double = 18.0,
) {
    private val capturedFaces = LinkedHashMap<Face, List<SampledPatch>>(6)
    private var stableCount = 0
    private var cooldownRemaining = 0
    private val recentFrames = ArrayDeque<List<SampledPatch>>(5)
    private var previousFrame: List<SampledPatch>? = null
    private var latestSample: List<SampledPatch>? = null

    var autoCaptureEnabled: Boolean = true

    fun processFrame(image: RgbImage, box: SquareBox): SixFaceFrameEvaluation {
        val sample = SquareGridSampler.sample3x3(image, box)
        val sharpness = SquareGridSampler.estimateSharpness(image, box)
        latestSample = sample
        val previewColors = sample.map { it.rgb }

        if (isComplete()) {
            val doneFace = SCAN_ORDER.last()
            return SixFaceFrameEvaluation(
                currentFace = doneFace,
                guide = GUIDE_MAP.getValue(doneFace),
                capturedFaces = capturedFaces.toMap(),
                lockProgress = 1f,
                statusMessageVi = "Đã quét đủ 6 mặt! Đang tái tạo khối Rubik...",
                livePreviewColors = previewColors,
                isComplete = true,
                justCapturedFace = null,
            )
        }

        val current = currentFace()
        val guide = GUIDE_MAP.getValue(current)

        if (cooldownRemaining > 0) {
            cooldownRemaining--
            return SixFaceFrameEvaluation(
                currentFace = current,
                guide = guide,
                capturedFaces = capturedFaces.toMap(),
                lockProgress = 0f,
                statusMessageVi = guide.turnHintVi,
                livePreviewColors = previewColors,
                isComplete = false,
                justCapturedFace = null,
            )
        }

        // Anti-duplicate center guard: current center must differ from all previously captured centers
        val centerLab = sample[4].lab
        val centerDistinct = capturedFaces.values.all { prevPatches ->
            ColorSpace.deltaE2000(centerLab, prevPatches[4].lab) >= minCenterDistinctDeltaE
        }

        // Median intra-patch variance gate
        val sortedVars = sample.map { it.intraVariance }.sorted()
        val medianVar = sortedVars[sortedVars.size / 2]
        val alignedLowVar = medianVar <= maxMedianVariance

        // Sharpness gate
        val sharpEnough = sharpness >= minSharpness

        // Temporal stability gate
        val prev = previousFrame
        val stableNow = if (prev != null && prev.size == 9) {
            val avgDe = (0 until 9).sumOf { ColorSpace.deltaE2000(sample[it].lab, prev[it].lab) } / 9.0
            avgDe < maxFrameDeltaE
        } else {
            false
        }
        previousFrame = sample

        val basePass = centerDistinct && alignedLowVar && sharpEnough
        if (basePass && stableNow) {
            stableCount++
            if (recentFrames.size >= 5) recentFrames.removeFirst()
            recentFrames.addLast(sample)
        } else if (basePass) {
            stableCount = 1
            recentFrames.clear()
            recentFrames.addLast(sample)
        } else {
            stableCount = 0
            recentFrames.clear()
        }

        val lockProgress = (stableCount.toFloat() / requiredStableFrames.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

        if (autoCaptureEnabled && stableCount >= requiredStableFrames && recentFrames.isNotEmpty()) {
            val fused = StickerSampler.medianFuse(recentFrames.toList())
            return commitCapture(current, fused, previewColors)
        }

        val message = when {
            !centerDistinct -> "Mặt này đã được quét — ${guide.turnHintVi}"
            !alignedLowVar -> "Căn chỉnh 9 ô màu khớp khung vuông"
            !sharpEnough -> "Ảnh đang mờ — giữ ổn định để lấy nét"
            stableCount > 0 -> "Giữ yên tay... ${(lockProgress * 100).toInt()}%"
            else -> guide.turnHintVi
        }

        return SixFaceFrameEvaluation(
            currentFace = current,
            guide = guide,
            capturedFaces = capturedFaces.toMap(),
            lockProgress = lockProgress,
            statusMessageVi = message,
            livePreviewColors = previewColors,
            isComplete = false,
            justCapturedFace = null,
        )
    }

    /** Manual shutter trigger for harsh lighting or when auto-capture is paused. */
    fun triggerManualCapture(): SixFaceFrameEvaluation? {
        if (isComplete()) return null
        val sample = latestSample ?: return null
        return commitCapture(currentFace(), sample, sample.map { it.rgb })
    }

    /** Clears [face] so it can be scanned again while keeping other captured faces intact. */
    fun retakeFace(face: Face) {
        capturedFaces.remove(face)
        resetTransientState()
    }

    /** Undoes the last captured face along [SCAN_ORDER]. */
    fun stepBack() {
        val lastCaptured = SCAN_ORDER.lastOrNull { it in capturedFaces } ?: return
        capturedFaces.remove(lastCaptured)
        resetTransientState()
    }

    /** Resets the entire 6-face capture session back to step 1 (Face F). */
    fun reset() {
        capturedFaces.clear()
        resetTransientState()
    }

    fun currentGuide(): FaceGuideSpec = GUIDE_MAP.getValue(currentFace())

    private fun currentFace(): Face =
        SCAN_ORDER.firstOrNull { it !in capturedFaces } ?: SCAN_ORDER.last()

    private fun isComplete(): Boolean = capturedFaces.size == SCAN_ORDER.size

    private fun resetTransientState() {
        stableCount = 0
        cooldownRemaining = 0
        recentFrames.clear()
        previousFrame = null
    }

    private fun commitCapture(
        face: Face,
        patches: List<SampledPatch>,
        previewColors: List<Int>,
    ): SixFaceFrameEvaluation {
        capturedFaces[face] = patches
        stableCount = 0
        recentFrames.clear()
        previousFrame = null
        cooldownRemaining = cooldownFrames

        val complete = isComplete()
        val nextFace = currentFace()
        val nextGuide = GUIDE_MAP.getValue(nextFace)
        val statusMsg = if (complete) {
            "Đã quét đủ 6 mặt! Đang tái tạo khối Rubik..."
        } else {
            "Đã lưu mặt ${face.char}! ${nextGuide.turnHintVi}"
        }

        return SixFaceFrameEvaluation(
            currentFace = nextFace,
            guide = nextGuide,
            capturedFaces = capturedFaces.toMap(),
            lockProgress = 1f,
            statusMessageVi = statusMsg,
            livePreviewColors = previewColors,
            isComplete = complete,
            justCapturedFace = face,
        )
    }

    companion object {
        val SCAN_ORDER: List<Face> = listOf(Face.F, Face.R, Face.B, Face.L, Face.U, Face.D)

        private val GUIDES: List<FaceGuideSpec> = listOf(
            FaceGuideSpec(
                face = Face.F,
                stepNumber = 1,
                titleVi = "Mặt TRƯỚC (F)",
                turnHintVi = "Giữ mặt TRƯỚC thẳng vào khung vuông",
                topEdgeRef = Face.U,
                bottomEdgeRef = Face.D,
                leftEdgeRef = Face.L,
                rightEdgeRef = Face.R,
            ),
            FaceGuideSpec(
                face = Face.R,
                stepNumber = 2,
                titleVi = "Mặt PHẢI (R)",
                turnHintVi = "Xoay ngang sang TRÁI 90° để lộ mặt PHẢI",
                topEdgeRef = Face.U,
                bottomEdgeRef = Face.D,
                leftEdgeRef = Face.F,
                rightEdgeRef = Face.B,
            ),
            FaceGuideSpec(
                face = Face.B,
                stepNumber = 3,
                titleVi = "Mặt SAU (B)",
                turnHintVi = "Tiếp tục xoay ngang sang TRÁI 90° (mặt SAU)",
                topEdgeRef = Face.U,
                bottomEdgeRef = Face.D,
                leftEdgeRef = Face.R,
                rightEdgeRef = Face.L,
            ),
            FaceGuideSpec(
                face = Face.L,
                stepNumber = 4,
                titleVi = "Mặt TRÁI (L)",
                turnHintVi = "Tiếp tục xoay ngang sang TRÁI 90° (mặt TRÁI)",
                topEdgeRef = Face.U,
                bottomEdgeRef = Face.D,
                leftEdgeRef = Face.B,
                rightEdgeRef = Face.F,
            ),
            FaceGuideSpec(
                face = Face.U,
                stepNumber = 5,
                titleVi = "Mặt TRÊN (U)",
                turnHintVi = "Quay về mặt TRƯỚC, rồi nghiêng mặt TRÊN xuống",
                topEdgeRef = Face.B,
                bottomEdgeRef = Face.F,
                leftEdgeRef = Face.L,
                rightEdgeRef = Face.R,
            ),
            FaceGuideSpec(
                face = Face.D,
                stepNumber = 6,
                titleVi = "Mặt DƯỚI (D)",
                turnHintVi = "Lật ngược lên để mặt DƯỚI hướng vào camera",
                topEdgeRef = Face.F,
                bottomEdgeRef = Face.B,
                leftEdgeRef = Face.L,
                rightEdgeRef = Face.R,
            ),
        )

        private val GUIDE_MAP: Map<Face, FaceGuideSpec> = GUIDES.associateBy { it.face }
    }
}
