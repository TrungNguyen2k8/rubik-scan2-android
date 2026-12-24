package com.rubikscan2.vision

import com.rubikscan2.core.Face
import java.util.ArrayDeque

data class ClassificationResult(
    val facelets: CharArray,
    val totalCost: Double,
    val confidenceMargins: FloatArray,
    val costMatrix: Array<DoubleArray>, // 54 x 6 (cols in Face.ORDERED order)
)

/**
 * Classifies 54 sampled patches into the 6 face labels anchored by the 6 fixed center patches
 * using CIEDE2000 perceptual distance + exact Min-Cost Balanced Flow (9 stickers per color).
 */
object LabColorClassifier {
    private val CENTER_INDEX_FOR_FACE = intArrayOf(4, 13, 22, 31, 40, 49)

    fun classify54Stickers(patchesByFace: Map<Face, List<SampledPatch>>): ClassificationResult {
        val allPatches = Array(54) { idx ->
            val face = Face.ORDERED[idx / 9]
            patchesByFace.getValue(face)[idx % 9]
        }

        // Initial 6 anchors = the 6 fixed center stickers (index 4 of each face)
        val anchors = Array(6) { f -> allPatches[CENTER_INDEX_FOR_FACE[f]].lab }

        // Build cost matrix (54 x 6) using CIEDE2000 with gentle luminance de-weighting
        // (helps compensate uneven lighting across the 3 angled isometric faces while preserving White vs Yellow via b*).
        val costMatrix = Array(54) { i ->
            DoubleArray(6) { f ->
                val p = allPatches[i].lab
                val a = anchors[f]
                val rawDe = ColorSpace.deltaE2000(p, a)
                val chromaDiff = kotlin.math.hypot(p.a - a.a, p.b - a.b)
                val lumDiff = kotlin.math.abs(p.l - a.l)
                // If chroma is nearly identical and only brightness shifted due to face angle, discount slightly
                if (chromaDiff < 10.0 && lumDiff < 25.0) rawDe * 0.85 else rawDe
            }
        }

        val nonCenterIndices = (0 until 54).filter { it !in CENTER_INDEX_FOR_FACE }
        val assignment = solveBalancedAssignment(nonCenterIndices, costMatrix)

        val facelets = CharArray(54)
        for (f in 0 until 6) {
            facelets[CENTER_INDEX_FOR_FACE[f]] = Face.ORDERED[f].char
        }

        var totalCost = 0.0
        val margins = FloatArray(54) { 99f }

        for ((slotPos, stickerIdx) in nonCenterIndices.withIndex()) {
            val assignedFaceIdx = assignment[slotPos]
            facelets[stickerIdx] = Face.ORDERED[assignedFaceIdx].char
            val chosenCost = costMatrix[stickerIdx][assignedFaceIdx]
            totalCost += chosenCost

            var secondBest = Double.MAX_VALUE
            for (f in 0 until 6) {
                if (f != assignedFaceIdx && costMatrix[stickerIdx][f] < secondBest) {
                    secondBest = costMatrix[stickerIdx][f]
                }
            }
            margins[stickerIdx] = (secondBest - chosenCost).toFloat()
        }

        return ClassificationResult(facelets, totalCost, margins, costMatrix)
    }

    /**
     * Exact Minimum-Cost Balanced Flow via Successive Shortest Path (SPFA).
     * Graph: source(0) -> 48 stickers(1..48, cap 1) -> 6 colors(49..54, cap 8) -> sink(55).
     */
    private fun solveBalancedAssignment(nonCenterIndices: List<Int>, costMatrix: Array<DoubleArray>): IntArray {
        val m = nonCenterIndices.size // 48
        val k = 6
        val src = 0
        val stickerBase = 1
        val colorBase = stickerBase + m
        val sink = colorBase + k
        val n = sink + 1

        class Edge(val to: Int, val rev: Int, var cap: Int, val cost: Double)
        val graph = Array(n) { ArrayList<Edge>() }

        fun addEdge(u: Int, v: Int, cap: Int, cost: Double) {
            val fwd = Edge(v, graph[v].size, cap, cost)
            val bwd = Edge(u, graph[u].size, 0, -cost)
            graph[u].add(fwd)
            graph[v].add(bwd)
        }

        for (i in 0 until m) {
            addEdge(src, stickerBase + i, 1, 0.0)
            val stickerIdx = nonCenterIndices[i]
            for (c in 0 until k) {
                addEdge(stickerBase + i, colorBase + c, 1, costMatrix[stickerIdx][c])
            }
        }
        for (c in 0 until k) {
            addEdge(colorBase + c, sink, 8, 0.0)
        }

        val dist = DoubleArray(n)
        val prevNode = IntArray(n)
        val prevEdge = IntArray(n)
        val inQueue = BooleanArray(n)
        val queue = ArrayDeque<Int>()

        val inf = 1e18
        repeat(m) {
            dist.fill(inf)
            inQueue.fill(false)
            dist[src] = 0.0
            queue.clear()
            queue.add(src)
            inQueue[src] = true

            while (queue.isNotEmpty()) {
                val u = queue.removeFirst()
                inQueue[u] = false
                for (ei in graph[u].indices) {
                    val e = graph[u][ei]
                    if (e.cap > 0 && dist[u] + e.cost < dist[e.to] - 1e-9) {
                        dist[e.to] = dist[u] + e.cost
                        prevNode[e.to] = u
                        prevEdge[e.to] = ei
                        if (!inQueue[e.to]) {
                            queue.add(e.to)
                            inQueue[e.to] = true
                        }
                    }
                }
            }

            var v = sink
            while (v != src) {
                val u = prevNode[v]
                val ei = prevEdge[v]
                val e = graph[u][ei]
                e.cap -= 1
                graph[v][e.rev].cap += 1
                v = u
            }
        }

        val result = IntArray(m)
        for (i in 0 until m) {
            val u = stickerBase + i
            for (e in graph[u]) {
                if (e.to in colorBase until sink && e.cap == 0) {
                    result[i] = e.to - colorBase
                    break
                }
            }
        }
        return result
    }
}
