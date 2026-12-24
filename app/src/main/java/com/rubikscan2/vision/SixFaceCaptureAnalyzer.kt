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
    val statusMessageVi: String,
    val livePreviewColors: List<Int>,
    val isDuplicateCenterWarning: Boolean,
    val isComplete: Boolean,
    val justCapturedFace: Face?,
)

/**
 * Sequential 6-face flat guided manual capture state machine (F -> R -> B -> L -> U -> D).
 * Features:
 * - Manual shutter capture only (no frame-triggered commits)
 * - Rolling temporal median fusion across recent frames with scene-change buffer reset
 * - Non-blocking duplicate-center warning
 * - Per-face retake, step-back, and session reset controls
 */
class SixFaceCaptureAnalyzer(
    private val fusionWindowSize: Int = 5,
    private val minCenterDistinctDeltaE: Double = 18.0,
    private val bufferResetDeltaE: Double = 12.0,
) {
    private val capturedFaces = LinkedHashMap<Face, List<SampledPatch>>(6)
    private val maxBufferSize = fusionWindowSize.coerceAtLeast(1)
    private val recentFrames = ArrayDeque<List<SampledPatch>>(maxBufferSize)
    private var latestSample: List<SampledPatch>? = null

    fun processFrame(image: RgbImage, box: SquareBox): SixFaceFrameEvaluation {
        val sample = SquareGridSampler.sample3x3(image, box)
        latestSample = sample
        val previewColors = sample.map { it.rgb }

        if (isComplete()) {
            val doneFace = SCAN_ORDER.last()
            return SixFaceFrameEvaluation(
                currentFace = doneFace,
                guide = GUIDE_MAP.getValue(doneFace),
                capturedFaces = capturedFaces.toMap(),
                statusMessageVi = "Đã quét đủ 6 mặt! Đang tái tạo khối Rubik...",
                livePreviewColors = previewColors,
                isDuplicateCenterWarning = false,
                isComplete = true,
                justCapturedFace = null,
            )
        }

        if (recentFrames.isNotEmpty()) {
            val prev = recentFrames.last()
            val meanDeltaE = (0 until 9).sumOf { idx ->
                ColorSpace.deltaE2000(sample[idx].lab, prev[idx].lab)
            } / 9.0
            if (meanDeltaE > bufferResetDeltaE) {
                recentFrames.clear()
            }
        }
        while (recentFrames.size >= maxBufferSize) {
            recentFrames.removeFirst()
        }
        recentFrames.addLast(sample)

        val current = currentFace()
        val guide = GUIDE_MAP.getValue(current)

        val isDuplicateCenterWarning = capturedFaces.values.any { prevPatches ->
            ColorSpace.deltaE2000(sample[4].lab, prevPatches[4].lab) < minCenterDistinctDeltaE
        }

        val message = if (isDuplicateCenterWarning) {
            "Trùng màu tâm mặt đã chụp — kiểm tra lại hoặc vẫn bấm chụp"
        } else {
            "Căn khung 3×3 và bấm nút chụp (${guide.face.char})"
        }

        return SixFaceFrameEvaluation(
            currentFace = current,
            guide = guide,
            capturedFaces = capturedFaces.toMap(),
            statusMessageVi = message,
            livePreviewColors = previewColors,
            isDuplicateCenterWarning = isDuplicateCenterWarning,
            isComplete = false,
            justCapturedFace = null,
        )
    }

    /** Manual shutter trigger using rolling median fusion across buffered frames. */
    fun triggerManualCapture(): SixFaceFrameEvaluation? {
        if (isComplete()) return null
        val sample = latestSample ?: return null
        val fused = if (recentFrames.size >= 2) {
            StickerSampler.medianFuse(recentFrames.toList())
        } else {
            sample
        }
        return commitCapture(currentFace(), fused)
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
        recentFrames.clear()
        latestSample = null
    }

    private fun commitCapture(
        face: Face,
        patches: List<SampledPatch>,
    ): SixFaceFrameEvaluation {
        capturedFaces[face] = patches
        resetTransientState()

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
            statusMessageVi = statusMsg,
            livePreviewColors = patches.map { it.rgb },
            isDuplicateCenterWarning = false,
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
