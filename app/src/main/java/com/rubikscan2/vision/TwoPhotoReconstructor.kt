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
 * Combines Photo 1 (UFR) and Photo 2 (DBL) by testing all 3 cyclic 120° rotations of Photo 2,
 * solving exact CIELAB Min-Cost Balanced Flow, verifying all 6 Rubik invariants,
 * and attempting minimum-cost 2-swap Auto-Repair if lighting caused a single color swap.
 */
object TwoPhotoReconstructor {
    private val CENTERS = setOf(4, 13, 22, 31, 40, 49)

    fun reconstruct(
        photo1: CapturedCorner,
        photo2: CapturedCorner,
    ): ReconstructedCube {
        val photo1Faces = mapOf(
            Face.U to photo1.topPatches,
            Face.R to photo1.rightPatches,
            Face.F to photo1.leftPatches,
        )

        var bestValid: ReconstructedCube? = null
        var bestFallback: ReconstructedCube? = null
        var bestRepaired: ReconstructedCube? = null

        for (rot in 0..2) {
            val photo2Faces = StickerSampler.remapCachedRhombusToPhoto2Faces(
                rawTop = photo2.topPatches,
                rawRight = photo2.rightPatches,
                rawLeft = photo2.leftPatches,
                rot = rot,
            )
            val allFaces = photo1Faces + photo2Faces
            val cls = LabColorClassifier.classify54Stickers(allFaces)
            val rawStr = cls.facelets.concatToString()
            val validation = CubeValidator.validate(rawStr)
            val centers = allFaces.mapValues { it.value[4].rgb }
            val lowConf = cls.confidenceMargins.indices
                .filter { it !in CENTERS && cls.confidenceMargins[it] < 8f }
                .toSet()

            val candidate = ReconstructedCube(
                faceletString = rawStr,
                centerRgbByFace = centers,
                validation = validation,
                matchedRotation = rot,
                autoRepairedIndices = emptySet(),
                lowConfidenceIndices = lowConf,
                totalColorCost = cls.totalCost,
            )

            if (validation is ValidationResult.Valid) {
                if (bestValid == null || candidate.totalColorCost < bestValid.totalColorCost) {
                    bestValid = candidate
                }
            } else {
                if (bestFallback == null || candidate.totalColorCost < bestFallback.totalColorCost) {
                    bestFallback = candidate
                }
                val repaired = tryAutoRepair2Swap(cls, centers, rot, lowConf, (validation as? ValidationResult.Invalid)?.badIndices.orEmpty())
                if (repaired != null && (bestRepaired == null || repaired.totalColorCost < bestRepaired.totalColorCost)) {
                    bestRepaired = repaired
                }
            }
        }

        return bestValid ?: bestRepaired ?: bestFallback!!
    }

    private fun tryAutoRepair2Swap(
        cls: ClassificationResult,
        centers: Map<Face, Int>,
        rot: Int,
        lowConf: Set<Int>,
        badIndices: Set<Int>,
    ): ReconstructedCube? {
        // Prioritize validator-flagged culprit stickers, then lowest-confidence non-centers (preserves exact 9/color count!)
        val flagged = badIndices.filter { it !in CENTERS }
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
                matchedRotation = rot,
                autoRepairedIndices = bestPair,
                lowConfidenceIndices = lowConf,
                totalColorCost = cls.totalCost + bestDelta,
            )
        } else {
            null
        }
    }
}
