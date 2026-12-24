package com.rubikscan2.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rubikscan2.core.CubeEngine
import com.rubikscan2.core.Face
import com.rubikscan2.core.StickerColor
import com.rubikscan2.core.ValidationResult
import com.rubikscan2.ui.components.Cube3DCanvas
import com.rubikscan2.ui.theme.BgObsidian
import com.rubikscan2.ui.theme.SignalRed
import com.rubikscan2.ui.theme.SolvedGreen
import com.rubikscan2.ui.theme.SolvedGreenBright
import com.rubikscan2.ui.theme.SurfaceElevated
import com.rubikscan2.ui.theme.SurfaceSlate
import com.rubikscan2.ui.theme.TextMuted
import com.rubikscan2.ui.theme.TrophyGold

@Composable
fun CubeVerifyScreen(
    faceletString: String,
    validation: ValidationResult,
    autoRepairedIndices: Set<Int>,
    lowConfidenceIndices: Set<Int>,
    isSolving: Boolean,
    solveError: String?,
    onStickerEdited: (index: Int, newFaceChar: Char) -> Unit,
    onRotateFaceCw: (Face) -> Unit = {},
    onSolve: () -> Unit,
    onRescan: () -> Unit,
) {
    var selectedStickerIdx by remember { mutableIntStateOf(-1) }
    val centers = remember { setOf(4, 13, 22, 31, 40, 49) }
    val selectedFace = if (selectedStickerIdx in 0..53) Face.ORDERED[selectedStickerIdx / 9] else null

    val previewCube = remember(faceletString) {
        runCatching { CubeEngine.fromFaceletString(faceletString) }
            .getOrElse { CubeEngine.createSolvedCube() }
    }

    val isValid = validation is ValidationResult.Valid

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "Xác nhận trạng thái 54 ô",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Chạm 1 ô để sửa màu hoặc xoay mặt 90°, sau đó bấm Giải tối ưu.",
            color = TextMuted,
            fontSize = 12.sp,
        )

        Spacer(Modifier.height(12.dp))

        // Validation Status Banner
        Surface(
            color = if (isValid) SolvedGreen.copy(alpha = 0.16f) else SignalRed.copy(alpha = 0.18f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (isValid) SolvedGreenBright.copy(alpha = 0.5f) else SignalRed.copy(alpha = 0.6f),
                    RoundedCornerShape(12.dp),
                ),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isValid) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (isValid) SolvedGreenBright else Color(0xFFFCA5A5),
                )
                Column {
                    Text(
                        text = if (isValid) "Hợp lệ 6/6 bất biến Rubik" else "Cần kiểm tra màu",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when (validation) {
                            is ValidationResult.Valid ->
                                if (autoRepairedIndices.isNotEmpty()) {
                                    "Đã tự sửa ${autoRepairedIndices.size} ô viền vàng để khớp quy luật Rubik."
                                } else {
                                    "Đã sẵn sàng chạy Kociemba Two-Phase (≤ 21 bước)."
                                }
                            is ValidationResult.Invalid -> validation.detailVi
                        },
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        if (autoRepairedIndices.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = TrophyGold, modifier = Modifier.size(16.dp))
                Text(
                    text = "Các ô có viền vàng là ô vừa tự hiệu chỉnh hoặc độ tin cậy thấp.",
                    color = TrophyGold,
                    fontSize = 11.sp,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Interactive 3D Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceSlate)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp)),
        ) {
            Cube3DCanvas(state = previewCube, showArrow = false)
        }

        Spacer(Modifier.height(12.dp))

        // 6-Face Flat Net Editor (standard cross layout)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceSlate)
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FaceNetRow(listOf(null, Face.U, null, null), faceletString, selectedStickerIdx, autoRepairedIndices + lowConfidenceIndices) {
                selectedStickerIdx = it
            }
            Spacer(Modifier.height(6.dp))
            FaceNetRow(listOf(Face.L, Face.F, Face.R, Face.B), faceletString, selectedStickerIdx, autoRepairedIndices + lowConfidenceIndices) {
                selectedStickerIdx = it
            }
            Spacer(Modifier.height(6.dp))
            FaceNetRow(listOf(null, Face.D, null, null), faceletString, selectedStickerIdx, autoRepairedIndices + lowConfidenceIndices) {
                selectedStickerIdx = it
            }
        }

        Spacer(Modifier.height(10.dp))

        // Compact single-face 90° CW rotation control for selected face
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectedFace != null) {
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .border(1.dp, TrophyGold.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        .clickable { onRotateFaceCw(selectedFace) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                            contentDescription = "Xoay mặt 90° theo chiều kim đồng hồ",
                            tint = TrophyGold,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Xoay mặt ${selectedFace.labelVi} 90°",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else {
                Text(
                    text = "Chạm 1 ô để sửa màu hoặc xoay mặt 90°",
                    color = TextMuted,
                    fontSize = 11.sp,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Quick 6-color Palette Editor
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Face.ORDERED.forEach { f ->
                val color = StickerColor.forFace(f)
                val enabled = selectedStickerIdx !in centers && selectedStickerIdx in 0..53
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(color.argb).copy(alpha = if (enabled) 1f else 0.4f))
                        .border(2.dp, Color.White.copy(alpha = if (enabled) 0.9f else 0.25f), CircleShape)
                        .clickable(enabled = enabled) {
                            onStickerEdited(selectedStickerIdx, f.char)
                        },
                )
            }
        }

        if (solveError != null) {
            Spacer(Modifier.height(10.dp))
            Text(solveError, color = Color(0xFFFCA5A5), fontSize = 12.sp)
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onRescan,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("Quét lại")
            }

            Button(
                onClick = onSolve,
                enabled = isValid && !isSolving,
                colors = ButtonDefaults.buttonColors(containerColor = SolvedGreen),
                modifier = Modifier.weight(1.4f).height(48.dp),
            ) {
                if (isSolving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text("Giải tối ưu ngay", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun FaceNetRow(
    faces: List<Face?>,
    facelets: String,
    selectedIdx: Int,
    flagged: Set<Int>,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (face in faces) {
            if (face == null) {
                Spacer(modifier = Modifier.weight(1f))
            } else {
                val baseOffset = Face.ORDERED.indexOf(face) * 9
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (r in 0 until 3) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (c in 0 until 3) {
                                val idx = baseOffset + r * 3 + c
                                val faceChar = facelets.getOrElse(idx) { face.char }
                                val sticker = StickerColor.forFace(Face.fromChar(faceChar))
                                val isSel = idx == selectedIdx
                                val isFlag = idx in flagged

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(sticker.argb))
                                        .border(
                                            width = if (isSel || isFlag) 2.5.dp else 0.5.dp,
                                            color = when {
                                                isSel -> Color.White
                                                isFlag -> TrophyGold
                                                else -> Color(0xFF0F172A)
                                            },
                                            shape = RoundedCornerShape(4.dp),
                                        )
                                        .clickable { onSelect(idx) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
