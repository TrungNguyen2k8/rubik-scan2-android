package com.rubikscan2.vision

enum class CaptureStep {
    PHOTO_1_UFR,
    FLIP_COOLDOWN,
    PHOTO_2_DBL,
    COMPLETE,
}

data class CapturedCorner(
    val topPatches: List<SampledPatch>,
    val rightPatches: List<SampledPatch>,
    val leftPatches: List<SampledPatch>,
) {
    val all27: List<SampledPatch> get() = topPatches + rightPatches + leftPatches
    val centers: List<SampledPatch> get() = listOf(topPatches[4], rightPatches[4], leftPatches[4])
}

data class GateFlags(
    val centersDistinct: Boolean,
    val alignedLowVariance: Boolean,
    val sharpEnough: Boolean,
    val temporallyStable: Boolean,
    val flippedToNewCorner: Boolean,
)

data class FrameEvaluation(
    val step: CaptureStep,
    val lockProgress: Float,
    val statusMessageVi: String,
    val previewColors: List<Int>,
    val capturedPhoto1: CapturedCorner?,
    val capturedPhoto2: CapturedCorner?,
    val gateFlags: GateFlags,
    val justLocked: Boolean,
    val detectedRig: HexRig? = null,
)

/**
 * Pure-Kotlin 4-Signal Auto-Capture state machine:
 * 1. Three distinct center colors (rejects blank walls / hands)
 * 2. Low intra-patch variance across 27 cells (cube aligned to reticle)
 * 3. Sufficient sharpness (rejects motion blur / out-of-focus)
 * 4. Temporal stability across 6 consecutive frames (+ 5-frame median fusion)
 * + Anti-Duplicate Flip Gate for Photo 2 (all 3 centers must differ from Photo 1!)
 */
class AutoCaptureAnalyzer(
    private val requiredStableFrames: Int = 6,
    private val cooldownFrames: Int = 4,
    private val centerDistinctThreshold: Double = 18.0,
    private val flipCenterThreshold: Double = 20.0,
    private val maxMedianVariance: Float = 16.0f,
    private val minSharpness: Float = 3.0f,
    private val maxFrameDeltaE: Double = 5.5,
) {
    private var step: CaptureStep = CaptureStep.PHOTO_1_UFR
    private var stableCount = 0
    private var cooldownCount = 0
    private val recentFrames = ArrayDeque<List<SampledPatch>>(6)
    private var previousFrame: List<SampledPatch>? = null
    private var previousPose: CubePose? = null
    private var photo1: CapturedCorner? = null
    private var photo2: CapturedCorner? = null
    private var latestSample: List<SampledPatch>? = null

    var autoCaptureEnabled: Boolean = true

    fun reset() {
        step = CaptureStep.PHOTO_1_UFR
        stableCount = 0
        cooldownCount = 0
        recentFrames.clear()
        previousFrame = null
        previousPose = null
        photo1 = null
        photo2 = null
        latestSample = null
    }

    fun getStep(): CaptureStep = step

    fun processFrame(image: RgbImage, rig: HexRig): FrameEvaluation {
        val top = StickerSampler.sampleFace(image, rig.rawQuad(RhombusSlot.TOP))
        val right = StickerSampler.sampleFace(image, rig.rawQuad(RhombusSlot.RIGHT))
        val left = StickerSampler.sampleFace(image, rig.rawQuad(RhombusSlot.LEFT))
        val all27 = top + right + left
        val sharpness = StickerSampler.estimateSharpness(image, rig)
        return processSampled(all27, sharpness).copy(detectedRig = rig)
    }

    /**
     * Reticle-free dynamic frame analysis: checks pose stability in addition to the 4 color/sharpness gates.
     */
    fun processDynamicFrame(image: RgbImage, detected: DetectedPose?): FrameEvaluation {
        if (detected == null) {
            stableCount = 0
            recentFrames.clear()
            previousFrame = null
            previousPose = null
            val msg = when (step) {
                CaptureStep.PHOTO_1_UFR -> "Hướng camera vào góc khối Rubik (hoặc chạm vào khối)"
                CaptureStep.FLIP_COOLDOWN -> "Đã chụp góc 1! Lật sang góc đối diện (3 mặt còn lại)"
                CaptureStep.PHOTO_2_DBL -> "Hướng camera vào góc đối diện (hoặc chạm vào khối)"
                CaptureStep.COMPLETE -> "Đã chụp đủ 2 góc! Đang xử lý..."
            }
            if (step == CaptureStep.FLIP_COOLDOWN) {
                cooldownCount++
                if (cooldownCount >= cooldownFrames) {
                    step = CaptureStep.PHOTO_2_DBL
                }
            }
            return FrameEvaluation(
                step = step,
                lockProgress = 0f,
                statusMessageVi = msg,
                previewColors = emptyList(),
                capturedPhoto1 = photo1,
                capturedPhoto2 = photo2,
                gateFlags = GateFlags(false, false, false, false, false),
                justLocked = false,
                detectedRig = null,
            )
        }

        val pose = detected.pose
        val prevP = previousPose
        val poseSteady = prevP != null &&
            kotlin.math.hypot(pose.cx - prevP.cx, pose.cy - prevP.cy) <= pose.radius * 0.055f &&
            kotlin.math.abs(pose.radius - prevP.radius) <= pose.radius * 0.055f &&
            kotlin.math.abs(pose.angleDeg - prevP.angleDeg) <= 4.5f
        previousPose = pose

        val rig = detected.rig
        val top = StickerSampler.sampleFace(image, rig.rawQuad(RhombusSlot.TOP))
        val right = StickerSampler.sampleFace(image, rig.rawQuad(RhombusSlot.RIGHT))
        val left = StickerSampler.sampleFace(image, rig.rawQuad(RhombusSlot.LEFT))
        val all27 = top + right + left
        val sharpness = StickerSampler.estimateSharpness(image, rig)

        if (!poseSteady && stableCount > 1) {
            stableCount = 1
            recentFrames.clear()
        }
        return processSampled(all27, sharpness).copy(detectedRig = rig)
    }

    fun processSampled(all27: List<SampledPatch>, sharpness: Float): FrameEvaluation {
        latestSample = all27
        val previewColors = all27.map { it.rgb }

        if (step == CaptureStep.COMPLETE) {
            return FrameEvaluation(
                step = step,
                lockProgress = 1f,
                statusMessageVi = "Đã thu đủ 2 ảnh! Đang tái tạo khối...",
                previewColors = previewColors,
                capturedPhoto1 = photo1,
                capturedPhoto2 = photo2,
                gateFlags = GateFlags(true, true, true, true, true),
                justLocked = false,
            )
        }

        if (step == CaptureStep.FLIP_COOLDOWN) {
            cooldownCount++
            if (cooldownCount >= cooldownFrames) {
                step = CaptureStep.PHOTO_2_DBL
                stableCount = 0
                recentFrames.clear()
                previousFrame = null
            }
            return FrameEvaluation(
                step = CaptureStep.FLIP_COOLDOWN,
                lockProgress = 0f,
                statusMessageVi = "Đã chụp góc 1! Lật sang góc đối diện (3 mặt còn lại)",
                previewColors = previewColors,
                capturedPhoto1 = photo1,
                capturedPhoto2 = photo2,
                gateFlags = GateFlags(false, false, false, false, false),
                justLocked = false,
            )
        }

        // Gate 1: 3 distinct centers
        val cTop = all27[4].lab
        val cRight = all27[13].lab
        val cLeft = all27[22].lab
        val centersDistinct =
            ColorSpace.deltaE2000(cTop, cRight) > centerDistinctThreshold &&
                ColorSpace.deltaE2000(cTop, cLeft) > centerDistinctThreshold &&
                ColorSpace.deltaE2000(cRight, cLeft) > centerDistinctThreshold

        // Gate 2: Low median intra-patch variance
        val sortedVars = all27.map { it.intraVariance }.sorted()
        val medianVar = sortedVars[sortedVars.size / 2]
        val alignedLowVar = medianVar <= maxMedianVariance

        // Gate 3: Sharpness
        val sharpEnough = sharpness >= minSharpness

        // Gate 5 (Photo 2 only): Anti-Duplicate Flip Gate
        val flippedToNewCorner = if (step == CaptureStep.PHOTO_2_DBL && photo1 != null) {
            val oldCenters = photo1!!.centers.map { it.lab }
            listOf(cTop, cRight, cLeft).all { nc ->
                oldCenters.all { oc -> ColorSpace.deltaE2000(nc, oc) > flipCenterThreshold }
            }
        } else {
            true
        }

        // Gate 4: Temporal stability across consecutive frames
        val prev = previousFrame
        val stableNow = if (prev != null && prev.size == 27) {
            val avgDe = (0 until 27).sumOf { ColorSpace.deltaE2000(all27[it].lab, prev[it].lab) } / 27.0
            avgDe < maxFrameDeltaE
        } else {
            false
        }
        previousFrame = all27

        val allBasePass = centersDistinct && alignedLowVar && sharpEnough && flippedToNewCorner
        if (allBasePass && stableNow) {
            stableCount++
            if (recentFrames.size >= 5) recentFrames.removeFirst()
            recentFrames.addLast(all27)
        } else if (allBasePass) {
            stableCount = 1
            recentFrames.clear()
            recentFrames.addLast(all27)
        } else {
            stableCount = 0
            recentFrames.clear()
        }

        val lockProgress = (stableCount.toFloat() / requiredStableFrames.toFloat()).coerceIn(0f, 1f)
        val flags = GateFlags(centersDistinct, alignedLowVar, sharpEnough, stableNow, flippedToNewCorner)

        if (autoCaptureEnabled && stableCount >= requiredStableFrames && recentFrames.isNotEmpty()) {
            val fused = StickerSampler.medianFuse(recentFrames.toList())
            val corner = CapturedCorner(
                topPatches = fused.subList(0, 9),
                rightPatches = fused.subList(9, 18),
                leftPatches = fused.subList(18, 27),
            )
            return commitCapture(corner, previewColors, flags)
        }

        val message = when {
            !flippedToNewCorner -> "Đang trùng góc 1 — hãy lật sang 3 mặt còn lại"
            !centersDistinct -> "Đưa đỉnh khối Rubik vào giữa khung lục giác"
            !alignedLowVar -> "Căn chỉnh 27 ô màu khớp lưới lục giác"
            !sharpEnough -> "Ảnh đang mờ — giữ ổn định để lấy nét"
            stableCount > 0 -> "Giữ yên tay... ${(lockProgress * 100).toInt()}%"
            step == CaptureStep.PHOTO_1_UFR -> "Ảnh 1/2: Hướng đỉnh Trên-Trước-Phải vào khung"
            else -> "Ảnh 2/2: Hướng đỉnh đối diện Dưới-Sau-Trái"
        }

        return FrameEvaluation(
            step = step,
            lockProgress = lockProgress,
            statusMessageVi = message,
            previewColors = previewColors,
            capturedPhoto1 = photo1,
            capturedPhoto2 = photo2,
            gateFlags = flags,
            justLocked = false,
        )
    }

    /** Manual shutter fallback when lighting is harsh or auto-capture is paused. */
    fun triggerManualCapture(): FrameEvaluation? {
        val sample = latestSample ?: return null
        val corner = CapturedCorner(
            topPatches = sample.subList(0, 9),
            rightPatches = sample.subList(9, 18),
            leftPatches = sample.subList(18, 27),
        )
        return commitCapture(
            corner,
            sample.map { it.rgb },
            GateFlags(true, true, true, true, true),
        )
    }

    private fun commitCapture(
        corner: CapturedCorner,
        previewColors: List<Int>,
        flags: GateFlags,
    ): FrameEvaluation {
        stableCount = 0
        recentFrames.clear()
        previousFrame = null

        return if (step == CaptureStep.PHOTO_1_UFR) {
            photo1 = corner
            step = CaptureStep.FLIP_COOLDOWN
            cooldownCount = 0
            FrameEvaluation(
                step = step,
                lockProgress = 1f,
                statusMessageVi = "Đã chụp góc 1! Lật sang góc đối diện (3 mặt còn lại)",
                previewColors = previewColors,
                capturedPhoto1 = photo1,
                capturedPhoto2 = null,
                gateFlags = flags,
                justLocked = true,
            )
        } else {
            photo2 = corner
            step = CaptureStep.COMPLETE
            FrameEvaluation(
                step = step,
                lockProgress = 1f,
                statusMessageVi = "Đã chụp đủ 2 góc! Đang xử lý...",
                previewColors = previewColors,
                capturedPhoto1 = photo1,
                capturedPhoto2 = photo2,
                gateFlags = flags,
                justLocked = true,
            )
        }
    }
}
