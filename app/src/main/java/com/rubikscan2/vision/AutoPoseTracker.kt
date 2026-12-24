package com.rubikscan2.vision

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin markerless Rubik's cube pose detector & frame-to-frame tracker.
 *
 * Pipeline:
 * 1. Downsampled vividness integral map proposes candidate (cx, cy, r) peaks (+ optional tapHint & previous pose).
 * 2. Fast Rubik-grid alignment scorer checks 3 distinct centers, 27-cell core uniformity,
 *    inner Y-seam contrast between angled faces, and outer hexagon silhouette boundary contrast.
 * 3. 3-round coarse-to-fine coordinate ascent refines (cx, cy, radius, angleDeg).
 * 4. EMA smoothing prevents overlay jitter; drops lock cleanly after 4 missed frames.
 */
class AutoPoseTracker(
    private val minConfidence: Float = 0.62f,
    private val maxMissedFrames: Int = 4,
    private val emaAlpha: Float = 0.45f,
) : CubePoseDetector {

    private var trackedPose: CubePose? = null
    private var missedFrames = 0

    override fun reset() {
        trackedPose = null
        missedFrames = 0
    }

    override fun detect(image: RgbImage, tapHint: Point2D?): DetectedPose? {
        val w = image.width.toFloat()
        val h = image.height.toFloat()
        val minDim = min(w, h)
        if (minDim < 64f) return null

        val minR = minDim * 0.19f
        val maxR = minDim * 0.46f

        val seeds = if (tapHint != null) {
            generateTapHintSeeds(tapHint, minDim, minR, maxR)
        } else {
            val list = ArrayList<CubePose>(24)
            trackedPose?.let { prev ->
                list.add(prev)
                list.add(prev.copy(angleDeg = (prev.angleDeg - 6f).coerceIn(-28f, 28f)))
                list.add(prev.copy(angleDeg = (prev.angleDeg + 6f).coerceIn(-28f, 28f)))
            }
            list.addAll(generateIntegralProposalSeeds(image, minDim, minR, maxR))
            list
        }

        // Score seeds and keep top 3 distinct candidates for coarse-to-fine refinement
        val scoredSeeds = ArrayList<Pair<CubePose, Float>>(seeds.size)
        for (seed in seeds) {
            val clamped = clampPose(seed, w, h, minR, maxR) ?: continue
            val s = scorePose(image, clamped)
            if (s > 0.25f) {
                scoredSeeds.add(clamped to s)
            }
        }
        scoredSeeds.sortByDescending { it.second }

        val topSeeds = ArrayList<CubePose>(6)
        for ((pose, _) in scoredSeeds) {
            if (topSeeds.size >= 6) break
            val farEnough = topSeeds.all { existing ->
                hypot(existing.cx - pose.cx, existing.cy - pose.cy) > pose.radius * 0.28f ||
                    abs(existing.angleDeg - pose.angleDeg) > 12f ||
                    abs(existing.radius - pose.radius) > pose.radius * 0.14f
            }
            if (farEnough) topSeeds.add(pose)
        }

        var bestPose: CubePose? = null
        var bestScore = -1f
        for (seed in topSeeds) {
            val (refined, score) = refinePose(image, seed, w, h, minR, maxR)
            if (score > bestScore) {
                bestScore = score
                bestPose = refined
            }
        }

        if (bestPose != null && bestScore >= minConfidence) {
            // If user tapped a hint, jump immediately instead of smoothing from an old distractor
            val smoothed = if (tapHint == null && trackedPose != null) {
                val prev = trackedPose!!
                val jump = hypot(bestPose.cx - prev.cx, bestPose.cy - prev.cy)
                if (jump < prev.radius * 0.6f) {
                    CubePose(
                        cx = prev.cx + (bestPose.cx - prev.cx) * emaAlpha,
                        cy = prev.cy + (bestPose.cy - prev.cy) * emaAlpha,
                        radius = prev.radius + (bestPose.radius - prev.radius) * emaAlpha,
                        angleDeg = prev.angleDeg + (bestPose.angleDeg - prev.angleDeg) * emaAlpha,
                    )
                } else {
                    bestPose
                }
            } else {
                bestPose
            }
            trackedPose = smoothed
            missedFrames = 0
            return DetectedPose(smoothed, HexRig.fromPose(smoothed), bestScore)
        }

        missedFrames++
        if (missedFrames >= maxMissedFrames) {
            trackedPose = null
        }
        return null
    }

    private fun generateTapHintSeeds(tap: Point2D, minDim: Float, minR: Float, maxR: Float): List<CubePose> {
        val radii = floatArrayOf(0.24f, 0.31f, 0.38f, 0.43f)
        val angles = floatArrayOf(-18f, 0f, 18f)
        val out = ArrayList<CubePose>(radii.size * angles.size)
        for (rf in radii) {
            val r = (minDim * rf).coerceIn(minR, maxR)
            for (ang in angles) {
                out.add(CubePose(tap.x, tap.y, r, ang))
            }
        }
        return out
    }

    private fun generateIntegralProposalSeeds(
        image: RgbImage,
        minDim: Float,
        minR: Float,
        maxR: Float,
    ): List<CubePose> {
        val gw = 40
        val gh = ((image.height.toFloat() / image.width.toFloat()) * gw).toInt().coerceIn(28, 60)
        val cellW = image.width.toFloat() / gw
        val cellH = image.height.toFloat() / gh

        // Pass 1: classify vivid & bright-neutral cells on the downsampled grid
        val isVivid = BooleanArray(gw * gh)
        val isBrightNeutral = BooleanArray(gw * gh)
        var brightCount = 0
        for (gy in 0 until gh) {
            val py = ((gy + 0.5f) * cellH).toInt()
            for (gx in 0 until gw) {
                val px = ((gx + 0.5f) * cellW).toInt()
                val rgb = image.getPixelRgb(px, py)
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                val cMax = max(r, max(g, b))
                val cMin = min(r, min(g, b))
                val chroma = cMax - cMin
                val sat = if (cMax == 0) 0f else chroma.toFloat() / cMax.toFloat()
                val idx = gy * gw + gx
                if (sat > 0.38f && chroma > 45 && cMax > 85) {
                    isVivid[idx] = true
                } else if (cMax > 165 && chroma < 35) {
                    isBrightNeutral[idx] = true
                    brightCount++
                }
            }
        }

        // Treat bright-neutral as foreground equal to vivid unless the scene is dominated by a white wall
        val whiteWallMode = brightCount > (gw * gh * 0.35f)
        val fg = BooleanArray(gw * gh) { i ->
            isVivid[i] || (!whiteWallMode && isBrightNeutral[i])
        }

        val candidates = ArrayList<CubePose>(48)

        // Pass 2: Connected-component blob proposals (handles White face symmetrically with vivid faces!)
        val visited = BooleanArray(gw * gh)
        val blobs = ArrayList<Pair<Int, CubePose>>()
        val q = IntArray(gw * gh)
        for (startIdx in 0 until gw * gh) {
            if (!fg[startIdx] || visited[startIdx]) continue
            var head = 0
            var tail = 0
            q[tail++] = startIdx
            visited[startIdx] = true
            var minX = startIdx % gw; var maxX = minX
            var minY = startIdx / gw; var maxY = minY
            while (head < tail) {
                val cur = q[head++]
                val cx = cur % gw
                val cy = cur / gw
                if (cx < minX) minX = cx; if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy; if (cy > maxY) maxY = cy
                // 8-connectivity bridges thin dark stickerless seams between cubies
                for (dy in -1..1) {
                    val ny = cy + dy
                    if (ny !in 0 until gh) continue
                    for (dx in -1..1) {
                        val nx = cx + dx
                        if (nx !in 0 until gw) continue
                        val ni = ny * gw + nx
                        if (fg[ni] && !visited[ni]) {
                            visited[ni] = true
                            q[tail++] = ni
                        }
                    }
                }
            }
            if (tail >= 12) {
                val boxCx = ((minX + maxX + 1) * 0.5f) * cellW
                val boxCy = ((minY + maxY + 1) * 0.5f) * cellH
                val spanW = (maxX - minX + 1) * cellW
                val spanH = (maxY - minY + 1) * cellH
                val estR = ((spanW / 1.732f) + (spanH / 2.0f)) * 0.5f
                blobs.add(tail to CubePose(boxCx, boxCy, estR.coerceIn(minR, maxR), 0f))
            }
        }
        blobs.sortByDescending { it.first }
        for ((_, bp) in blobs.take(3)) {
            for (scale in floatArrayOf(0.92f, 1.0f, 1.06f)) {
                val r = (bp.radius * scale).coerceIn(minR, maxR)
                for (ang in floatArrayOf(-20f, -10f, 0f, 10f, 20f)) {
                    candidates.add(CubePose(bp.cx, bp.cy, r, ang))
                }
            }
            if (whiteWallMode) {
                for (dy in floatArrayOf(-0.12f, 0.12f)) {
                    candidates.add(CubePose(bp.cx, bp.cy + bp.radius * dy, bp.radius, 0f))
                }
            }
        }

        // Backup: 2D integral density peaks + center fallbacks
        val integral = IntArray((gw + 1) * (gh + 1))
        val stride = gw + 1
        for (gy in 0 until gh) {
            var rowSum = 0
            for (gx in 0 until gw) {
                val weight = if (fg[gy * gw + gx]) 1 else 0
                rowSum += weight
                integral[(gy + 1) * stride + (gx + 1)] = integral[gy * stride + (gx + 1)] + rowSum
            }
        }
        fun boxSum(x0: Int, y0: Int, x1: Int, y1: Int): Int {
            val ax = x0.coerceIn(0, gw); val ay = y0.coerceIn(0, gh)
            val bx = x1.coerceIn(ax, gw); val by = y1.coerceIn(ay, gh)
            return integral[by * stride + bx] - integral[ay * stride + bx] -
                integral[by * stride + ax] + integral[ay * stride + ax]
        }
        for (sf in floatArrayOf(0.26f, 0.34f, 0.41f)) {
            val r = (minDim * sf).coerceIn(minR, maxR)
            val halfW = (r * 0.72f / cellW).toInt().coerceAtLeast(3)
            val halfH = (r * 0.72f / cellH).toInt().coerceAtLeast(3)
            var bestPeak = 0
            var bestCx = image.width / 2f
            var bestCy = image.height / 2f
            var gy = halfH
            while (gy <= gh - halfH) {
                var gx = halfW
                while (gx <= gw - halfW) {
                    val area = (halfW * 2) * (halfH * 2)
                    val densityScore = (boxSum(gx - halfW, gy - halfH, gx + halfW, gy + halfH) * 1000) / max(1, area)
                    if (densityScore > bestPeak) {
                        bestPeak = densityScore
                        bestCx = (gx + 0.5f) * cellW
                        bestCy = (gy + 0.5f) * cellH
                    }
                    gx += 2
                }
                gy += 2
            }
            if (bestPeak > 450) {
                for (ang in floatArrayOf(-14f, 0f, 14f)) {
                    candidates.add(CubePose(bestCx, bestCy, r, ang))
                }
            }
        }

        candidates.add(CubePose(image.width / 2f, image.height / 2f, minDim * 0.31f, 0f))
        candidates.add(CubePose(image.width / 2f, image.height / 2f, minDim * 0.38f, 0f))
        return candidates
    }

    private fun refinePose(
        image: RgbImage,
        initial: CubePose,
        w: Float,
        h: Float,
        minR: Float,
        maxR: Float,
    ): Pair<CubePose, Float> {
        var cur = initial
        var curScore = scorePose(image, cur)
        val rounds = arrayOf(
            floatArrayOf(0.08f, 0.08f, 7f),
            floatArrayOf(0.035f, 0.035f, 3f),
            floatArrayOf(0.015f, 0.015f, 1.2f),
        )

        for ((xyFrac, rFrac, dAng) in rounds) {
            var improved = true
            var iters = 0
            while (improved && iters < 5) {
                improved = false
                iters++
                val base = cur
                val dxy = base.radius * xyFrac
                val dr = base.radius * rFrac
                val neighbors = arrayOf(
                    CubePose(base.cx + dxy, base.cy, base.radius, base.angleDeg),
                    CubePose(base.cx - dxy, base.cy, base.radius, base.angleDeg),
                    CubePose(base.cx, base.cy + dxy, base.radius, base.angleDeg),
                    CubePose(base.cx, base.cy - dxy, base.radius, base.angleDeg),
                    CubePose(base.cx, base.cy, base.radius + dr, base.angleDeg),
                    CubePose(base.cx, base.cy, base.radius - dr, base.angleDeg),
                    CubePose(base.cx, base.cy, base.radius, base.angleDeg + dAng),
                    CubePose(base.cx, base.cy, base.radius, base.angleDeg - dAng),
                )
                for (candRaw in neighbors) {
                    val cand = clampPose(candRaw, w, h, minR, maxR) ?: continue
                    val s = scorePose(image, cand)
                    if (s > curScore + 0.003f) {
                        curScore = s
                        cur = cand
                        improved = true
                    }
                }
            }
        }
        return cur to curScore
    }

    private fun clampPose(pose: CubePose, w: Float, h: Float, minR: Float, maxR: Float): CubePose? {
        val r = pose.radius.coerceIn(minR, maxR)
        val ang = pose.angleDeg.coerceIn(-28f, 28f)
        val margin = r * 0.92f + 2f
        if (w <= margin * 2 || h <= margin * 2) return null
        val cx = pose.cx.coerceIn(margin, w - margin)
        val cy = pose.cy.coerceIn(margin, h - margin)
        return CubePose(cx, cy, r, ang)
    }

    /**
     * Scores how well `pose` aligns with an isometric 3-face Rubik's cube (0f..1f, or -1f on hard fail).
     */
    internal fun scorePose(image: RgbImage, pose: CubePose): Float {
        val rig = HexRig.fromPose(pose)
        val w = image.width.toFloat()
        val h = image.height.toFloat()
        for (v in rig.outer) {
            if (v.x < 2f || v.x >= w - 2f || v.y < 2f || v.y >= h - 2f) return -1f
        }

        // Estimate outer background color around the 6 vertices so oversized hexagons that swallow background are penalized
        val bgRs = IntArray(6)
        val bgGs = IntArray(6)
        val bgBs = IntArray(6)
        for (i in 0 until 6) {
            val v = rig.outer[i]
            val dx = v.x - rig.center.x
            val dy = v.y - rig.center.y
            val bx = (rig.center.x + dx * 1.18f).toInt().coerceIn(0, image.width - 1)
            val by = (rig.center.y + dy * 1.18f).toInt().coerceIn(0, image.height - 1)
            val bg = image.getPixelRgb(bx, by)
            bgRs[i] = (bg shr 16) and 0xFF
            bgGs[i] = (bg shr 8) and 0xFF
            bgBs[i] = bg and 0xFF
        }
        bgRs.sort(); bgGs.sort(); bgBs.sort()
        val bgRgb = (0xFF shl 24) or (bgRs[3] shl 16) or (bgGs[3] shl 8) or bgBs[3]

        val slots = arrayOf(RhombusSlot.TOP, RhombusSlot.RIGHT, RhombusSlot.LEFT)
        val centerLabs = Array(3) { LabColor(0.0, 0.0, 0.0) }
        val cellSpreads = DoubleArray(27)
        var vividCount = 0
        var nonBgCount = 0
        var seamDropSum = 0.0
        var seamSamples = 0
        var cellIdx = 0

        for (faceIdx in 0 until 3) {
            val quad = rig.rawQuad(slots[faceIdx])
            val hom = Homography3x3.fromUnitSquare(quad)

            for (r in 0 until 3) {
                for (c in 0 until 3) {
                    val cu = (c + 0.5f) / 3f
                    val cv = (r + 0.5f) / 3f
                    val d = 0.048f // ~14% inside cell core
                    val pts = arrayOf(
                        hom.project(cu, cv),
                        hom.project(cu - d, cv - d),
                        hom.project(cu + d, cv - d),
                        hom.project(cu - d, cv + d),
                        hom.project(cu + d, cv + d),
                    )
                    var sumR = 0; var sumG = 0; var sumB = 0
                    val rs = IntArray(5); val gs = IntArray(5); val bs = IntArray(5)
                    for (k in 0 until 5) {
                        val rgb = image.getPixelRgb(pts[k].x.toInt(), pts[k].y.toInt())
                        rs[k] = (rgb shr 16) and 0xFF
                        gs[k] = (rgb shr 8) and 0xFF
                        bs[k] = rgb and 0xFF
                        sumR += rs[k]; sumG += gs[k]; sumB += bs[k]
                    }
                    val avgR = sumR / 5.0
                    val avgG = sumG / 5.0
                    val avgB = sumB / 5.0
                    var spread = 0.0
                    for (k in 0 until 5) {
                        spread += sqrt(
                            (rs[k] - avgR) * (rs[k] - avgR) +
                                (gs[k] - avgG) * (gs[k] - avgG) +
                                (bs[k] - avgB) * (bs[k] - avgB),
                        )
                    }
                    cellSpreads[cellIdx++] = spread / 5.0

                    val avgRgb = (0xFF shl 24) or (avgR.toInt() shl 16) or (avgG.toInt() shl 8) or avgB.toInt()
                    if (rgbDiff(avgRgb, bgRgb) > 28.0) nonBgCount++

                    val cMax = max(avgR, max(avgG, avgB))
                    val cMin = min(avgR, min(avgG, avgB))
                    val chroma = cMax - cMin
                    val sat = if (cMax <= 1.0) 0.0 else chroma / cMax
                    if (sat > 0.38 && chroma > 45.0 && cMax > 85.0) vividCount++

                    if (r == 1 && c == 1) {
                        centerLabs[faceIdx] = ColorSpace.rgbToLab(avgRgb)
                    }
                }
            }

            // Sample subtle seam lines inside each face using a 3-point band around 1/3 and 2/3 for smooth hill-climbing
            for (linePos in floatArrayOf(1f / 3f, 2f / 3f)) {
                for (t in floatArrayOf(0.18f, 0.50f, 0.82f)) {
                    var minOnU = Double.MAX_VALUE
                    for (off in floatArrayOf(-0.014f, 0f, 0.014f)) {
                        val onU = hom.project(linePos + off, t)
                        val l = lum(image.getPixelRgb(onU.x.toInt(), onU.y.toInt()))
                        if (l < minOnU) minOnU = l
                    }
                    val sideU1 = hom.project(linePos - 0.055f, t)
                    val sideU2 = hom.project(linePos + 0.055f, t)
                    val lumSideU = (lum(image.getPixelRgb(sideU1.x.toInt(), sideU1.y.toInt())) +
                        lum(image.getPixelRgb(sideU2.x.toInt(), sideU2.y.toInt()))) * 0.5
                    seamDropSum += (lumSideU - minOnU).coerceAtLeast(0.0)
                    seamSamples++

                    var minOnV = Double.MAX_VALUE
                    for (off in floatArrayOf(-0.014f, 0f, 0.014f)) {
                        val onV = hom.project(t, linePos + off)
                        val l = lum(image.getPixelRgb(onV.x.toInt(), onV.y.toInt()))
                        if (l < minOnV) minOnV = l
                    }
                    val sideV1 = hom.project(t, linePos - 0.055f)
                    val sideV2 = hom.project(t, linePos + 0.055f)
                    val lumSideV = (lum(image.getPixelRgb(sideV1.x.toInt(), sideV1.y.toInt())) +
                        lum(image.getPixelRgb(sideV2.x.toInt(), sideV2.y.toInt()))) * 0.5
                    seamDropSum += (lumSideV - minOnV).coerceAtLeast(0.0)
                    seamSamples++
                }
            }
        }

        // Hard Gate: 3 face centers must be distinct (matching AutoCaptureAnalyzer >= 18.0)
        val d01 = ColorSpace.deltaE2000(centerLabs[0], centerLabs[1])
        val d02 = ColorSpace.deltaE2000(centerLabs[0], centerLabs[2])
        val d12 = ColorSpace.deltaE2000(centerLabs[1], centerLabs[2])
        val minCenterDiff = min(d01, min(d02, d12))
        if (minCenterDiff < 18.0) return -1f

        // Soft coverage cutoff (0.45) + smooth multiplier so slightly shifted seeds can climb cleanly
        val coverage = nonBgCount / 27.0
        if (coverage < 0.45) return -1f
        val coverageMult = 0.25 + 0.75 * coverage * sqrt(coverage)

        // Component 1: Intra-cell uniformity (weight 0.28)
        cellSpreads.sort()
        val medianSpread = cellSpreads[13]
        val meanSpread = cellSpreads.average()
        val uniformityScore = (1.0 - (medianSpread * 0.6 + meanSpread * 0.4) / 38.0).coerceIn(0.0, 1.0)

        // Component 2: Inner 3x3 seam line alignment (weight 0.24)
        val seamScore = ((seamDropSum / max(1, seamSamples)) / 48.0).coerceIn(0.0, 1.0)

        // Component 3: Inner Y-seam contrast between adjacent faces (weight 0.20)
        var yDiffSum = 0.0
        var yCount = 0
        for (edgeVertex in intArrayOf(1, 3, 5)) {
            val v = rig.outer[edgeVertex]
            val dx = v.x - rig.center.x
            val dy = v.y - rig.center.y
            val len = hypot(dx, dy).coerceAtLeast(1f)
            val nx = -dy / len
            val ny = dx / len
            val offset = pose.radius * 0.06f
            for (t in floatArrayOf(0.25f, 0.50f, 0.75f)) {
                val bx = rig.center.x + dx * t
                val by = rig.center.y + dy * t
                val pA = image.getPixelRgb((bx + nx * offset).toInt(), (by + ny * offset).toInt())
                val pB = image.getPixelRgb((bx - nx * offset).toInt(), (by - ny * offset).toInt())
                yDiffSum += rgbDiff(pA, pB)
                yCount++
            }
        }
        val ySeamScore = ((yDiffSum / max(1, yCount)) / 55.0).coerceIn(0.0, 1.0)

        // Component 4: Outer hexagon silhouette boundary contrast + tight enclosure (weight 0.30)
        // Rewards inside points being distinct from outer bg AND outside points matching outer bg (prevents 1-cubie shift!)
        var outDiffSum = 0.0
        var enclosureSum = 0.0
        var outCount = 0
        for (i in 0 until 6) {
            val a = rig.outer[i]
            val b = rig.outer[(i + 1) % 6]
            val mx = (a.x + b.x) / 2f
            val my = (a.y + b.y) / 2f
            val outX = mx - rig.center.x
            val outY = my - rig.center.y
            val len = hypot(outX, outY).coerceAtLeast(1f)
            val ux = outX / len
            val uy = outY / len
            for (t in floatArrayOf(0.25f, 0.50f, 0.75f)) {
                val ex = a.x + (b.x - a.x) * t
                val ey = a.y + (b.y - a.y) * t
                val inRgb = image.getPixelRgb((ex - ux * pose.radius * 0.08f).toInt(), (ey - uy * pose.radius * 0.08f).toInt())
                val outRgb = image.getPixelRgb((ex + ux * pose.radius * 0.10f).toInt(), (ey + uy * pose.radius * 0.10f).toInt())
                outDiffSum += rgbDiff(inRgb, outRgb)
                val inIsCube = if (rgbDiff(inRgb, bgRgb) > 22.0) 1.0 else 0.0
                val outIsBg = if (rgbDiff(outRgb, bgRgb) < 28.0) 1.0 else 0.0
                enclosureSum += (inIsCube * 0.5 + outIsBg * 0.5)
                outCount++
            }
        }
        val edgeContrast = ((outDiffSum / max(1, outCount)) / 55.0).coerceIn(0.0, 1.0)
        val enclosureScore = (enclosureSum / max(1, outCount)).coerceIn(0.0, 1.0)
        val outerScore = edgeContrast * 0.45 + enclosureScore * 0.55

        // Component 5: Multi-color coverage & vividness (weight 0.10)
        val vividScore = (vividCount / 14.0).coerceIn(0.0, 1.0)
        val colorScore = coverage * 0.55 + vividScore * 0.45

        val rawScore = uniformityScore * 0.24 +
            seamScore * 0.22 +
            ySeamScore * 0.14 +
            outerScore * 0.30 +
            colorScore * 0.10
        return (rawScore * coverageMult).toFloat()
    }

    private fun lum(rgb: Int): Double {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    private fun rgbDiff(c1: Int, c2: Int): Double {
        val dr = ((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF)
        val dg = ((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF)
        val db = (c1 and 0xFF) - (c2 and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toDouble())
    }
}
