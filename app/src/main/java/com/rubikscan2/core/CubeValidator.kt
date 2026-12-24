package com.rubikscan2.core

enum class InvalidReason {
    BAD_LENGTH_OR_CHAR,
    BAD_CENTER,
    STICKER_COUNT,
    UNKNOWN_PIECE,
    DUPLICATE_PIECE,
    CORNER_TWIST,
    EDGE_FLIP,
    PARITY_ERROR,
}

sealed interface ValidationResult {
    data class Valid(val faceletString: String) : ValidationResult
    data class Invalid(
        val reason: InvalidReason,
        val detailVi: String,
        val badIndices: Set<Int> = emptySet(),
    ) : ValidationResult
}

object CubeValidator {
    private val VALID_CHARS = setOf('U', 'R', 'F', 'D', 'L', 'B')

    private val CENTER_INDICES = mapOf(
        4 to 'U',
        13 to 'R',
        22 to 'F',
        31 to 'D',
        40 to 'L',
        49 to 'B',
    )

    val CORNER_FACELETS: Array<IntArray> = arrayOf(
        intArrayOf(8, 9, 20),   // URF
        intArrayOf(6, 18, 38),  // UFL
        intArrayOf(0, 36, 47),  // ULB
        intArrayOf(2, 45, 11),  // UBR
        intArrayOf(29, 26, 15), // DFR
        intArrayOf(27, 44, 24), // DLF
        intArrayOf(33, 53, 42), // DBL
        intArrayOf(35, 17, 51), // DRB
    )

    private val CORNER_COLORS: Array<String> = arrayOf(
        "URF", "UFL", "ULB", "UBR", "DFR", "DLF", "DBL", "DRB",
    )

    val EDGE_FACELETS: Array<IntArray> = arrayOf(
        intArrayOf(5, 10),  // UR
        intArrayOf(7, 19),  // UF
        intArrayOf(3, 37),  // UL
        intArrayOf(1, 46),  // UB
        intArrayOf(32, 16), // DR
        intArrayOf(28, 25), // DF
        intArrayOf(30, 43), // DL
        intArrayOf(34, 52), // DB
        intArrayOf(23, 12), // FR
        intArrayOf(21, 41), // FL
        intArrayOf(50, 39), // BL
        intArrayOf(48, 14), // BR
    )

    private val EDGE_COLORS: Array<String> = arrayOf(
        "UR", "UF", "UL", "UB", "DR", "DF", "DL", "DB", "FR", "FL", "BL", "BR",
    )

    fun validate(facelets: String): ValidationResult {
        if (facelets.length != 54) {
            return ValidationResult.Invalid(
                InvalidReason.BAD_LENGTH_OR_CHAR,
                "Chuỗi trạng thái cần đúng 54 ô màu (hiện có ${facelets.length}).",
            )
        }

        val counts = mutableMapOf('U' to 0, 'R' to 0, 'F' to 0, 'D' to 0, 'L' to 0, 'B' to 0)
        for (i in 0 until 54) {
            val ch = facelets[i]
            if (ch !in VALID_CHARS) {
                return ValidationResult.Invalid(
                    InvalidReason.BAD_LENGTH_OR_CHAR,
                    "Ký tự màu không hợp lệ '$ch' tại ô #$i.",
                    setOf(i),
                )
            }
            counts[ch] = counts.getValue(ch) + 1
        }

        for ((idx, expected) in CENTER_INDICES) {
            if (facelets[idx] != expected) {
                return ValidationResult.Invalid(
                    InvalidReason.BAD_CENTER,
                    "Ô tâm #$idx phải khớp mặt $expected.",
                    setOf(idx),
                )
            }
        }

        val badCounts = counts.filterValues { it != 9 }
        if (badCounts.isNotEmpty()) {
            val desc = badCounts.entries.joinToString(", ") { "${it.key}=${it.value}" }
            return ValidationResult.Invalid(
                InvalidReason.STICKER_COUNT,
                "Mỗi màu phải xuất hiện đúng 9 ô (lệch: $desc).",
            )
        }

        // Corners: existence, uniqueness, twist sum mod 3 == 0
        val cp = IntArray(8) { -1 }
        val co = IntArray(8)
        for (slot in 0 until 8) {
            val idxs = CORNER_FACELETS[slot]
            val c0 = facelets[idxs[0]]
            val c1 = facelets[idxs[1]]
            val c2 = facelets[idxs[2]]
            var matched = false
            for (piece in 0 until 8) {
                val target = CORNER_COLORS[piece]
                for (ori in 0 until 3) {
                    if (
                        c0 == target[ori] &&
                        c1 == target[(ori + 1) % 3] &&
                        c2 == target[(ori + 2) % 3]
                    ) {
                        cp[slot] = piece
                        // Orientation uses U/D sticker relative position in piece
                        co[slot] = (3 - ori) % 3
                        matched = true
                        break
                    }
                }
                if (matched) break
            }
            if (!matched) {
                return ValidationResult.Invalid(
                    InvalidReason.UNKNOWN_PIECE,
                    "Phát hiện viên góc không tồn tại ($c0-$c1-$c2).",
                    idxs.toSet(),
                )
            }
        }

        if (cp.toSet().size != 8) {
            val dupes = mutableSetOf<Int>()
            val seen = mutableMapOf<Int, Int>()
            for (slot in 0 until 8) {
                val prev = seen.put(cp[slot], slot)
                if (prev != null) {
                    dupes.addAll(CORNER_FACELETS[prev].toList())
                    dupes.addAll(CORNER_FACELETS[slot].toList())
                }
            }
            return ValidationResult.Invalid(
                InvalidReason.DUPLICATE_PIECE,
                "Có 2 viên góc bị nhận diện trùng màu.",
                dupes,
            )
        }

        // Edges: existence, uniqueness, flip sum mod 2 == 0
        val ep = IntArray(12) { -1 }
        val eo = IntArray(12)
        for (slot in 0 until 12) {
            val idxs = EDGE_FACELETS[slot]
            val c0 = facelets[idxs[0]]
            val c1 = facelets[idxs[1]]
            var matched = false
            for (piece in 0 until 12) {
                val target = EDGE_COLORS[piece]
                if (c0 == target[0] && c1 == target[1]) {
                    ep[slot] = piece
                    eo[slot] = 0
                    matched = true
                    break
                } else if (c0 == target[1] && c1 == target[0]) {
                    ep[slot] = piece
                    eo[slot] = 1
                    matched = true
                    break
                }
            }
            if (!matched) {
                return ValidationResult.Invalid(
                    InvalidReason.UNKNOWN_PIECE,
                    "Phát hiện viên cạnh không tồn tại ($c0-$c1).",
                    idxs.toSet(),
                )
            }
        }

        if (ep.toSet().size != 12) {
            val dupes = mutableSetOf<Int>()
            val seen = mutableMapOf<Int, Int>()
            for (slot in 0 until 12) {
                val prev = seen.put(ep[slot], slot)
                if (prev != null) {
                    dupes.addAll(EDGE_FACELETS[prev].toList())
                    dupes.addAll(EDGE_FACELETS[slot].toList())
                }
            }
            return ValidationResult.Invalid(
                InvalidReason.DUPLICATE_PIECE,
                "Có 2 viên cạnh bị nhận diện trùng màu.",
                dupes,
            )
        }

        if (co.sum() % 3 != 0) {
            return ValidationResult.Invalid(
                InvalidReason.CORNER_TWIST,
                "Lỗi xoắn góc (có 1 góc bị nhận nhầm hướng màu).",
                CORNER_FACELETS.flatMap { it.toList() }.toSet(),
            )
        }

        if (eo.sum() % 2 != 0) {
            return ValidationResult.Invalid(
                InvalidReason.EDGE_FLIP,
                "Lỗi lật cạnh (có 1 cạnh bị nhận nhầm hướng màu).",
                EDGE_FACELETS.flatMap { it.toList() }.toSet(),
            )
        }

        if (parity(cp) != parity(ep)) {
            return ValidationResult.Invalid(
                InvalidReason.PARITY_ERROR,
                "Lỗi chẵn lẻ (có 2 ô góc hoặc 2 ô cạnh bị tráo màu).",
            )
        }

        return ValidationResult.Valid(facelets)
    }

    private fun parity(perm: IntArray): Int {
        var inv = 0
        for (i in perm.indices) {
            for (j in i + 1 until perm.size) {
                if (perm[i] > perm[j]) inv++
            }
        }
        return inv and 1
    }
}
