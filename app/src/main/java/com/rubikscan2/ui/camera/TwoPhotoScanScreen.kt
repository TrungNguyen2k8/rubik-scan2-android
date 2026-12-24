package com.rubikscan2.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rubikscan2.ui.theme.BgObsidian
import com.rubikscan2.ui.theme.SignalRed
import com.rubikscan2.ui.theme.SolvedGreenBright
import com.rubikscan2.ui.theme.SurfaceSlate
import com.rubikscan2.ui.theme.TextMuted
import com.rubikscan2.ui.theme.TrophyGold
import com.rubikscan2.vision.AutoCaptureAnalyzer
import com.rubikscan2.vision.CaptureStep
import com.rubikscan2.vision.CapturedCorner
import com.rubikscan2.vision.HexRig
import com.rubikscan2.vision.Homography3x3
import com.rubikscan2.vision.RhombusSlot
import com.rubikscan2.vision.YuvSamplerImage
import java.util.concurrent.Executors

@Composable
fun TwoPhotoScanScreen(
    hasUpdateAvailable: Boolean,
    appVersion: String,
    onOpenUpdateCheck: () -> Unit,
    onBothCornersCaptured: (CapturedCorner, CapturedCorner) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    if (!hasCameraPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgObsidian)
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = SignalRed,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Cần quyền Camera để quét 2 góc Rubik",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Ứng dụng hoàn toàn offline — chỉ đọc màu trực tiếp trên máy và tự động chụp khi bạn giữ đúng khung.",
                color = TextMuted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                colors = ButtonDefaults.buttonColors(containerColor = SignalRed),
            ) {
                Text("Cấp quyền Camera")
            }
        }
        return
    }

    val analyzer = remember { AutoCaptureAnalyzer() }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var autoCaptureOn by remember { mutableStateOf(true) }
    var step by remember { mutableStateOf(CaptureStep.PHOTO_1_UFR) }
    var lockProgress by remember { mutableFloatStateOf(0f) }
    var statusMessage by remember { mutableStateOf("Ảnh 1/2: Hướng đỉnh Trên-Trước-Phải vào khung") }
    var previewColors by remember { mutableStateOf<List<Int>>(emptyList()) }
    var completedOnce by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            executor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Live CameraX Preview + Real-time YUV Auto-Capture Analyzer
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    val provider = future.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                        .build()

                    imageAnalysis.setAnalyzer(executor) { imageProxy ->
                        try {
                            val yPlane = imageProxy.planes[0]
                            val uPlane = imageProxy.planes[1]
                            val vPlane = imageProxy.planes[2]
                            val yBytes = ByteArray(yPlane.buffer.remaining()).also { yPlane.buffer.get(it) }
                            val uBytes = ByteArray(uPlane.buffer.remaining()).also { uPlane.buffer.get(it) }
                            val vBytes = ByteArray(vPlane.buffer.remaining()).also { vPlane.buffer.get(it) }

                            val rgbImg = YuvSamplerImage(
                                rawWidth = imageProxy.width,
                                rawHeight = imageProxy.height,
                                yBytes = yBytes,
                                yRowStride = yPlane.rowStride,
                                uBytes = uBytes,
                                uRowStride = uPlane.rowStride,
                                uPixelStride = uPlane.pixelStride,
                                vBytes = vBytes,
                                vRowStride = vPlane.rowStride,
                                vPixelStride = vPlane.pixelStride,
                                rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                            )
                            val rig = HexRig.defaultForViewport(
                                rgbImg.width.toFloat(),
                                rgbImg.height.toFloat(),
                                radiusFactor = 0.37f,
                            )
                            analyzer.autoCaptureEnabled = autoCaptureOn
                            val ev = analyzer.processFrame(rgbImg, rig)

                            previewView.post {
                                step = ev.step
                                lockProgress = ev.lockProgress
                                statusMessage = ev.statusMessageVi
                                previewColors = ev.previewColors
                                if (ev.justLocked) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                if (ev.step == CaptureStep.COMPLETE &&
                                    !completedOnce &&
                                    ev.capturedPhoto1 != null &&
                                    ev.capturedPhoto2 != null
                                ) {
                                    completedOnce = true
                                    onBothCornersCaptured(ev.capturedPhoto1, ev.capturedPhoto2)
                                }
                            }
                        } finally {
                            imageProxy.close()
                        }
                    }

                    provider.unbindAll()
                    cameraRef = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis,
                    )
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
        )

        // Isometric 3-Face Hexagon Reticle + Vignette + 27 Live Color Dots
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rig = HexRig.defaultForViewport(size.width, size.height, radiusFactor = 0.37f)

            val hexPath = Path().apply {
                moveTo(rig.outer[0].x, rig.outer[0].y)
                for (i in 1 until 6) lineTo(rig.outer[i].x, rig.outer[i].y)
                close()
            }

            // Translucent dark vignette outside the hexagon
            val vignettePath = Path().apply {
                fillType = PathFillType.EvenOdd
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
                addPath(hexPath)
            }
            drawPath(vignettePath, Color(0x99020617))

            // Draw 3 rhombus grids & 27 live color preview dots
            val slots = listOf(RhombusSlot.TOP, RhombusSlot.RIGHT, RhombusSlot.LEFT)
            slots.forEachIndexed { faceIdx, slot ->
                val quad = rig.rawQuad(slot)
                val hom = Homography3x3.fromUnitSquare(quad)

                // Grid lines (3x3)
                for (k in 1..2) {
                    val f = k / 3f
                    val h0 = hom.project(0f, f)
                    val h1 = hom.project(1f, f)
                    drawLine(Color(0x80FFFFFF), Offset(h0.x, h0.y), Offset(h1.x, h1.y), strokeWidth = 2f)
                    val v0 = hom.project(f, 0f)
                    val v1 = hom.project(f, 1f)
                    drawLine(Color(0x80FFFFFF), Offset(v0.x, v0.y), Offset(v1.x, v1.y), strokeWidth = 2f)
                }

                // 9 live sampled color dots
                if (previewColors.size == 27) {
                    for (r in 0 until 3) {
                        for (c in 0 until 3) {
                            val p = hom.project((c + 0.5f) / 3f, (r + 0.5f) / 3f)
                            val dotColor = Color(previewColors[faceIdx * 9 + r * 3 + c])
                            drawCircle(Color(0xAA020617), radius = 11f, center = Offset(p.x, p.y))
                            drawCircle(dotColor, radius = 8f, center = Offset(p.x, p.y))
                        }
                    }
                }
            }

            // Inner Y edges from center to V1, V3, V5
            for (i in listOf(1, 3, 5)) {
                drawLine(
                    color = Color.White,
                    start = Offset(rig.center.x, rig.center.y),
                    end = Offset(rig.outer[i].x, rig.outer[i].y),
                    strokeWidth = 3.5f,
                )
            }

            // Outer hexagon border
            val baseBorderColor = when {
                step == CaptureStep.PHOTO_2_DBL || step == CaptureStep.FLIP_COOLDOWN -> TrophyGold
                else -> Color.White.copy(alpha = 0.85f)
            }
            drawPath(
                hexPath,
                color = baseBorderColor,
                style = Stroke(width = 4.5f, join = StrokeJoin.Round),
            )

            // Animated Emerald Lock Progress Perimeter (0 -> 100%)
            if (lockProgress > 0.01f) {
                val totalEdges = 6f
                val progressEdges = lockProgress * totalEdges
                val progPath = Path().apply {
                    moveTo(rig.outer[0].x, rig.outer[0].y)
                    var remaining = progressEdges
                    var edgeIdx = 0
                    while (remaining > 0f && edgeIdx < 6) {
                        val a = rig.outer[edgeIdx]
                        val b = rig.outer[(edgeIdx + 1) % 6]
                        val frac = remaining.coerceAtMost(1f)
                        lineTo(a.x + (b.x - a.x) * frac, a.y + (b.y - a.y) * frac)
                        remaining -= frac
                        edgeIdx++
                    }
                }
                drawPath(
                    progPath,
                    color = SolvedGreenBright,
                    style = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        // Top HUD Header + Stepper
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("RubikScan2", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("v$appVersion · Tự động chụp 2 góc", color = TextMuted, fontSize = 12.sp)
                }

                Box {
                    IconButton(
                        onClick = onOpenUpdateCheck,
                        modifier = Modifier
                            .background(SurfaceSlate.copy(alpha = 0.85f), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Kiểm tra cập nhật",
                            tint = if (hasUpdateAvailable) TrophyGold else Color.White,
                        )
                    }
                    if (hasUpdateAvailable) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(11.dp)
                                .background(SignalRed, CircleShape),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Step Indicators
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val step1Done = step != CaptureStep.PHOTO_1_UFR
                StepPill(
                    label = "1/2 · Góc U · F · R",
                    active = step == CaptureStep.PHOTO_1_UFR,
                    done = step1Done,
                    modifier = Modifier.weight(1f),
                )
                StepPill(
                    label = "2/2 · Góc D · B · L",
                    active = step == CaptureStep.PHOTO_2_DBL || step == CaptureStep.FLIP_COOLDOWN,
                    done = step == CaptureStep.COMPLETE,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Bottom Status Pill & Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                color = SurfaceSlate.copy(alpha = 0.92f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.border(
                    1.dp,
                    if (lockProgress > 0.1f) SolvedGreenBright else Color.White.copy(alpha = 0.14f),
                    RoundedCornerShape(999.dp),
                ),
            ) {
                Text(
                    text = statusMessage,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Flashlight
                IconButton(
                    onClick = {
                        torchEnabled = !torchEnabled
                        cameraRef?.cameraControl?.enableTorch(torchEnabled)
                    },
                    modifier = Modifier
                        .size(50.dp)
                        .background(SurfaceSlate.copy(alpha = 0.9f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape),
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = if (torchEnabled) "Tắt đèn Flash" else "Bật đèn Flash",
                        tint = if (torchEnabled) TrophyGold else Color.White,
                    )
                }

                // Auto-Capture toggle
                IconButton(
                    onClick = { autoCaptureOn = !autoCaptureOn },
                    modifier = Modifier
                        .size(50.dp)
                        .background(
                            if (autoCaptureOn) SolvedGreenBright.copy(alpha = 0.25f) else SurfaceSlate.copy(alpha = 0.9f),
                            CircleShape,
                        )
                        .border(
                            1.dp,
                            if (autoCaptureOn) SolvedGreenBright else Color.White.copy(alpha = 0.15f),
                            CircleShape,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = if (autoCaptureOn) "Tắt tự động chụp" else "Bật tự động chụp",
                        tint = if (autoCaptureOn) SolvedGreenBright else TextMuted,
                    )
                }

                // Manual Shutter Fallback
                IconButton(
                    onClick = {
                        val ev = analyzer.triggerManualCapture() ?: return@IconButton
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        step = ev.step
                        statusMessage = ev.statusMessageVi
                        if (ev.step == CaptureStep.COMPLETE &&
                            !completedOnce &&
                            ev.capturedPhoto1 != null &&
                            ev.capturedPhoto2 != null
                        ) {
                            completedOnce = true
                            onBothCornersCaptured(ev.capturedPhoto1, ev.capturedPhoto2)
                        }
                    },
                    modifier = Modifier
                        .size(66.dp)
                        .background(SignalRed, CircleShape)
                        .border(3.dp, Color.White, CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = "Chụp thủ công",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }

                // Reset Scan
                IconButton(
                    onClick = {
                        analyzer.reset()
                        completedOnce = false
                        step = CaptureStep.PHOTO_1_UFR
                        lockProgress = 0f
                        statusMessage = "Ảnh 1/2: Hướng đỉnh Trên-Trước-Phải vào khung"
                    },
                    modifier = Modifier
                        .size(50.dp)
                        .background(SurfaceSlate.copy(alpha = 0.9f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Quét lại từ đầu",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepPill(
    label: String,
    active: Boolean,
    done: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        done -> SolvedGreenBright.copy(alpha = 0.25f)
        active -> SignalRed.copy(alpha = 0.28f)
        else -> SurfaceSlate.copy(alpha = 0.72f)
    }
    val border = when {
        done -> SolvedGreenBright
        active -> SignalRed
        else -> Color.White.copy(alpha = 0.12f)
    }
    Box(
        modifier = modifier
            .background(bg, RoundedCornerShape(10.dp))
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(vertical = 7.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (done) "✓ $label" else label,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
