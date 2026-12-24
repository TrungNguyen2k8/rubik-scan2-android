package com.rubikscan2.solver

import com.rubikscan2.core.CubeEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class KociembaSolverTest {
    @Test
    fun solvedCubeReturnsZeroMoves() = runTest {
        val solver = KociembaSolverService()
        val res = solver.solve(KociembaSolverService.SOLVED_FACELETS).getOrThrow()
        assertEquals(0, res.htm)
        assertTrue(res.moves.isEmpty())
    }

    @Test
    fun solves20RandomScramblesWithin21Htm() = runTest {
        val solver = KociembaSolverService()
        solver.preload()
        val rng = Random(2026)
        val faces = arrayOf("U", "D", "R", "L", "F", "B")
        val mods = arrayOf("", "'", "2")

        repeat(20) { i ->
            val scramble = buildString {
                var last = ""
                repeat(25) {
                    var f = faces[rng.nextInt(faces.size)]
                    while (f == last) f = faces[rng.nextInt(faces.size)]
                    last = f
                    if (isNotEmpty()) append(' ')
                    append(f).append(mods[rng.nextInt(mods.size)])
                }
            }
            val scrambled = CubeEngine.applyAlgorithm(CubeEngine.createSolvedCube(), scramble)
            val facelets = CubeEngine.toFaceletString(scrambled)
            val sol = solver.solve(facelets, maxDepth = 21, minProbes = 500L).getOrThrow()
            assertTrue("Scramble #$i produced ${sol.htm} > 21 HTM", sol.htm <= 21)
            val finalState = CubeEngine.applyAlgorithm(scrambled, sol.moves)
            assertTrue("Solution failed for scramble #$i: $scramble -> ${sol.algorithm}", CubeEngine.isSolved(finalState))
        }
    }
}
