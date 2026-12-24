package com.rubikscan2

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rubikscan2.core.CubeEngine
import com.rubikscan2.core.CubeState
import com.rubikscan2.core.CubeValidator
import com.rubikscan2.core.Face
import com.rubikscan2.core.ValidationResult
import com.rubikscan2.solver.KociembaSolverService
import com.rubikscan2.solver.SolveOutput
import com.rubikscan2.updater.ApkUpdateInstaller
import com.rubikscan2.updater.DownloadState
import com.rubikscan2.updater.GithubUpdateChecker
import com.rubikscan2.updater.UpdateInfo
import com.rubikscan2.vision.ReconstructedCube
import com.rubikscan2.vision.SampledPatch
import com.rubikscan2.vision.SixFaceReconstructor
import com.rubikscan2.vision.SquareGridSampler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface AppScreen {
    data object Scan : AppScreen
    data class Verify(
        val faceletString: String,
        val validation: ValidationResult,
        val autoRepairedIndices: Set<Int>,
        val lowConfidenceIndices: Set<Int>,
    ) : AppScreen

    data class Solve(
        val initialCube: CubeState,
        val solution: SolveOutput,
    ) : AppScreen
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val solver = KociembaSolverService()
    private val prefs = application.getSharedPreferences("rubikscan2_prefs", Context.MODE_PRIVATE)

    private val _screen = MutableStateFlow<AppScreen>(AppScreen.Scan)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _isSolving = MutableStateFlow(false)
    val isSolving: StateFlow<Boolean> = _isSolving.asStateFlow()

    private val _solveError = MutableStateFlow<String?>(null)
    val solveError: StateFlow<String?> = _solveError.asStateFlow()

    private val _availableUpdate = MutableStateFlow<UpdateInfo?>(null)
    val availableUpdate: StateFlow<UpdateInfo?> = _availableUpdate.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _updateToast = MutableStateFlow<String?>(null)
    val updateToast: StateFlow<String?> = _updateToast.asStateFlow()

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    init {
        viewModelScope.launch {
            solver.preload()
        }
        checkUpdatesIfDue(force = false)
    }

    fun onSixFacesCaptured(captured: Map<Face, List<SampledPatch>>) {
        val recon: ReconstructedCube = SixFaceReconstructor.reconstruct(captured)
        _solveError.value = null
        _screen.value = AppScreen.Verify(
            faceletString = recon.faceletString,
            validation = recon.validation,
            autoRepairedIndices = recon.autoRepairedIndices,
            lowConfidenceIndices = recon.lowConfidenceIndices,
        )
    }

    fun onStickerEdited(index: Int, newFaceChar: Char) {
        val current = _screen.value as? AppScreen.Verify ?: return
        if (index !in 0..53) return
        val chars = current.faceletString.toCharArray()
        chars[index] = newFaceChar
        val updated = chars.concatToString()
        _solveError.value = null
        _screen.value = current.copy(
            faceletString = updated,
            validation = CubeValidator.validate(updated),
        )
    }

    fun onRotateFaceCw(face: Face) {
        val current = _screen.value as? AppScreen.Verify ?: return
        val updated = SquareGridSampler.rotateFaceCharsCw90(current.faceletString, face)
        _solveError.value = null
        _screen.value = current.copy(
            faceletString = updated,
            validation = CubeValidator.validate(updated),
        )
    }

    fun solveCurrentCube() {
        val current = _screen.value as? AppScreen.Verify ?: return
        if (current.validation !is ValidationResult.Valid || _isSolving.value) return

        viewModelScope.launch {
            _isSolving.value = true
            _solveError.value = null
            val res = solver.solve(current.faceletString)
            _isSolving.value = false
            res.onSuccess { output ->
                val cube = CubeEngine.fromFaceletString(current.faceletString)
                _screen.value = AppScreen.Solve(cube, output)
            }.onFailure { err ->
                _solveError.value = err.message ?: "Lỗi không xác định khi giải Rubik."
            }
        }
    }

    fun returnToScan() {
        _solveError.value = null
        _screen.value = AppScreen.Scan
    }

    fun checkUpdatesManually() {
        val existing = _availableUpdate.value
        if (existing != null) {
            _showUpdateDialog.value = true
            return
        }
        checkUpdatesIfDue(force = true)
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun consumeToast() {
        _updateToast.value = null
    }

    private fun checkUpdatesIfDue(force: Boolean) {
        val lastCheck = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < UPDATE_CHECK_INTERVAL_MS) return

        viewModelScope.launch {
            val result = GithubUpdateChecker.checkForUpdate(
                repo = BuildConfig.GITHUB_REPO,
                currentVersion = BuildConfig.VERSION_NAME,
            )
            prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, now).apply()
            result.onSuccess { info ->
                _availableUpdate.value = info
                if (info != null) {
                    _showUpdateDialog.value = true
                } else if (force) {
                    _updateToast.value = "Bạn đang dùng phiên bản mới nhất (v${BuildConfig.VERSION_NAME})."
                }
            }.onFailure { err ->
                if (force) {
                    _updateToast.value = "Không kiểm tra được cập nhật: ${err.message ?: "Lỗi mạng"}"
                }
            }
        }
    }

    fun startUpdateDownload() {
        val info = _availableUpdate.value ?: return
        viewModelScope.launch {
            ApkUpdateInstaller.downloadAndVerify(getApplication(), info).collect { state ->
                _downloadState.value = state
            }
        }
    }

    fun openInstallPermissionSettings() {
        ApkUpdateInstaller.launchInstallPermissionSettings(getApplication())
    }

    fun recheckInstallPermission() {
        val cur = _downloadState.value
        if (cur is DownloadState.NeedsInstallPermission && ApkUpdateInstaller.canInstallPackages(getApplication())) {
            _downloadState.value = DownloadState.ReadyToInstall(cur.apkFile)
        }
    }

    fun installDownloadedApk(apkFile: File) {
        ApkUpdateInstaller.launchApkInstaller(getApplication(), apkFile)
    }

    companion object {
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"
        private const val UPDATE_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    }
}
