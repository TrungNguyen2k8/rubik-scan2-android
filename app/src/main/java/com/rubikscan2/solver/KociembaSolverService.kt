package com.rubikscan2.solver

import com.rubikscan2.core.CubeEngine
import com.rubikscan2.core.ParsedMove
import cs.min2phase.Search
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SolveOutput(
    val algorithm: String,
    val moves: List<ParsedMove>,
    val htm: Int,
    val solveMs: Long,
)

class KociembaSolverService {
    private val initMutex = Mutex()
    private val searchMutex = Mutex()

    suspend fun preload() = withContext(Dispatchers.Default) {
        initMutex.withLock {
            if (!Search.isInited()) {
                Search.init()
            }
        }
    }

    suspend fun solve(
        faceletString: String,
        maxDepth: Int = 21,
        maxProbes: Long = 100_000_000L,
        minProbes: Long = 1_000L,
    ): Result<SolveOutput> = withContext(Dispatchers.Default) {
        runCatching {
            preload()
            if (faceletString == SOLVED_FACELETS) {
                return@runCatching SolveOutput("", emptyList(), 0, 0L)
            }

            val startNs = System.nanoTime()
            val raw = searchMutex.withLock {
                Search().solution(faceletString, maxDepth, maxProbes, minProbes, 0)
            }.trim()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

            if (raw.startsWith("Error")) {
                throw IllegalStateException(translateError(raw))
            }

            val moves = CubeEngine.parseAlgorithm(raw)
            SolveOutput(
                algorithm = moves.joinToString(" ") { it.raw },
                moves = moves,
                htm = moves.size,
                solveMs = elapsedMs,
            )
        }
    }

    private fun translateError(code: String): String = when (code) {
        "Error 1" -> "Mỗi màu chưa đủ đúng 9 ô (kiểm tra lại màu vừa quét)."
        "Error 2" -> "Không tìm thấy đủ 12 viên cạnh duy nhất."
        "Error 3" -> "Lỗi lật cạnh (có 1 cạnh bị nhận nhầm màu)."
        "Error 4" -> "Không tìm thấy đủ 8 viên góc duy nhất."
        "Error 5" -> "Lỗi xoắn góc (có 1 góc bị nhận nhầm màu)."
        "Error 6" -> "Lỗi chẵn lẻ hoán vị góc/cạnh (kiểm tra 2 ô màu gần nhau)."
        "Error 7" -> "Không tìm thấy lời giải trong giới hạn $DEFAULT_DEPTH bước."
        "Error 8" -> "Hết giới hạn thời gian tìm kiếm Kociemba."
        else -> "Không thể giải trạng thái này ($code)."
    }

    companion object {
        const val SOLVED_FACELETS = "UUUUUUUUURRRRRRRRRFFFFFFFFFDDDDDDDDDLLLLLLLLLBBBBBBBBB"
        private const val DEFAULT_DEPTH = 21
    }
}
