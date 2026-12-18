# Kế hoạch chia bước giao việc cho agent

Mỗi bước: một lời giao việc, một commit, và **cách kiểm** chạy được. Chỉ sang bước sau khi bước trước qua kiểm.
Trước mỗi bước agent đọc `CONVENTIONS.md` và đặc tả tương ứng trong `docs/`.

Chuẩn bị chung: chạy `database/init.sql` gốc, `cd backend && ./gradlew bootRun`, ghi hash commit đầu làm mốc `BASE`.

| Bước | Việc | Tệp được sửa | Cách kiểm | Xong khi |
|---|---|---|---|---|
| 0 | Chụp hiện trạng: chạy backend, smoke test chức năng có sẵn, `npm run build` | Không sửa | Lệnh smoke ở `CONVENTIONS.md` mục 6 | Tạo đơn 201, vượt sức chứa 409, lọc READY đúng |
| 1 | 4.1 Backend: lọc `serviceType`, kiểm tra tham số, `POST /{id}/ready` | `OrderController`, `OrderService` | `curl` các ca ở `spec-4.1` (lọc kết hợp, 400 ×3, ready 404/409/200) | Đơn 1 thành READY, hạn 12-24; đơn 3 hạn 12-23 |
| 2 | 4.1 Frontend: bộ lọc dịch vụ, nút "Giặt xong" | `ordersApi.js`, `App.jsx` | Thao tác trên giao diện; `npm run build` | Lọc đổi bảng, nút vô hiệu ở đơn 2, tải lại trang vẫn đúng |
| 3 | 4.2 Backend: `RescheduleLog` + repository, `reschedule`, `history`, phí, transaction | `model/`, `repository/`, `dto/`, `OrderController`, `OrderService` | `curl` ca ở `spec-4.2`; `SELECT * FROM reschedule_logs` | Dời 3 ngày ra đúng 24.000; thất bại không ghi dòng nào; đơn 16 có 1 dòng, đơn 6 có 2 |
| 4 | 4.2 Frontend: ô ngày, nút "Dời lịch", bảng lịch sử | `ordersApi.js`, `App.jsx`, `styles.css` | Dời trên UI rồi mở "Lịch sử"; tải lại trang | Lịch sử khớp DB sau khi tải lại |
| 5 | 4.3 Backend: `pickup`, phí lưu kho, điểm, quyết định thất lạc | `model/PaymentMethod`, `dto/`, `OrderController`, `OrderService` | `curl` các ca ở `spec-4.3` mục 1–2 | Đơn 12: 0 phí, 14 điểm; 13: 15.000; 14: 33.000; 15: 40.000 (trần); thất lạc → 409, giữ READY |
| 6 | 4.3 Backend: `GET /api/reports/pickups` | `dto/PickupReport`, `ReportController`, `OrderService`, repository | `curl` báo cáo ở `spec-4.3` mục 3 | Dữ liệu gốc `12-01…12-31`: 6 đơn, 3 trễ, 800.000; sai tham số 400 |
| 7 | 4.3 Frontend: chọn thanh toán, kg thất lạc, nút "Lấy đồ", khu báo cáo | `ordersApi.js`, `App.jsx`, `styles.css` | Lấy đồ trên UI, xem báo cáo, tải lại trang | Điểm khách và báo cáo cập nhật; lỗi hiện ở banner |
| 8 | Ghép nối và hồi quy | Không sửa code, trừ lỗi tìm thấy | Chạy lại `init.sql`; làm trọn 4.1–4.3 trên UI; tải lại trang; `npm run build`; mở Console; chạy lại smoke bước 0 | Dữ liệu còn sau tải lại; build không lỗi; Console không đỏ; chức năng cũ đúng |
| 9 | Phản biện `sample-agent.diff` (mục 4.4) | `submission.md` | Mỗi lỗi có ví dụ tính được từ `init.sql` | Đủ 3 lỗi, mỗi lỗi có đoạn mã, hậu quả, cách sửa |
| 10 | Nộp bài | `submission.md` | `git log --oneline`, `git diff --stat BASE HEAD`, `git status`, `npm run build` | Không tệp nào sửa ngoài phạm vi (`init.sql`, `.env`, `build.gradle`… không đổi) |

## Quy tắc giao việc

- Giao từng bước một, không gộp. Nêu rõ tệp được sửa và tệp cấm sửa.
- Yêu cầu agent đưa lệnh đã chạy và kết quả thật, không chỉ mô tả.
- Nếu một bước hỏng chức năng cũ (bước 0 smoke), hoàn tác commit của bước đó trước khi làm tiếp.
- Mọi lỗi agent mắc thường nằm ở: điều kiện ngày bị ngược, công thức phí tính trùng, thiếu kiểm tra trạng thái. Kiểm lại ba điểm này bằng ví dụ số trong đặc tả sau mỗi bước backend.
