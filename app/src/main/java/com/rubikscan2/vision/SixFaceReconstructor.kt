package com.rubikscan2.vision

import com.rubikscan2.core.CubeValidator
import com.rubikscan2.core.Face
import com.rubikscan2.core.ValidationResult

data class ReconstructedCube(
    val faceletString: String,
    val centerRgbByFace: Map<Face, Int>,
    val validation: ValidationResult,
    val matchedRotation: Int,
    val autoRepairedIndices: Set<Int>,
    val lowConfidenceIndices: Set<Int>,
    val totalColorCost: Double,
)

/**
 * Reconstructs a validated 54-sticker cube from 6 flat face captures (F, R, B, L, U, D).
 *
 * Recovery strategy when initial classification fails CubeValidator:
 * 1. Single-face rotation rescue on D, U, B (90° / 180° / 270° CW).
 * 2. Minimum-cost 2-swap Auto-Repair prioritizing validator-flagged badIndices.
 */
object SixFaceReconstructor {
    private val CENTERS = setOf(4, 13, 22, 31, 40, 49)
    private val RESCUE_ROTATION_FACES = listOf(Face.D, Face.U, Face.B)

    fun reconstruct(captured: Map<Face, List<SampledPatch>>): ReconstructedCube {
        for (face in Face.ORDERED) {
            val patches = captured[face]
            require(patches != null && patches.size == 9) {
                "Captured map must contain 9 patches for face $face"
            }
        }

        val centers = Face.ORDERED.associateWith { captured.getValue(it)[4].rgb }
        val cls = LabColorClassifier.classify54Stickers(captured)
        val rawStr = cls.facelets.concatToString()
        val validation = CubeValidator.validate(rawStr)
        val lowConf = cls.confidenceMargins.indices
            .filter { it !in CENTERS && cls.confidenceMargins[it] < 8f }
            .toSet()

        val initial = ReconstructedCube(
            faceletString = rawStr,
            centerRgbByFace = centers,
            validation = validation,
            matchedRotation = 0,
            autoRepairedIndices = emptySet(),
            lowConfidenceIndices = lowConf,
            totalColorCost = cls.totalCost,
        )

        if (validation is ValidationResult.Valid) {
            return initial
        }

        // Strategy 1: Single-face rotation rescue on D, U, B (90°, 180°, 270° CW)
        val rescuedByRotation = trySingleFaceRotationRescue(captured, centers)
        if (rescuedByRotation != null) {
            return rescuedByRotation
        }

        // Strategy 2: Minimum-cost 2-swap Auto-Repair prioritizing badIndices
        val badIndices = (validation as? ValidationResult.Invalid)?.badIndices.orEmpty()
        val repaired = tryAutoRepair2Swap(cls, centers, matchedRotation = 0, lowConf = lowConf, badIndices = badIndices)
        return repaired ?: initial
    }

    private fun trySingleFaceRotationRescue(
        captured: Map<Face, List<SampledPatch>>,
        centers: Map<Face, Int>,
    ): ReconstructedCube? {
        for (face in RESCUE_ROTATION_FACES) {
            var rotatedPatches = captured.getValue(face)
            for (rotSteps in 1..3) {
                rotatedPatches = SquareGridSampler.rotateFaceCw90(rotatedPatches)
                val trialFaces = captured.toMutableMap().apply {
                    put(face, rotatedPatches)
                }
                val cls = LabColorClassifier.classify54Stickers(trialFaces)
                val str = cls.facelets.concatToString()
                if (CubeValidator.validate(str) is ValidationResult.Valid) {
                    val lowConf = cls.confidenceMargins.indices
                        .filter { it !in CENTERS && cls.confidenceMargins[it] < 8f }
                        .toSet()
                    return ReconstructedCube(
                        faceletString = str,
                        centerRgbByFace = centers,
                        validation = ValidationResult.Valid(str),
                        matchedRotation = rotSteps,
                        autoRepairedIndices = emptySet(),
                        lowConfidenceIndices = lowConf,
                        totalColorCost = cls.totalCost,
                    )
                }
            }
        }
        return null
    }

    private fun tryAutoRepair2Swap(
        cls: ClassificationResult,
        centers: Map<Face, Int>,
        matchedRotation: Int,
        lowConf: Set<Int>,
        badIndices: Set<Int>,
    ): ReconstructedCube? {
        val flagged = badIndices
            .filter { it !in CENTERS }
            .sortedBy { cls.confidenceMargins[it] }
        val lowConfOthers = (0 until 54)
            .filter { it !in CENTERS && it !in flagged }
            .sortedBy { cls.confidenceMargins[it] }
        val candidates = (flagged + lowConfOthers).take(16)

        var bestStr: String? = null
        var bestDelta = Double.MAX_VALUE
        var bestPair: Set<Int> = emptySet()

        for (i in candidates.indices) {
            val a = candidates[i]
            val fa = Face.ORDERED.indexOfFirst { it.char == cls.facelets[a] }
            for (j in i + 1 until candidates.size) {
                val b = candidates[j]
                val fb = Face.ORDERED.indexOfFirst { it.char == cls.facelets[b] }
                if (fa == fb) continue

                val delta = (cls.costMatrix[a][fb] + cls.costMatrix[b][fa]) -
                    (cls.costMatrix[a][fa] + cls.costMatrix[b][fb])
                if (delta >= bestDelta) continue

                val copy = cls.facelets.copyOf()
                val tmp = copy[a]
                copy[a] = copy[b]
                copy[b] = tmp
                val s = copy.concatToString()
                if (CubeValidator.validate(s) is ValidationResult.Valid) {
                    bestDelta = delta
                    bestStr = s
                    bestPair = setOf(a, b)
                }
            }
        }

        return if (bestStr != null) {
            ReconstructedCube(
                faceletString = bestStr,
                centerRgbByFace = centers,
                validation = ValidationResult.Valid(bestStr),
                matchedRotation = matchedRotation,
                autoRepairedIndices = bestPair,
                lowConfidenceIndices = lowConf,
                totalColorCost = cls.totalCost + bestDelta,
            )
        } else {
            null
        }
    }
}
