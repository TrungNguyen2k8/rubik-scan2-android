# Changelog

Mọi thay đổi đáng chú ý của **RubikScan2** được ghi theo chuẩn [Semantic Versioning](https://semver.org/).

## [2.1.0] - 2026-12-24
### Changed
- Bỏ hoàn toàn tính năng tự động chụp trên `SixFaceScanScreen` / `SixFaceCaptureAnalyzer`, chuyển sang **chụp thủ công hoàn toàn** (giữ bộ đệm trượt 5 khung hình hợp nhất trung vị để khử lóa/nhiễu, reset bộ đệm khi đổi mặt, chống bấm đúp cùng một khung, cảnh báo không chặn khi màu tâm trùng mặt đã chụp).
- Chuyển nút đèn Flash lên góc trên bên phải cạnh nút kiểm tra cập nhật; thanh điều khiển dưới cùng gọn gàng, cân đối 3 nút (`Hoàn tác` — `Chụp thủ công 68dp` — `Đặt lại`).
- Bỏ thẻ hướng dẫn chi tiết từng bước (`descriptionVi`) và dải vuốt ngang trên `SolvePlayerScreen`; thay bằng **lưới 7 cột hiển thị toàn bộ các nước đi cùng lúc** (tối đa 3 hàng cho ≤ 21 bước, không cần vuốt qua vuốt lại, chạm bất kỳ ô nào để nhảy đến bước đó).

## [2.0.0] - 2026-12-24
### Changed
- Chuyển đổi hoàn toàn sang **trình quét phẳng có hướng dẫn 6 mặt (`F → R → B → L → U → D`)** với `SixFaceScanScreen`, `SixFaceCaptureAnalyzer`, `SquareGridSampler` và `SixFaceReconstructor` để tăng mạnh độ chính xác nhận diện màu thực tế so với chế độ chụp 2 góc nghiêng.
- Khung ngắm vuông 3×3 khóa chính xác theo tọa độ pixel CameraX `FILL_CENTER` (`SquareGridSampler.boxFromViewSquare`), lớp phủ làm tối `EvenOdd` sắc nét, 9 chấm màu trực tiếp và viền khóa màu ngọc lục bảo chạy hiệu ứng `PathMeasure`.

### Added
- **4 huy hiệu tâm mặt lân cận** quanh khung vuông (dùng màu tâm đã quét thực tế, dự phòng màu chuẩn WCA) giúp xoay khối Rubik đúng hướng ở từng bước.
- **Dải 6 ô xem trước thu nhỏ (`F R B L U D`)** hiển thị lưới 3×3 màu đã chụp; chạm trực tiếp vào bất kỳ mặt nào để chụp lại riêng mặt đó.
- **Nút chụp thủ công luôn sẵn sàng** (bên cạnh đèn flash, bật/tắt tự động chụp, hoàn tác bước trước và đặt lại phiên quét) để xử lý linh hoạt trong điều kiện ánh sáng gắt.
- **Tự cứu xoay mặt & sửa xoay 1 chạm:** `SixFaceReconstructor` tự thử cứu xoay đơn mặt 90°/180°/270° trên `D`/`U`/`B` trước khi chạy auto-repair đổi chỗ 2 ô chi phí thấp nhất; màn hình xác nhận `CubeVerifyScreen` bổ sung nút **"Xoay mặt 90°"** cho từng mặt được chọn.

### Removed
- Gỡ bỏ các tệp quét 2 ảnh góc cũ (`TwoPhotoScanScreen`, `AutoPoseTracker`, `CubePoseDetector`, `AutoCaptureAnalyzer`, `TwoPhotoReconstructor` và các bộ test tương ứng) cùng các hàm Homography/rhombus không còn dùng.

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
