package com.rubikscan2.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CubeCoreTest {
    private val solvedFacelets = "UUUUUUUUURRRRRRRRRFFFFFFFFFDDDDDDDDDLLLLLLLLLBBBBBBBBB"

    @Test
    fun solvedCubeEmitsExactUrfdlbFaceletString() {
        val state = CubeEngine.createSolvedCube()
        assertTrue(CubeEngine.isSolved(state))
        assertEquals(solvedFacelets, CubeEngine.toFaceletString(state))
        assertTrue(CubeValidator.validate(solvedFacelets) is ValidationResult.Valid)
    }

    @Test
    fun everyBasicMoveHasOrder4AndRoundtrips() {
        val moves = listOf("U", "D", "R", "L", "F", "B")
        for (m in moves) {
            val parsed = CubeEngine.parseMove(m)
            val inv = CubeEngine.parseMove("$m'")
            val four = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), listOf(parsed, parsed, parsed, parsed))
            assertTrue("Move $m^4 must be solved", CubeEngine.isSolved(four))

            val cancel = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), listOf(parsed, inv))
            assertTrue("Move $m * $m' must be solved", CubeEngine.isSolved(cancel))

            val scrambled = CubeEngine.applyMove(CubeEngine.createSolvedCube(), parsed)
            val fStr = CubeEngine.toFaceletString(scrambled)
            val rebuilt = CubeEngine.fromFaceletString(fStr)
            assertEquals(fStr, CubeEngine.toFaceletString(rebuilt))
            assertTrue(CubeValidator.validate(fStr) is ValidationResult.Valid)
        }
    }

    @Test
    fun validatorAccepts20RandomScrambles() {
        val rng = Random(42)
        val faces = arrayOf("U", "D", "R", "L", "F", "B")
        val mods = arrayOf("", "'", "2")
        repeat(20) {
            val alg = (0 until 25).joinToString(" ") {
                faces[rng.nextInt(faces.size)] + mods[rng.nextInt(mods.size)]
            }
            val cube = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), alg)
            val res = CubeValidator.validate(CubeEngine.toFaceletString(cube))
            assertTrue("Expected valid for scramble $alg, got $res", res is ValidationResult.Valid)
        }
    }

    @Test
    fun validatorDetectsAllInvalidInvariants() {
        // 1. Wrong sticker count
        val badCount = solvedFacelets.toCharArray().apply { this[0] = 'R' }.concatToString()
        assertEquals(
            InvalidReason.STICKER_COUNT,
            (CubeValidator.validate(badCount) as ValidationResult.Invalid).reason,
        )

        // 2. Corner twist (rotate URF stickers cyclically)
        val twisted = solvedFacelets.toCharArray().apply {
            val tmp = this[8]
            this[8] = this[9]
            this[9] = this[20]
            this[20] = tmp
        }.concatToString()
        assertEquals(
            InvalidReason.CORNER_TWIST,
            (CubeValidator.validate(twisted) as ValidationResult.Invalid).reason,
        )

        // 3. Edge flip (swap UF edge stickers)
        val flipped = solvedFacelets.toCharArray().apply {
            val tmp = this[7]
            this[7] = this[19]
            this[19] = tmp
        }.concatToString()
        assertEquals(
            InvalidReason.EDGE_FLIP,
            (CubeValidator.validate(flipped) as ValidationResult.Invalid).reason,
        )

        // 4. Parity error (swap two adjacent edges UR <-> UF)
        val parity = solvedFacelets.toCharArray().apply {
            val t0 = this[5]; this[5] = this[7]; this[7] = t0
            val t1 = this[10]; this[10] = this[19]; this[19] = t1
        }.concatToString()
        assertEquals(
            InvalidReason.PARITY_ERROR,
            (CubeValidator.validate(parity) as ValidationResult.Invalid).reason,
        )

        // 5. Duplicate piece (swap two U/R stickers across corners -> same count, bad piece)
        val dup = solvedFacelets.toCharArray().apply {
            val t = this[9]; this[9] = this[20]; this[20] = t
        }.concatToString()
        val dupRes = CubeValidator.validate(dup)
        assertFalse(dupRes is ValidationResult.Valid)
    }
}
