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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rubikscan2.core.Face
import com.rubikscan2.core.StickerColor
import com.rubikscan2.ui.theme.BgObsidian
import com.rubikscan2.ui.theme.SignalRed
import com.rubikscan2.ui.theme.SolvedGreenBright
import com.rubikscan2.ui.theme.SurfaceElevated
import com.rubikscan2.ui.theme.SurfaceSlate
import com.rubikscan2.ui.theme.TextMuted
import com.rubikscan2.ui.theme.TextPrimary
import com.rubikscan2.ui.theme.TrophyGold
import com.rubikscan2.vision.FaceGuideSpec
import com.rubikscan2.vision.SampledPatch
import com.rubikscan2.vision.SixFaceCaptureAnalyzer
import com.rubikscan2.vision.SquareGridSampler
import com.rubikscan2.vision.YuvSamplerImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min
import kotlin.math.roundToInt

private const val SQUARE_SIDE_FRACTION = 0.64f

@Composable
fun SixFaceScanScreen(
    hasUpdateAvailable: Boolean,
    appVersion: String,
    onOpenUpdateCheck: () -> Unit,
    onSixFacesCaptured: (Map<Face, List<SampledPatch>>) -> Unit,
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
                text = "Cần quyền Camera để quét phẳng 6 mặt Rubik",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Ứng dụng hoàn toàn offline — đưa từng mặt phẳng 3×3 vào khung vuông để tự động nhận diện.",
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

    val analyzer = remember { SixFaceCaptureAnalyzer() }
    val analyzerLock = remember { Any() }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val viewSizeRef = remember { AtomicReference(IntSize.Zero) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    val cameraProviderRef = remember { AtomicReference<ProcessCameraProvider?>(null) }
    val imageAnalysisRef = remember { AtomicReference<ImageAnalysis?>(null) }
    val isDisposed = remember { AtomicBoolean(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var autoCaptureOn by remember { mutableStateOf(true) }

    var guide by remember { mutableStateOf(analyzer.currentGuide()) }
    var currentFace by remember { mutableStateOf(guide.face) }
    var capturedFaces by remember { mutableStateOf<Map<Face, List<SampledPatch>>>(emptyMap()) }
    var lockProgress by remember { mutableFloatStateOf(0f) }
    var statusMessage by remember { mutableStateOf("Căn chỉnh mặt TRƯỚC vào khung 3×3") }
    var livePreviewColors by remember { mutableStateOf<List<Int>>(emptyList()) }
    var completedOnce by remember { mutableStateOf(false) }

    val animatedLockProgress by animateFloatAsState(
        targetValue = lockProgress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 120),
        label = "sixFaceLockProgress",
    )

    DisposableEffect(Unit) {
        onDispose {
            isDisposed.set(true)
            imageAnalysisRef.getAndSet(null)?.clearAnalyzer()
            cameraProviderRef.getAndSet(null)?.unbindAll()
            cameraRef = null
            executor.shutdown()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { viewSizeRef.set(it) },
    ) {
        val density = LocalDensity.current
        val viewWidthPx = with(density) { maxWidth.toPx() }
        val viewHeightPx = with(density) { maxHeight.toPx() }
        val squareSidePx = SQUARE_SIDE_FRACTION * min(viewWidthPx, viewHeightPx)
        val squareLeftPx = (viewWidthPx - squareSidePx) / 2f
        val squareTopPx = (viewHeightPx - squareSidePx) / 2f
        val sideMarginDp = with(density) { squareLeftPx.toDp() }
        val squareSideDp = with(density) { squareSidePx.toDp() }

        // Live CameraX Preview (FILL_CENTER aligned with SquareGridSampler.boxFromViewSquare)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    if (isDisposed.get()) return@addListener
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
                            if (isDisposed.get()) return@setAnalyzer
                            val measuredSize = viewSizeRef.get()
                            val vW = if (measuredSize.width > 0) measuredSize.width.toFloat() else previewView.width.toFloat()
                            val vH = if (measuredSize.height > 0) measuredSize.height.toFloat() else previewView.height.toFloat()
                            if (vW <= 0f || vH <= 0f) return@setAnalyzer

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

                            val box = SquareGridSampler.boxFromViewSquare(
                                viewW = vW,
                                viewH = vH,
                                imgW = rgbImg.width.toFloat(),
                                imgH = rgbImg.height.toFloat(),
                                sideFraction = SQUARE_SIDE_FRACTION,
                            )

                            val ev = synchronized(analyzerLock) {
                                analyzer.processFrame(rgbImg, box)
                            }
                            val capturedSnapshot = ev.capturedFaces.toMap()

                            previewView.post {
                                currentFace = ev.currentFace
                                guide = ev.guide
                                capturedFaces = capturedSnapshot
                                lockProgress = ev.lockProgress
                                statusMessage = ev.statusMessageVi
                                livePreviewColors = ev.livePreviewColors

                                if (ev.justCapturedFace != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                if (ev.isComplete && !completedOnce && capturedSnapshot.size == 6) {
                                    completedOnce = true
                                    onSixFacesCaptured(capturedSnapshot)
                                }
                            }
                        } finally {
                            imageProxy.close()
                        }
                    }

                    provider.unbindAll()
                    cameraProviderRef.set(provider)
                    imageAnalysisRef.set(imageAnalysis)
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

        // Centered Flat 3x3 Square Reticle + Vignette + Live Dots + Lock Perimeter
        Canvas(modifier = Modifier.fillMaxSize()) {
            val side = SQUARE_SIDE_FRACTION * min(size.width, size.height)
            val left = (size.width - side) / 2f
            val top = (size.height - side) / 2f
            val cornerRadius = 18.dp.toPx()
            val squareRect = Rect(left, top, left + side, top + side)

            // Subtle dark vignette outside the square window
            val vignettePath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRoundRect(
                    RoundRect(
                        rect = squareRect,
                        cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                    ),
                )
            }
            drawPath(vignettePath, color = Color(0x8A020617))

            // 3x3 inner grid lines
            val cellSize = side / 3f
            for (k in 1..2) {
                val x = left + cellSize * k
                val y = top + cellSize * k
                drawLine(
                    color = Color.White.copy(alpha = 0.72f),
                    start = Offset(x, top + 6.dp.toPx()),
                    end = Offset(x, top + side - 6.dp.toPx()),
                    strokeWidth = 2f,
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.72f),
                    start = Offset(left + 6.dp.toPx(), y),
                    end = Offset(left + side - 6.dp.toPx(), y),
                    strokeWidth = 2f,
                )
            }

            // 9 live sampled color preview dots inside the 3x3 cells
            if (livePreviewColors.size == 9) {
                val outerDotR = 11.dp.toPx().coerceAtMost(cellSize * 0.22f)
                val innerDotR = outerDotR * 0.72f
                for (r in 0 until 3) {
                    for (c in 0 until 3) {
                        val cx = left + (c + 0.5f) * cellSize
                        val cy = top + (r + 0.5f) * cellSize
                        val dotColor = Color(livePreviewColors[r * 3 + c] or (0xFF shl 24))
                        drawCircle(Color(0xCC020617), radius = outerDotR, center = Offset(cx, cy))
                        drawCircle(dotColor, radius = innerDotR, center = Offset(cx, cy))
                    }
                }
            }

            // Outer rounded square frame
            val baseBorderColor = when {
                animatedLockProgress > 0.05f -> Color.White.copy(alpha = 0.55f)
                else -> Color.White.copy(alpha = 0.88f)
            }
            drawRoundRect(
                color = baseBorderColor,
                topLeft = Offset(left, top),
                size = Size(side, side),
                cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                style = Stroke(width = 2.5.dp.toPx()),
            )

            // Crisp corner accents
            val bracketLen = 22.dp.toPx()
            val bracketW = 4.dp.toPx()
            val bracketColor = if (animatedLockProgress > 0.05f) SolvedGreenBright else TrophyGold
            // Top-left
            drawLine(bracketColor, Offset(left, top + cornerRadius), Offset(left, top + cornerRadius + bracketLen), bracketW, StrokeCap.Round)
            drawLine(bracketColor, Offset(left + cornerRadius, top), Offset(left + cornerRadius + bracketLen, top), bracketW, StrokeCap.Round)
            // Top-right
            drawLine(bracketColor, Offset(left + side, top + cornerRadius), Offset(left + side, top + cornerRadius + bracketLen), bracketW, StrokeCap.Round)
            drawLine(bracketColor, Offset(left + side - cornerRadius, top), Offset(left + side - cornerRadius - bracketLen, top), bracketW, StrokeCap.Round)
            // Bottom-left
            drawLine(bracketColor, Offset(left, top + side - cornerRadius), Offset(left, top + side - cornerRadius - bracketLen), bracketW, StrokeCap.Round)
            drawLine(bracketColor, Offset(left + cornerRadius, top + side), Offset(left + cornerRadius + bracketLen, top + side), bracketW, StrokeCap.Round)
            // Bottom-right
            drawLine(bracketColor, Offset(left + side, top + side - cornerRadius), Offset(left + side, top + side - cornerRadius - bracketLen), bracketW, StrokeCap.Round)
            drawLine(bracketColor, Offset(left + side - cornerRadius, top + side), Offset(left + side - cornerRadius - bracketLen, top + side), bracketW, StrokeCap.Round)

            // Animated emerald-green lock progress perimeter (0 -> 100%)
            if (animatedLockProgress > 0.005f) {
                val framePath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            rect = squareRect,
                            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                        ),
                    )
                }
                val pathMeasure = PathMeasure().apply { setPath(framePath, forceClosed = true) }
                val progressPath = Path()
                pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = pathMeasure.length * animatedLockProgress,
                    destination = progressPath,
                    startWithMoveTo = true,
                )
                drawPath(
                    path = progressPath,
                    color = SolvedGreenBright,
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        // 4 Adjacent-Edge Reference Color Badges outside the square
        val badgeGapPx = with(density) { 10.dp.toPx() }
        val topBadgeHeightPx = with(density) { 30.dp.toPx() }

        // Top edge badge
        Box(
            modifier = Modifier
                .width(squareSideDp)
                .offset {
                    IntOffset(
                        x = squareLeftPx.roundToInt(),
                        y = (squareTopPx - topBadgeHeightPx - badgeGapPx).roundToInt().coerceAtLeast(0),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            EdgeRefBadge(
                directionLabel = "Trên",
                refFace = guide.topEdgeRef,
                capturedFaces = capturedFaces,
                compact = false,
            )
        }

        // Bottom edge badge
        Box(
            modifier = Modifier
                .width(squareSideDp)
                .offset {
                    IntOffset(
                        x = squareLeftPx.roundToInt(),
                        y = (squareTopPx + squareSidePx + badgeGapPx).roundToInt(),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            EdgeRefBadge(
                directionLabel = "Dưới",
                refFace = guide.bottomEdgeRef,
                capturedFaces = capturedFaces,
                compact = false,
            )
        }

        // Left edge badge (compact pill centered in the left margin outside the square)
        Box(
            modifier = Modifier
                .width(sideMarginDp.coerceAtLeast(52.dp))
                .height(squareSideDp)
                .offset {
                    IntOffset(
                        x = 0,
                        y = squareTopPx.roundToInt(),
                    )
                }
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            EdgeRefBadge(
                directionLabel = "Trái",
                refFace = guide.leftEdgeRef,
                capturedFaces = capturedFaces,
                compact = true,
            )
        }

        // Right edge badge (compact pill centered in the right margin outside the square)
        Box(
            modifier = Modifier
                .width(sideMarginDp.coerceAtLeast(52.dp))
                .height(squareSideDp)
                .offset {
                    IntOffset(
                        x = (squareLeftPx + squareSidePx).roundToInt(),
                        y = squareTopPx.roundToInt(),
                    )
                }
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            EdgeRefBadge(
                directionLabel = "Phải",
                refFace = guide.rightEdgeRef,
                capturedFaces = capturedFaces,
                compact = true,
            )
        }

        // Top HUD Header + Guide Card
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "RubikScan2",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "v$appVersion · Quét phẳng 6 mặt",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                    )
                }

                Box {
                    IconButton(
                        onClick = onOpenUpdateCheck,
                        modifier = Modifier
                            .background(SurfaceSlate.copy(alpha = 0.88f), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Kiểm tra cập nhật",
                            tint = if (hasUpdateAvailable) TrophyGold else TextPrimary,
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

            Spacer(Modifier.height(8.dp))

            StepGuideBanner(guide = guide)
        }

        // Bottom Thumbnail Strip + Status Pill + Control Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 6-Face Miniature 3x3 Thumbnail Strip (F R B L U D)
            FaceThumbnailStrip(
                scanOrder = SixFaceCaptureAnalyzer.SCAN_ORDER,
                currentFace = currentFace,
                capturedFaces = capturedFaces,
                onRetakeFace = { face ->
                    val newGuide = synchronized(analyzerLock) {
                        analyzer.retakeFace(face)
                        analyzer.currentGuide()
                    }
                    completedOnce = false
                    guide = newGuide
                    currentFace = newGuide.face
                    capturedFaces = capturedFaces - face
                    lockProgress = 0f
                    statusMessage = "Đang quét lại mặt ${face.labelVi} (${face.char})"
                },
            )

            Spacer(Modifier.height(10.dp))

            Surface(
                color = SurfaceSlate.copy(alpha = 0.92f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.border(
                    1.dp,
                    when {
                        animatedLockProgress > 0.08f -> SolvedGreenBright
                        capturedFaces.size == 6 -> SolvedGreenBright
                        else -> Color.White.copy(alpha = 0.16f)
                    },
                    RoundedCornerShape(999.dp),
                ),
            ) {
                Text(
                    text = statusMessage,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Flash toggle
                IconButton(
                    onClick = {
                        torchEnabled = !torchEnabled
                        cameraRef?.cameraControl?.enableTorch(torchEnabled)
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .background(SurfaceSlate.copy(alpha = 0.9f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape),
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = if (torchEnabled) "Tắt đèn Flash" else "Bật đèn Flash",
                        tint = if (torchEnabled) TrophyGold else TextPrimary,
                    )
                }

                // Auto-Capture ON/OFF toggle
                IconButton(
                    onClick = {
                        autoCaptureOn = !autoCaptureOn
                        synchronized(analyzerLock) {
                            analyzer.autoCaptureEnabled = autoCaptureOn
                        }
                    },
                    modifier = Modifier
                        .size(46.dp)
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

                // ALWAYS-enabled prominent Manual Shutter button
                IconButton(
                    onClick = {
                        val ev = synchronized(analyzerLock) {
                            analyzer.triggerManualCapture()
                        } ?: return@IconButton
                        val capturedSnapshot = ev.capturedFaces.toMap()
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentFace = ev.currentFace
                        guide = ev.guide
                        capturedFaces = capturedSnapshot
                        lockProgress = ev.lockProgress
                        statusMessage = ev.statusMessageVi
                        livePreviewColors = ev.livePreviewColors
                        if (ev.isComplete && !completedOnce && capturedSnapshot.size == 6) {
                            completedOnce = true
                            onSixFacesCaptured(capturedSnapshot)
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

                // Back / Undo button
                IconButton(
                    onClick = {
                        val newGuide = synchronized(analyzerLock) {
                            analyzer.stepBack()
                            analyzer.currentGuide()
                        }
                        completedOnce = false
                        guide = newGuide
                        currentFace = newGuide.face
                        capturedFaces = capturedFaces - newGuide.face
                        lockProgress = 0f
                        statusMessage = "Quay lại mặt ${newGuide.face.labelVi} (${newGuide.face.char})"
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .background(SurfaceSlate.copy(alpha = 0.9f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Quay lại mặt trước",
                        tint = TextPrimary,
                    )
                }

                // Reset button
                IconButton(
                    onClick = {
                        val freshGuide = synchronized(analyzerLock) {
                            analyzer.reset()
                            analyzer.currentGuide()
                        }
                        completedOnce = false
                        guide = freshGuide
                        currentFace = freshGuide.face
                        capturedFaces = emptyMap()
                        lockProgress = 0f
                        livePreviewColors = emptyList()
                        statusMessage = "Đã đặt lại — căn chỉnh mặt ${freshGuide.face.labelVi}"
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .background(SurfaceSlate.copy(alpha = 0.9f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Quét lại từ đầu",
                        tint = TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepGuideBanner(guide: FaceGuideSpec) {
    Surface(
        color = SurfaceSlate.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(SignalRed.copy(alpha = 0.28f))
                    .border(1.dp, SignalRed, RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${guide.stepNumber}/6 · ${guide.face.char}",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = guide.titleVi,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = guide.turnHintVi,
                    color = TrophyGold,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EdgeRefBadge(
    directionLabel: String,
    refFace: Face,
    capturedFaces: Map<Face, List<SampledPatch>>,
    compact: Boolean,
) {
    val defaultColor = StickerColor.forFace(refFace)
    val capturedCenterRgb = capturedFaces[refFace]?.getOrNull(4)?.rgb
    val swatchColor = if (capturedCenterRgb != null) {
        Color(capturedCenterRgb or (0xFF shl 24))
    } else {
        Color(defaultColor.argb)
    }
    val swatchBorder = if (refFace == Face.U) Color(0x88020617) else Color.White.copy(alpha = 0.65f)

    Surface(
        color = SurfaceSlate.copy(alpha = 0.9f),
        shape = RoundedCornerShape(if (compact) 12.dp else 999.dp),
        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(if (compact) 12.dp else 999.dp)),
    ) {
        if (compact) {
            Column(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(1.dp, swatchBorder, CircleShape),
                )
                Text(
                    text = directionLabel,
                    color = TextMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Text(
                    text = defaultColor.labelVi,
                    color = TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    lineHeight = 11.sp,
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(1.dp, swatchBorder, CircleShape),
                )
                Text(
                    text = "$directionLabel: ${defaultColor.labelVi}",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FaceThumbnailStrip(
    scanOrder: List<Face>,
    currentFace: Face,
    capturedFaces: Map<Face, List<SampledPatch>>,
    onRetakeFace: (Face) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceSlate.copy(alpha = 0.88f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        scanOrder.forEach { face ->
            val patches = capturedFaces[face]
            val isCaptured = patches != null && patches.size == 9
            val isActive = face == currentFace

            val borderColor = when {
                isActive -> TrophyGold
                isCaptured -> SolvedGreenBright
                else -> Color.White.copy(alpha = 0.16f)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isActive) SurfaceElevated else Color.Transparent)
                    .border(if (isActive) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
                    .clickable(enabled = isCaptured) { onRetakeFace(face) }
                    .padding(vertical = 5.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                // Mini 3x3 grid
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(1.5.dp),
                ) {
                    for (r in 0 until 3) {
                        Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                            for (c in 0 until 3) {
                                val idx = r * 3 + c
                                val cellColor = if (isCaptured) {
                                    Color(patches[idx].rgb or (0xFF shl 24))
                                } else if (idx == 4) {
                                    Color(StickerColor.forFace(face).argb).copy(alpha = 0.45f)
                                } else {
                                    Color.White.copy(alpha = 0.1f)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(cellColor),
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (isCaptured) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = SolvedGreenBright,
                            modifier = Modifier.size(10.dp),
                        )
                    }
                    Text(
                        text = face.char.toString(),
                        color = if (isActive) TrophyGold else TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
