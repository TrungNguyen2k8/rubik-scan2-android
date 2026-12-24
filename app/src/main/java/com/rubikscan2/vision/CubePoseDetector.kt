package com.rubikscan2.vision

data class DetectedPose(
    val pose: CubePose,
    val rig: HexRig,
    val confidence: Float,
)

/**
 * Pluggable interface for free-pose Rubik's cube detection.
 * v1.1.0 ships with pure-Kotlin AutoPoseTracker; future versions can plug in TFLite keypoint models.
 */
interface CubePoseDetector {
    fun detect(image: RgbImage, tapHint: Point2D? = null): DetectedPose?
    fun reset()
}
