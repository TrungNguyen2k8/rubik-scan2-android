## Goal & Non-Goals
- Goal: Native Android app (`com.rubikscan2`) capturing exactly 2 opposite-corner photos (`UFR` & `DBL`) via CameraX auto-capture, classifying 54 stickers offline (CIELAB ΔE2000 + Min-Cost Flow + 6 invariants auto-repair), solving in <=21 HTM via `cs0x7f/min2phase`, rendering 3D guided playback, and self-updating from GitHub Releases.
- Non-goals: Gallery photo picker, 7-vertex manual drag, OpenCV native `.so`, 2×2/4×4 cubes, cloud backend/auth.

## Stack & Conventions
- Android: AGP 9.2.1, Kotlin 2.2.10, Gradle 9.4.1, JDK 21 (JBR), `compileSdk=36`, `targetSdk=36`, `minSdk=26`, Compose BOM 2026.02.01, CameraX 1.4.2, `cs0x7f/min2phase`.
- Test/Build: `.\gradlew.bat testDebugUnitTest`, `.\gradlew.bat lintDebug`, `.\gradlew.bat assembleDebug` (with `JAVA_HOME=C:\Program Files\Android\Android Studio\jbr`).
- Versioning: SemVer tag `vMAJOR.MINOR.PATCH` -> `versionName=MAJOR.MINOR.PATCH`, `versionCode=MAJOR*10000+MINOR*100+PATCH`.
- GitHub Repo: `TrungNguyen2k8/rubik-scan2-android` (Public), persistent release keystore stored ONLY in GitHub Secrets & `D:\Projects\.secrets\`.

## Contracts (Source of Truth)
- `core`: `CubeEngine.{createSolvedCube,parseMove,parseAlgorithm,applyMove,applyAlgorithm,isSolved,toFaceletString,fromFaceletString}`, `CubeValidator.validate(facelets) -> ValidationResult`.
- `solver`: `KociembaSolverService.{preload,solve(facelets,maxDepth=21)} -> SolveOutput`.
- `vision`: `RgbImage`, `HexGeometry` (Photo 1 UFR, Photo 2 DBL x 3 cyclic 120° rotations), `StickerSampler`, `LabColorClassifier` (56-node SPFA min-cost balanced flow), `TwoPhotoReconstructor`, `AutoCaptureAnalyzer` (4-signal lock + anti-duplicate 3-center flip gate + 5-frame median fusion).
- `updater`: `SemVer`, `Sha256Verifier`, `GithubUpdateChecker`, `ApkUpdateInstaller` (cacheDir `updates/`, `FileProvider`, `REQUEST_INSTALL_PACKAGES`).
- `ui`: `TwoPhotoScanScreen` (no gallery!), `CubeVerifyScreen`, `SolvePlayerScreen` (Compose 3D Canvas + 0.6..16.98 TPS), `UpdateDialog`.

## Key Invariants
- Photo 1 (`UFR`): U=(V0,V1,C,V5), R=(C,V1,V2,V3), F=(V5,C,V3,V4).
- Photo 2 (`DBL`, rot 0..2, `v(i)=V[(i+rot*2)%6]`): D=(v5,v0,v1,C), B=(v2,v3,C,v1), L=(v3,v4,v5,C).
- All 6 Rubik invariants validated before solving; auto-repair preserves exact 9 stickers/color.
- Zero `.jks`, passwords, or `local.properties` ever committed to Git.

## v1.1.0 Delta (Markerless Auto-Pose Detection)
- `CubePose(cx, cy, radius, angleDeg)`, `HexRig.fromPose(pose)`, `CoordinateMapper.{imageToView,viewToImage,rigImageToView}` (`FILL_CENTER`).
- `CubePoseDetector` interface + pure-Kotlin `AutoPoseTracker` (coarse-to-fine vividness/grid/Y-seam/outer-silhouette scorer + EMA smoothing + Tap-to-Lock).
- `AutoCaptureAnalyzer.processDynamicFrame(image, detectedPose)` adds pose stability check (`centerDist < 0.045*r`, `|Δr| < 0.045*r`, `|Δθ| < 4°`).
- `TwoPhotoScanScreen`: NO fixed center hexagon, NO dark full-screen vignette; floating AR wireframe hugs detected cube + Tap-to-Lock focus ring.

## v2.0.0 Contract (6-Face Flat Guided Scanner — BREAKING UX)
- **Scan Order (`SixFaceCaptureAnalyzer.SCAN_ORDER`)**: `listOf(Face.F, Face.R, Face.B, Face.L, Face.U, Face.D)`
- **Version**: `v2.0.0` (`versionName="2.0.0"`, `versionCode=20000`).

### `com.rubikscan2.vision`
- `data class SquareBox(val left: Float, val top: Float, val size: Float)` (in `SquareGridSampler.kt`).
- `object SquareGridSampler`:
  - `fun sample3x3(image: RgbImage, box: SquareBox): List<SampledPatch>` (5x5 central 42% per cell, trims top 20% glare & bottom 15% shadow, returns 9 patches row-major `0..8`).
  - `fun estimateSharpness(image: RgbImage, box: SquareBox): Float`
  - `fun rotateFaceCw90(face: List<SampledPatch>): List<SampledPatch>`
  - `fun rotateFaceCharsCw90(facelets: String, face: Face): String` (rotates 9 chars of `face` CW 90° inside 54-char `URFDLB` string).
  - `fun boxFromViewSquare(viewW: Float, viewH: Float, imgW: Float, imgH: Float, sideFraction: Float = 0.64f): SquareBox` (exact `FILL_CENTER` mapping via `CoordinateMapper.viewToImage`).
- `data class FaceGuideSpec(val face: Face, val stepNumber: Int, val titleVi: String, val turnHintVi: String, val topEdgeRef: Face, val bottomEdgeRef: Face, val leftEdgeRef: Face, val rightEdgeRef: Face)`
  - `F` (1/6): top=`U`, bottom=`D`, left=`L`, right=`R` | `"Giữ mặt TRƯỚC thẳng vào khung vuông"`
  - `R` (2/6): top=`U`, bottom=`D`, left=`F`, right=`B` | `"Xoay ngang sang TRÁI 90° để lộ mặt PHẢI"`
  - `B` (3/6): top=`U`, bottom=`D`, left=`R`, right=`L` | `"Tiếp tục xoay ngang sang TRÁI 90° (mặt SAU)"`
  - `L` (4/6): top=`U`, bottom=`D`, left=`B`, right=`F` | `"Tiếp tục xoay ngang sang TRÁI 90° (mặt TRÁI)"`
  - `U` (5/6): top=`B`, bottom=`F`, left=`L`, right=`R` | `"Quay về mặt TRƯỚC, rồi nghiêng mặt TRÊN xuống"`
  - `D` (6/6): top=`F`, bottom=`B`, left=`L`, right=`R` | `"Lật ngược lên để mặt DƯỚI hướng vào camera"`
- `data class SixFaceFrameEvaluation(val currentFace: Face, val guide: FaceGuideSpec, val capturedFaces: Map<Face, List<SampledPatch>>, val lockProgress: Float, val statusMessageVi: String, val livePreviewColors: List<Int>, val isComplete: Boolean, val justCapturedFace: Face?)`
- `class SixFaceCaptureAnalyzer(requiredStableFrames: Int = 5, cooldownFrames: Int = 6, maxMedianVariance: Float = 18.0f, minSharpness: Float = 2.2f, maxFrameDeltaE: Double = 4.8, minCenterDistinctDeltaE: Double = 18.0)`:
  - `companion object { val SCAN_ORDER: List<Face> }`
  - `var autoCaptureEnabled: Boolean = true`
  - `fun processFrame(image: RgbImage, box: SquareBox): SixFaceFrameEvaluation`
  - `fun triggerManualCapture(): SixFaceFrameEvaluation?`
  - `fun retakeFace(face: Face)`
  - `fun stepBack()`
  - `fun reset()`
  - `fun currentGuide(): FaceGuideSpec`
- `object SixFaceReconstructor`:
  - `fun reconstruct(captured: Map<Face, List<SampledPatch>>): ReconstructedCube` (runs `LabColorClassifier` + `CubeValidator`; if invalid tries single-face rotation rescue on `D`/`U`/`B` 90°/180°/270° AND 2-swap Auto-Repair prioritizing `badIndices`).
- Note: Keep `ReconstructedCube` class (defined in `SixFaceReconstructor.kt` if `TwoPhotoReconstructor.kt` is deleted — check so no duplicate!).

### `com.rubikscan2.ui`
- `SixFaceScanScreen(hasUpdateAvailable: Boolean, appVersion: String, onOpenUpdateCheck: () -> Unit, onSixFacesCaptured: (Map<Face, List<SampledPatch>>) -> Unit)`
- `CubeVerifyScreen`: add `onRotateFaceCw: (Face) -> Unit` parameter + `"Xoay mặt 90°"` chip/button when a sticker/face is selected.

## v2.1.0 Delta (Manual-Only Capture & Full Moves Grid)
- **Version**: `v2.1.0` (`versionName="2.1.0"`, `versionCode=20100`).
- **Breaking behavioral change**: Auto-capture removed completely; manual shutter capture only (with rolling 5-frame median fusion).

### `com.rubikscan2.vision.SixFaceCaptureAnalyzer`
- `data class SixFaceFrameEvaluation(val currentFace: Face, val guide: FaceGuideSpec, val capturedFaces: Map<Face, List<SampledPatch>>, val statusMessageVi: String, val livePreviewColors: List<Int>, val isDuplicateCenterWarning: Boolean, val isComplete: Boolean, val justCapturedFace: Face?)`
- `class SixFaceCaptureAnalyzer(private val fusionWindowSize: Int = 5, private val minCenterDistinctDeltaE: Double = 18.0, private val bufferResetDeltaE: Double = 12.0)`:
  - NO auto-capture (`processFrame` NEVER commits a face; `justCapturedFace` is always `null` in `processFrame`).
  - NO `autoCaptureEnabled`, NO `lockProgress`, NO `cooldownRemaining`, NO `requiredStableFrames`.
  - Rolling buffer `recentFrames` (max `fusionWindowSize = 5`): if the incoming frame's mean ΔE2000 from `recentFrames.last()` exceeds `bufferResetDeltaE` (12.0), clear `recentFrames` first so frames from a previous face never contaminate the median; then append `sample`.
  - Non-blocking `isDuplicateCenterWarning`: `true` if `capturedFaces.values.any { ColorSpace.deltaE2000(sample[4].lab, it[4].lab) < minCenterDistinctDeltaE }`. Still allows `triggerManualCapture()`!
  - `triggerManualCapture(): SixFaceFrameEvaluation?`: returns `null` if `isComplete()` or `latestSample == null`. Otherwise fuses `if (recentFrames.size >= 2) StickerSampler.medianFuse(recentFrames.toList()) else latestSample!!`, saves `capturedFaces[face] = fused`, clears `recentFrames` AND sets `latestSample = null` (prevents accidental double-tap on identical frozen frame before next 30fps frame arrives), and returns evaluation with `justCapturedFace = face`.
  - Keeps `SCAN_ORDER`, `FaceGuideSpec`, `retakeFace(face)`, `stepBack()`, `reset()`, `currentGuide()`.

### `com.rubikscan2.ui.camera.SixFaceScanScreen`
- Manual-only camera HUD (NO `autoCaptureOn`, NO `AutoAwesome` toggle, NO `lockProgress`/`animatedLockProgress`/`PathMeasure` emerald lock border).
- Flash toggle moved to top-right header next to Update icon so bottom control bar is a dead-center symmetric 3-button dock: `[Undo]` — `[68.dp SignalRed Shutter]` — `[Reset]`.
- Keeps 3×3 flat reticle, 9 live preview dots, 4 `EdgeRefBadge`s, `FaceThumbnailStrip` (tappable retake), haptic on manual capture, and `DisposableEffect` CameraX leak fix (`isDisposed`, `clearAnalyzer()`, `unbindAll()`, `executor.shutdown()`).

### `com.rubikscan2.ui.solve.SolvePlayerScreen`
- Remove `"Active Move Explanation Card"` (`descriptionVi`, drag hints) and remove `horizontalScroll` move ribbon.
- Replace with a non-scrolling full-visibility **All-Moves Grid Card** (`moves.chunked(7)`, padded with `Spacer(Modifier.weight(1f))` on the last row so all columns align evenly, displaying ALL ≤ 21 moves in ≤ 3 compact rows with zero horizontal scrolling).
- Keep `Cube3DCanvas`, step counter badge, Transport Controls, and Speed Presets (`Chậm`, `Vừa`, `Nhanh`, `16.98 TPS`).
