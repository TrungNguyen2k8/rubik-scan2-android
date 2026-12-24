package com.rubikscan2.ui.solve

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rubikscan2.core.CubeEngine
import com.rubikscan2.core.CubeState
import com.rubikscan2.solver.SolveOutput
import com.rubikscan2.ui.components.Cube3DCanvas
import com.rubikscan2.ui.theme.BgObsidian
import com.rubikscan2.ui.theme.SignalRed
import com.rubikscan2.ui.theme.SolvedGreen
import com.rubikscan2.ui.theme.SolvedGreenBright
import com.rubikscan2.ui.theme.SurfaceSlate
import com.rubikscan2.ui.theme.TextMuted
import com.rubikscan2.ui.theme.TrophyGold

private data class SpeedOption(val label: String, val tps: Float)

private val SPEED_OPTIONS = listOf(
    SpeedOption("Chậm", 0.6f),
    SpeedOption("Vừa", 1.5f),
    SpeedOption("Nhanh", 4.0f),
    SpeedOption("16.98 TPS", 16.98f),
)

@Composable
fun SolvePlayerScreen(
    initialCube: CubeState,
    solution: SolveOutput,
    onRescan: () -> Unit,
) {
    val moves = solution.moves
    val statesByStep = remember(initialCube, moves) {
        val list = ArrayList<CubeState>(moves.size + 1)
        var cur = initialCube
        list.add(cur)
        for (m in moves) {
            cur = CubeEngine.applyMove(cur, m)
            list.add(cur)
        }
        list
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    var animProgress by remember { mutableFloatStateOf(0f) }
    var isPlaying by remember { mutableStateOf(false) }
    var targetTps by remember { mutableFloatStateOf(1.5f) }

    LaunchedEffect(isPlaying, currentIndex, targetTps) {
        if (!isPlaying || currentIndex >= moves.size) {
            if (currentIndex >= moves.size) isPlaying = false
            return@LaunchedEffect
        }
        val moveDurationSec = (1f / targetTps).coerceAtLeast(0.055f)
        var startNanos = -1L
        val startProgress = animProgress
        while (true) {
            val done = withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val elapsedSec = (frameNanos - startNanos) / 1_000_000_000f
                val p = (startProgress + elapsedSec / moveDurationSec).coerceIn(0f, 1f)
                animProgress = p
                p >= 1f
            }
            if (done) {
                currentIndex++
                animProgress = 0f
                break
            }
        }
    }

    val activeMove = if (currentIndex < moves.size) moves[currentIndex] else null
    val isFinished = currentIndex >= moves.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Lời giải Kociemba Tối ưu",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${solution.htm} bước HTM · tính trong ${solution.solveMs}ms",
                    color = SolvedGreenBright,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            OutlinedButton(onClick = onRescan) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Quét mới", fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(12.dp))

        // Interactive 3D Stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceSlate)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp)),
        ) {
            Cube3DCanvas(
                state = statesByStep[currentIndex.coerceIn(0, statesByStep.lastIndex)],
                activeMove = activeMove,
                moveProgress = animProgress,
                showArrow = activeMove != null,
            )

            // Step Counter Badge
            Surface(
                color = BgObsidian.copy(alpha = 0.85f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
            ) {
                Text(
                    text = if (isFinished) "HOÀN TẤT!" else "Bước ${currentIndex + 1} / ${moves.size}",
                    color = if (isFinished) SolvedGreenBright else Color.White,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // All-Moves Grid Card (zero horizontal scrolling)
        Surface(
            color = SurfaceSlate,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (isFinished) SolvedGreenBright.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f),
                    RoundedCornerShape(14.dp),
                ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Compact header row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isFinished) "Khối Rubik đã hoàn thành!" else "Toàn bộ nước đi (${moves.size})",
                        color = if (isFinished) SolvedGreenBright else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isFinished) SolvedGreen else SignalRed)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = activeMove?.raw ?: "✓",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // Body
                if (moves.isEmpty()) {
                    Text(
                        text = "Khối Rubik đã ở trạng thái giải sẵn.",
                        color = TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    )
                } else {
                    val columns = 7
                    val rows = moves.chunked(columns)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        rows.forEachIndexed { rowIndex, rowMoves ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                rowMoves.forEachIndexed { colIndex, move ->
                                    val idx = rowIndex * columns + colIndex
                                    val active = idx == currentIndex
                                    val done = idx < currentIndex
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    active -> SignalRed
                                                    done -> SolvedGreen.copy(alpha = 0.28f)
                                                    else -> BgObsidian.copy(alpha = 0.72f)
                                                },
                                            )
                                            .border(
                                                width = if (active) 1.5.dp else 1.dp,
                                                color = when {
                                                    active -> Color.White
                                                    done -> SolvedGreenBright.copy(alpha = 0.55f)
                                                    else -> Color.White.copy(alpha = 0.14f)
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                            )
                                            .clickable {
                                                isPlaying = false
                                                currentIndex = idx
                                                animProgress = 0f
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = move.raw,
                                            color = if (done) SolvedGreenBright else Color.White,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                repeat(columns - rowMoves.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Transport Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                isPlaying = false
                currentIndex = 0
                animProgress = 0f
            }) {
                Icon(Icons.Rounded.Replay, contentDescription = "Đặt lại", tint = Color.White)
            }
            IconButton(onClick = {
                isPlaying = false
                currentIndex = (currentIndex - 1).coerceAtLeast(0)
                animProgress = 0f
            }) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Lùi 1 bước", tint = Color.White)
            }
            Button(
                onClick = {
                    if (isFinished) {
                        currentIndex = 0
                        animProgress = 0f
                    }
                    isPlaying = !isPlaying
                },
                colors = ButtonDefaults.buttonColors(containerColor = SignalRed),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                )
                Spacer(Modifier.size(6.dp))
                Text(if (isPlaying) "Tạm dừng" else "Phát")
            }
            IconButton(onClick = {
                isPlaying = false
                currentIndex = (currentIndex + 1).coerceAtMost(moves.size)
                animProgress = 0f
            }) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Tiến 1 bước", tint = Color.White)
            }
        }

        Spacer(Modifier.height(8.dp))

        // Speed Presets (Slow -> Record 16.98 TPS)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SPEED_OPTIONS.forEach { opt ->
                val active = opt.tps == targetTps
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) TrophyGold.copy(alpha = 0.22f) else SurfaceSlate)
                        .border(1.dp, if (active) TrophyGold else Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                        .clickable { targetTps = opt.tps }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = opt.label,
                        color = if (active) TrophyGold else TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
