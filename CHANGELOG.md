# Changelog

Mọi thay đổi đáng chú ý của **RubikScan2** được ghi theo chuẩn [Semantic Versioning](https://semver.org/).

## [1.1.0] - 2026-12-24
### Added
- Tự động tìm và bám khối Rubik tự do không cần khung định vị cố định (`AutoPoseTracker` thuần Kotlin, quét đa tỉ lệ & tinh chỉnh coarse-to-fine).
- Lưới AR nổi bám sát trực tiếp theo vị trí, kích thước và góc nghiêng của khối Rubik kèm 27 chấm màu trực tiếp và thanh tiến độ khóa khung.
- Hỗ trợ **Tap-to-Lock**: chạm trực tiếp vào khối Rubik trên màn hình camera để gợi ý khóa nhanh khi phông nền phức tạp.
- Giao diện `CubePoseDetector` mở để sẵn sàng cắm thêm mô hình AI Keypoint TFLite ở bản sau.

### Changed
- Bỏ khung lục giác cố định và lớp phủ tối giữa màn hình camera để góc nhìn sáng, thoáng hoàn toàn.
- Chuẩn hóa ánh xạ tọa độ `CoordinateMapper` khớp chính xác với chế độ hiển thị `FILL_CENTER` của CameraX.

## [1.0.0] - 2026-12-24
### Added
- Quét khối Rubik 3×3 chỉ bằng **2 ảnh tự động chụp** từ 2 góc đối diện (`UFR` và `DBL`) với CameraX và khung ngắm lục giác đẳng cự.
- Cơ chế khóa khung thông minh 4 điều kiện (3 tâm khác màu, độ đồng nhất ô, độ nét, ổn định 6 khung hình + hợp nhất trung vị 5 khung) và cổng chống chụp trùng góc 1.
- Nhận diện màu **CIELAB (ΔE2000)** + **Min-Cost Balanced Flow** ép chính xác 9 ô/màu, tự khớp 3 góc xoay 120° của ảnh 2 và tự sửa lỗi theo 6 bất biến toán học Rubik.
- Bộ giải **Kociemba Two-Phase (`cs0x7f/min2phase`)** hoàn toàn offline, trả lời giải tối ưu ≤ 21 bước HTM.
- Màn hình xác nhận chạm sửa 1 chạm và trình hướng dẫn giải 3D tương tác (Compose Canvas, mũi tên chỉ hướng, tốc độ từ Chậm `0.6 TPS` đến Kỷ lục `16.98 TPS`).
- Tự động kiểm tra phiên bản mới từ GitHub Releases, xác thực **SHA-256** và hỗ trợ cài đè trực tiếp trong ứng dụng qua `FileProvider`.
