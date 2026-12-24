package com.rubikscan2.core

enum class Face(val char: Char, val labelVi: String) {
    U('U', "Trên"),
    R('R', "Phải"),
    F('F', "Trước"),
    D('D', "Dưới"),
    L('L', "Trái"),
    B('B', "Sau");

    companion object {
        val ORDERED: List<Face> = listOf(U, R, F, D, L, B)

        fun fromChar(c: Char): Face =
            entries.firstOrNull { it.char == c }
                ?: throw IllegalArgumentException("Invalid face char: $c")
    }
}

enum class StickerColor(
    val code: Char,
    val labelVi: String,
    val argb: Long,
    val defaultFace: Face,
) {
    W('W', "Trắng", 0xFFF8FAFC, Face.U),
    R('R', "Đỏ", 0xFFDC2626, Face.R),
    G('G', "Xanh lá", 0xFF16A34A, Face.F),
    Y('Y', "Vàng", 0xFFFACC15, Face.D),
    O('O', "Cam", 0xFFF97316, Face.L),
    B('B', "Xanh dương", 0xFF2563EB, Face.B);

    companion object {
        fun forFace(face: Face): StickerColor = entries.first { it.defaultFace == face }
    }
}

enum class Axis { X, Y, Z }

data class ParsedMove(
    val raw: String,
    val face: Face,
    val axis: Axis,
    val layer: Int,
    val quarterTurns: Int,
    val descriptionVi: String,
)

data class Cubie(
    val id: Int,
    val x: Int,
    val y: Int,
    val z: Int,
    val stickers: Map<Face, StickerColor>,
)

data class CubeState(val cubies: List<Cubie>)
