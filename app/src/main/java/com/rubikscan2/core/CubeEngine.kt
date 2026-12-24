package com.rubikscan2.core

object CubeEngine {
    private val MOVE_REGEX = Regex("^([UDRLFB])(2'|'2|2|3|')?$")

    private val FACE_NORMALS: Map<Face, Triple<Int, Int, Int>> = mapOf(
        Face.U to Triple(0, 1, 0),
        Face.D to Triple(0, -1, 0),
        Face.R to Triple(1, 0, 0),
        Face.L to Triple(-1, 0, 0),
        Face.F to Triple(0, 0, 1),
        Face.B to Triple(0, 0, -1),
    )

    private fun normalToFace(x: Int, y: Int, z: Int): Face = when {
        y == 1 -> Face.U
        y == -1 -> Face.D
        x == 1 -> Face.R
        x == -1 -> Face.L
        z == 1 -> Face.F
        else -> Face.B
    }

    private fun rotateVec90(x: Int, y: Int, z: Int, axis: Axis, dir: Int): Triple<Int, Int, Int> =
        when (axis) {
            Axis.X -> if (dir > 0) Triple(x, -z, y) else Triple(x, z, -y)
            Axis.Y -> if (dir > 0) Triple(z, y, -x) else Triple(-z, y, x)
            Axis.Z -> if (dir > 0) Triple(-y, x, z) else Triple(y, -x, z)
        }

    fun createSolvedCube(): CubeState {
        val cubies = ArrayList<Cubie>(27)
        var id = 0
        for (x in -1..1) {
            for (y in -1..1) {
                for (z in -1..1) {
                    val stickers = mutableMapOf<Face, StickerColor>()
                    if (y == 1) stickers[Face.U] = StickerColor.W
                    if (y == -1) stickers[Face.D] = StickerColor.Y
                    if (z == 1) stickers[Face.F] = StickerColor.G
                    if (z == -1) stickers[Face.B] = StickerColor.B
                    if (x == 1) stickers[Face.R] = StickerColor.R
                    if (x == -1) stickers[Face.L] = StickerColor.O
                    cubies.add(Cubie(id++, x, y, z, stickers))
                }
            }
        }
        return CubeState(cubies)
    }

    fun parseMove(rawToken: String): ParsedMove {
        val token = rawToken.trim().replace('’', '\'')
        val match = MOVE_REGEX.matchEntire(token)
            ?: throw IllegalArgumentException("Ký hiệu bước xoay không hợp lệ: \"$rawToken\"")

        val face = Face.fromChar(match.groupValues[1][0])
        val suffix = match.groupValues[2]

        val (axis, layer, cwSign) = when (face) {
            Face.U -> Triple(Axis.Y, 1, -1)
            Face.D -> Triple(Axis.Y, -1, 1)
            Face.R -> Triple(Axis.X, 1, -1)
            Face.L -> Triple(Axis.X, -1, 1)
            Face.F -> Triple(Axis.Z, 1, -1)
            Face.B -> Triple(Axis.Z, -1, 1)
        }

        val (turnFactor, desc) = when (suffix) {
            "" -> 1 to "Xoay mặt ${face.labelVi} theo chiều kim đồng hồ 90°"
            "'", "3" -> -1 to "Xoay mặt ${face.labelVi} ngược chiều kim đồng hồ 90°"
            "2" -> 2 to "Xoay mặt ${face.labelVi} 180° (nửa vòng)"
            "2'", "'2" -> -2 to "Xoay mặt ${face.labelVi} 180° (nửa vòng)"
            else -> throw IllegalArgumentException("Hậu tố không hợp lệ: $suffix")
        }

        return ParsedMove(
            raw = token,
            face = face,
            axis = axis,
            layer = layer,
            quarterTurns = cwSign * turnFactor,
            descriptionVi = desc,
        )
    }

    fun parseAlgorithm(alg: String): List<ParsedMove> {
        val cleaned = alg.trim()
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split(Regex("\\s+")).map { parseMove(it) }
    }

    fun applyMove(state: CubeState, move: ParsedMove): CubeState {
        val turns = kotlin.math.abs(move.quarterTurns)
        val dir = if (move.quarterTurns > 0) 1 else -1

        val next = state.cubies.map { c ->
            val coord = when (move.axis) {
                Axis.X -> c.x
                Axis.Y -> c.y
                Axis.Z -> c.z
            }
            if (coord != move.layer) {
                c
            } else {
                var x = c.x
                var y = c.y
                var z = c.z
                var stickers = c.stickers
                repeat(turns) {
                    val p = rotateVec90(x, y, z, move.axis, dir)
                    x = p.first
                    y = p.second
                    z = p.third
                    val rotated = HashMap<Face, StickerColor>(stickers.size)
                    for ((f, color) in stickers) {
                        val n = FACE_NORMALS.getValue(f)
                        val rn = rotateVec90(n.first, n.second, n.third, move.axis, dir)
                        rotated[normalToFace(rn.first, rn.second, rn.third)] = color
                    }
                    stickers = rotated
                }
                Cubie(c.id, x, y, z, stickers)
            }
        }
        return CubeState(next)
    }

    fun applyAlgorithm(state: CubeState, alg: String): CubeState =
        applyAlgorithm(state, parseAlgorithm(alg))

    fun applyAlgorithm(state: CubeState, moves: List<ParsedMove>): CubeState {
        var cur = state
        for (m in moves) {
            cur = applyMove(cur, m)
        }
        return cur
    }

    private fun cubieAt(state: CubeState, x: Int, y: Int, z: Int): Cubie =
        state.cubies.first { it.x == x && it.y == y && it.z == z }

    fun isSolved(state: CubeState): Boolean {
        val centers = listOf(
            Face.U to Triple(0, 1, 0),
            Face.D to Triple(0, -1, 0),
            Face.F to Triple(0, 0, 1),
            Face.B to Triple(0, 0, -1),
            Face.R to Triple(1, 0, 0),
            Face.L to Triple(-1, 0, 0),
        )
        for ((face, pos) in centers) {
            val centerColor = cubieAt(state, pos.first, pos.second, pos.third).stickers[face]
                ?: return false
            for (c in state.cubies) {
                val s = c.stickers[face]
                if (s != null && s != centerColor) return false
            }
        }
        return true
    }

    /**
     * Emits 54-char URFDLB facelet string mapped relative to current 6 center colors.
     */
    fun toFaceletString(state: CubeState): String {
        val colorToFace = mapOf(
            cubieAt(state, 0, 1, 0).stickers.getValue(Face.U) to 'U',
            cubieAt(state, 1, 0, 0).stickers.getValue(Face.R) to 'R',
            cubieAt(state, 0, 0, 1).stickers.getValue(Face.F) to 'F',
            cubieAt(state, 0, -1, 0).stickers.getValue(Face.D) to 'D',
            cubieAt(state, -1, 0, 0).stickers.getValue(Face.L) to 'L',
            cubieAt(state, 0, 0, -1).stickers.getValue(Face.B) to 'B',
        )

        val sb = StringBuilder(54)
        // U (y=1): z=-1..1, x=-1..1
        for (z in -1..1) for (x in -1..1) sb.append(colorToFace.getValue(cubieAt(state, x, 1, z).stickers.getValue(Face.U)))
        // R (x=1): y=1..-1, z=1..-1
        for (y in 1 downTo -1) for (z in 1 downTo -1) sb.append(colorToFace.getValue(cubieAt(state, 1, y, z).stickers.getValue(Face.R)))
        // F (z=1): y=1..-1, x=-1..1
        for (y in 1 downTo -1) for (x in -1..1) sb.append(colorToFace.getValue(cubieAt(state, x, y, 1).stickers.getValue(Face.F)))
        // D (y=-1): z=1..-1, x=-1..1
        for (z in 1 downTo -1) for (x in -1..1) sb.append(colorToFace.getValue(cubieAt(state, x, -1, z).stickers.getValue(Face.D)))
        // L (x=-1): y=1..-1, z=-1..1
        for (y in 1 downTo -1) for (z in -1..1) sb.append(colorToFace.getValue(cubieAt(state, -1, y, z).stickers.getValue(Face.L)))
        // B (z=-1): y=1..-1, x=1..-1
        for (y in 1 downTo -1) for (x in 1 downTo -1) sb.append(colorToFace.getValue(cubieAt(state, x, y, -1).stickers.getValue(Face.B)))
        return sb.toString()
    }

    /**
     * Builds a CubeState directly from a 54-char URFDLB facelet string using standard color mapping
     * (or an explicit face->color map matching the captured center colors).
     */
    fun fromFaceletString(
        facelets: String,
        faceColors: Map<Face, StickerColor> = Face.ORDERED.associateWith { StickerColor.forFace(it) },
    ): CubeState {
        require(facelets.length == 54) { "Expected 54 facelets, got ${facelets.length}" }
        val grid = Array(27) { mutableMapOf<Face, StickerColor>() }
        fun idx(x: Int, y: Int, z: Int): Int = (x + 1) * 9 + (y + 1) * 3 + (z + 1)
        fun colorOf(ch: Char): StickerColor = faceColors.getValue(Face.fromChar(ch))

        var p = 0
        for (z in -1..1) for (x in -1..1) grid[idx(x, 1, z)][Face.U] = colorOf(facelets[p++])
        for (y in 1 downTo -1) for (z in 1 downTo -1) grid[idx(1, y, z)][Face.R] = colorOf(facelets[p++])
        for (y in 1 downTo -1) for (x in -1..1) grid[idx(x, y, 1)][Face.F] = colorOf(facelets[p++])
        for (z in 1 downTo -1) for (x in -1..1) grid[idx(x, -1, z)][Face.D] = colorOf(facelets[p++])
        for (y in 1 downTo -1) for (z in -1..1) grid[idx(-1, y, z)][Face.L] = colorOf(facelets[p++])
        for (y in 1 downTo -1) for (x in 1 downTo -1) grid[idx(x, y, -1)][Face.B] = colorOf(facelets[p++])

        val cubies = ArrayList<Cubie>(27)
        var id = 0
        for (x in -1..1) {
            for (y in -1..1) {
                for (z in -1..1) {
                    cubies.add(Cubie(id++, x, y, z, grid[idx(x, y, z)]))
                }
            }
        }
        return CubeState(cubies)
    }
}
