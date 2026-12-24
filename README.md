# RubikScan2 — Android 6-Face Flat Guided Rubik's Cube Scanner & Optimal Solver

Ứng dụng Android (Kotlin + Jetpack Compose + CameraX) hướng dẫn **quét phẳng tuần tự 6 mặt** của khối Rubik 3×3 (`F → R → B → L → U → D`), nhận dạng offline cả Rubik không viền (*stickerless*), và đưa ra **lời giải tối ưu ≤ 21 bước HTM** bằng **Kociemba Two-Phase (`cs0x7f/min2phase`)**.

## Tải APK mới nhất
- Mở trang [GitHub Releases](https://github.com/TrungNguyen2k8/rubik-scan2-android/releases/latest) để tải file `RubikScan2-vX.Y.Z.apk` mới nhất.
- Các bản sau sẽ **tự kiểm tra cập nhật ngay trong ứng dụng**, xác thực mã kiểm tra **SHA-256** và cài đè trực tiếp không mất dữ liệu.

## Tính năng chính
- **Quét phẳng có hướng dẫn 6 mặt (`v2.1.0`):** Khung vuông 3×3 khóa pixel chính xác với `FILL_CENTER` của CameraX, kèm 9 chấm màu trực tiếp, **4 huy hiệu tâm mặt lân cận** để xoay đúng hướng, và **dải 6 ảnh thu nhỏ (`F R B L U D`)** cho phép chạm để chụp lại từng mặt.
- **Chụp thủ công hoàn toàn & điều khiển gọn gàng:** Bộ đệm trượt 5 khung hình hợp nhất trung vị để khử lóa/nhiễu (tự reset khi đổi mặt, chống bấm đúp cùng một khung, cảnh báo không chặn khi màu tâm trùng mặt đã chụp); đèn flash đặt ở góc trên bên phải cạnh nút kiểm tra cập nhật; thanh điều khiển dưới cùng cân đối 3 nút (**Hoàn tác** — **Chụp thủ công 68dp** — **Đặt lại**).
- **Nhận dạng màu bền vững (Pure Kotlin CV):** Lấy mẫu lưới 5×5 vùng trung tâm 42% mỗi ô, loại bỏ 20% điểm lóa sáng & 15% bóng viền, phân loại **CIELAB (ΔE2000)** + **Min-Cost Balanced Flow** ép chính xác 9 ô/màu theo 6 tâm.
- **Tự cứu xoay & tự sửa lỗi 1 chạm:** Tự thử cứu xoay đơn mặt 90°/180°/270° (`D`/`U`/`B`), kiểm định **6 bất biến toán học nhóm Rubik**, tự hiệu chỉnh cặp ô nhiễu ánh sáng chi phí thấp nhất, và hỗ trợ nút **"Xoay mặt 90°"** trực tiếp trên màn hình xác nhận.
- **Giải offline & Hướng dẫn 3D:** `min2phase` chạy nền trên `Dispatchers.Default`, hiển thị khối 3D tương tác (Compose Canvas, mũi tên chỉ hướng) kèm **lưới 7 cột hiển thị toàn bộ các nước đi cùng lúc** (tối đa 3 hàng cho ≤ 21 bước, không cần vuốt ngang, chạm bất kỳ ô nào để nhảy đến bước đó), hỗ trợ tốc độ từ `0.6 TPS` (Chậm) đến `16.98 TPS` (Tốc độ tay kỷ lục).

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
