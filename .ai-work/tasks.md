| ID | WAVE | ROLE | OWNER_PATHS | DEPENDS | TASK (<=15 words) | VERIFY | STATUS |
| --- | --- | --- | --- | --- | --- | --- | --- |
| T0 | W0 | scaffolder | gradle,app/build.gradle.kts,app/src/main/java/cs/min2phase,.ai-work | - | Scaffold Android Gradle project and vendor min2phase | `git status --short` | DONE |
| T1 | W1 | core | app/src/main/java/com/rubikscan2/core,app/src/test/java/com/rubikscan2/core | T0 | Cube math, WCA moves, 6-invariant validator + tests | `gradlew testDebugUnitTest --tests com.rubikscan2.core.*` | DONE |
| T2 | W1 | solver | app/src/main/java/com/rubikscan2/solver,app/src/test/java/com/rubikscan2/solver | T1 | Offline Kociemba min2phase service + 20-scramble test | `gradlew testDebugUnitTest --tests com.rubikscan2.solver.*` | DONE |
| T3 | W1 | vision | app/src/main/java/com/rubikscan2/vision,app/src/test/java/com/rubikscan2/vision | T1,T2 | Homography, CIELAB flow, auto-capture, synthetic E2E test | `gradlew testDebugUnitTest --tests com.rubikscan2.vision.*` | DONE |
| T4 | W1 | updater | app/src/main/java/com/rubikscan2/updater,app/src/test/java/com/rubikscan2/updater | T0 | SemVer, GitHub Releases checker, SHA-256, FileProvider installer | `gradlew testDebugUnitTest --tests com.rubikscan2.updater.*` | DONE |
| T5 | W1 | ui | app/src/main/java/com/rubikscan2/ui | T1,T2,T3,T4 | Compose dark theme, CameraX scan, verify, 3D player, dialog | `gradlew assembleDebug` | DONE |
| T6 | W2 | integrator | app/src/main/java/com/rubikscan2/MainActivity.kt,MainViewModel.kt | T1..T5 | Wire state machine, solver preload, auto-updater | `gradlew assembleDebug` | DONE |
| T7 | W3 | release | .github/workflows,README.md | T6 | Tests, lint, signed APK, GitHub repo + secrets + v1.0.0 release | `gh release view v1.0.0` | DONE |
| T8 | W4 | vision | app/src/main/java/com/rubikscan2/vision,app/src/test/java/com/rubikscan2/vision | T3 | AutoPoseTracker, CoordinateMapper, dynamic analyzer + E2E tests | `gradlew testDebugUnitTest --tests com.rubikscan2.vision.*` | DONE |
| T9 | W4 | ui | app/src/main/java/com/rubikscan2/ui/camera/TwoPhotoScanScreen.kt | T8 | Reticle-free AR camera overlay + Tap-to-Lock | `gradlew assembleDebug` | DONE |
| T10 | W5 | release | CHANGELOG.md,README.md,.github/workflows | T8,T9 | Full tests, lint, signed v1.1.0 APK, GitHub release | `gh release view v1.1.0` | DONE |
| T11 | W5 | vision-core | app/src/main/java/com/rubikscan2/vision/{RgbImage,SquareGridSampler,SixFaceCaptureAnalyzer,SixFaceReconstructor}.kt,app/src/test/java/com/rubikscan2/vision/SixFaceVisionPipelineTest.kt | T10 | 6-face sampler, analyzer, reconstructor, rotation rescue + tests | `gradlew testDebugUnitTest --tests com.rubikscan2.vision.SixFaceVisionPipelineTest` | DONE |
| T12 | W5 | camera-ui | app/src/main/java/com/rubikscan2/ui/camera/SixFaceScanScreen.kt,app/src/main/java/com/rubikscan2/ui/review/CubeVerifyScreen.kt | T10 | Flat 3x3 CameraX reticle, edge guides, thumbnail retake, rotate 90° | `gradlew compileDebugKotlin` | DONE |
| T13 | W6 | integrator | MainActivity.kt,MainViewModel.kt,CHANGELOG.md,README.md,cleanup 2-photo files | T11,T12 | Wire 6-face flow, remove 2-photo dead code, tests/lint/release APK | `gradlew testDebugUnitTest lintDebug assembleRelease` | DONE |
| T14 | W7 | verifier | read-only | T13 | QA diff audit, verify tests/APK/secrets, approve v2.0.0 release | `gh release view v2.0.0` | DONE |
