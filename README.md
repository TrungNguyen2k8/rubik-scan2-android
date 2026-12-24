# RubikScan2 — Android 2-Photo Rubik's Cube Scanner & Optimal Solver

Ứng dụng Android (Kotlin + Jetpack Compose + CameraX) cho phép **tự động chụp 2 ảnh từ 2 góc đối diện** của khối Rubik 3×3 (`UFR` và `DBL`), nhận dạng offline cả Rubik không viền (*stickerless*), và đưa ra **lời giải tối ưu ≤ 21 bước HTM** bằng **Kociemba Two-Phase (`cs0x7f/min2phase`)**.

## Tải APK mới nhất
- Mở trang [GitHub Releases](https://github.com/TrungNguyen2k8/rubik-scan2-android/releases/latest) để tải file `RubikScan2-vX.Y.Z.apk` mới nhất.
- Các bản sau sẽ **tự kiểm tra cập nhật ngay trong ứng dụng**, xác thực mã kiểm tra **SHA-256** và cài đè trực tiếp không mất dữ liệu.

## Tính năng chính
- **Tự động nhận diện & bám khối không cần khung cố định (`v1.1.0`):** `AutoPoseTracker` thuần Kotlin tự tìm vị trí, kích thước và góc nghiêng khối Rubik (`U·F·R` → `D·B·L`), vẽ lưới AR bám sát khối, hỗ trợ **Tap-to-Lock** chạm trực tiếp vào khối khi nền rối, kèm 4 điều kiện khóa khung và **cổng chống chụp trùng góc 1**.
- **Nhận dạng màu bền vững (Pure Kotlin CV):** Biến đổi Homography 3×3 (không cần OpenCV `.so`), loại 15% điểm lóa sáng & bóng viền, phân loại **CIELAB (ΔE2000)** + **Min-Cost Balanced Flow** ép chính xác 9 ô/màu theo 6 tâm.
- **Tự khớp xoay & tự sửa lỗi:** Tự thử cả 3 phép xoay 120° quanh đỉnh `DBL`, kiểm định **6 bất biến toán học nhóm Rubik**, tự hiệu chỉnh cặp ô nhiễu ánh sáng có chi phí thấp nhất.
- **Giải offline & Hướng dẫn 3D:** `min2phase` chạy nền trên `Dispatchers.Default`, hiển thị khối 3D tương tác (Compose Canvas, mũi tên chỉ hướng, giải thích tiếng Việt), hỗ trợ tốc độ từ `0.6 TPS` (Chậm) đến `16.98 TPS` (Tốc độ tay kỷ lục).

## Phát hành phiên bản mới (Tag SemVer)
1. Cập nhật mục mới `## [X.Y.Z]` trong [`CHANGELOG.md`](CHANGELOG.md) và commit lên `main`.
2. Tạo tag và push:
   ```bash
   git tag -a vX.Y.Z -m "Release vX.Y.Z"
   git push origin main --tags
   ```
3. GitHub Actions (`release.yml`) sẽ tự chạy toàn bộ unit test, ký APK bằng Release Keystore trong Secrets, tạo file `.sha256` và đăng lên **GitHub Releases**.

## Giấy phép thuật toán giải
Bộ giải tích hợp `cs0x7f/min2phase` (GNU GPL v3 — giữ nguyên bản quyền trong `app/src/main/java/cs/min2phase/`).
