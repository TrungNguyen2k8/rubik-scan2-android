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
