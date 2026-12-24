package com.rubikscan2

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.rubikscan2.ui.camera.SixFaceScanScreen
import com.rubikscan2.ui.review.CubeVerifyScreen
import com.rubikscan2.ui.solve.SolvePlayerScreen
import com.rubikscan2.ui.theme.RubikScanTheme
import com.rubikscan2.ui.updater.UpdateDialog
import com.rubikscan2.updater.DownloadState

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            RubikScanTheme {
                val screen by viewModel.screen.collectAsState()
                val isSolving by viewModel.isSolving.collectAsState()
                val solveError by viewModel.solveError.collectAsState()
                val availableUpdate by viewModel.availableUpdate.collectAsState()
                val showUpdateDialog by viewModel.showUpdateDialog.collectAsState()
                val downloadState by viewModel.downloadState.collectAsState()
                val toastMessage by viewModel.updateToast.collectAsState()

                LaunchedEffect(toastMessage) {
                    toastMessage?.let {
                        Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                        viewModel.consumeToast()
                    }
                }

                when (val s = screen) {
                    AppScreen.Scan -> SixFaceScanScreen(
                        hasUpdateAvailable = availableUpdate != null,
                        appVersion = BuildConfig.VERSION_NAME,
                        onOpenUpdateCheck = viewModel::checkUpdatesManually,
                        onSixFacesCaptured = viewModel::onSixFacesCaptured,
                    )

                    is AppScreen.Verify -> CubeVerifyScreen(
                        faceletString = s.faceletString,
                        validation = s.validation,
                        autoRepairedIndices = s.autoRepairedIndices,
                        lowConfidenceIndices = s.lowConfidenceIndices,
                        isSolving = isSolving,
                        solveError = solveError,
                        onStickerEdited = viewModel::onStickerEdited,
                        onRotateFaceCw = viewModel::onRotateFaceCw,
                        onSolve = viewModel::solveCurrentCube,
                        onRescan = viewModel::returnToScan,
                    )

                    is AppScreen.Solve -> SolvePlayerScreen(
                        initialCube = s.initialCube,
                        solution = s.solution,
                        onRescan = viewModel::returnToScan,
                    )
                }

                val update = availableUpdate
                if (showUpdateDialog && update != null) {
                    UpdateDialog(
                        info = update,
                        currentVersion = BuildConfig.VERSION_NAME,
                        downloadState = downloadState,
                        onStartDownload = viewModel::startUpdateDownload,
                        onGrantPermission = viewModel::openInstallPermissionSettings,
                        onInstallReady = {
                            val ready = downloadState as? DownloadState.ReadyToInstall
                            ready?.let { viewModel.installDownloadedApk(it.apkFile) }
                        },
                        onDismiss = viewModel::dismissUpdateDialog,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.recheckInstallPermission()
    }
}
