# Quy ước dự án LaundryGo

Áp dụng cho mọi thay đổi (người hoặc agent). Mỗi quy ước có **cách kiểm** bằng lệnh để chấm được.
Mọi lệnh chạy từ thư mục `laundrygo-orders/` trừ khi ghi khác.

## 1. Cấu trúc và phân lớp (Backend, Spring Boot 3 / Java 17)

| Lớp | Thư mục `backend/src/main/java/com/laundrygo/` | Được làm | Không được làm |
|---|---|---|---|
| Controller | `controller/` | Nhận request, gọi `OrderService`, bọc kết quả | Chứa luật nghiệp vụ, gọi repository |
| Service | `service/OrderService.java` | Toàn bộ luật nghiệp vụ, kiểm tra, tính tiền | Trả thẳng entity lỗi ra ngoài |
| Repository | `repository/` | Truy vấn JPA | Chứa luật nghiệp vụ |
| DTO | `dto/` | Dữ liệu vào/ra không phải entity | Có logic |
| Lỗi | `exception/` | Ném `ApiException(HttpStatus, message)` | Tự `try/catch` rồi trả chuỗi |

**Cách kiểm:** `grep -rn "Repository" backend/src/main/java/com/laundrygo/controller` không có kết quả.

## 2. Mã lỗi HTTP và định dạng phản hồi

- `400` dữ liệu vào sai (sai định dạng, ngoài khoảng cho phép, thiếu trường).
- `404` không tìm thấy đơn hoặc khách.
- `409` đúng dữ liệu nhưng sai trạng thái hoặc xung đột (sức chứa, quá số lần dời, sai trạng thái đơn).
- Mọi lỗi trả `{"error":"<thông báo tiếng Anh>"}` qua `GlobalExceptionHandler`.
- Thành công: `{"order":{...}}`, `{"orders":[...]}`, `{"history":[...]}`; riêng báo cáo trả thẳng object.
- **Thứ tự kiểm tra** trong mỗi thao tác phải đúng như đặc tả của thao tác đó (xem `docs/`).

**Cách kiểm:** chạy các lệnh `curl` ở mục "Bằng chứng" của từng đặc tả và so mã HTTP.

## 3. Ngày và tiền

- Ngày dạng `YYYY-MM-DD`, parse bằng `parseStrictDate` (từ chối `26/12/2026` và `2026-02-30`).
- "Hôm nay" **chỉ** lấy từ `getToday()` (đọc `LAUNDRYGO_TODAY`, mặc định `2026-12-22`). Không dùng `LocalDate.now()`.
- Tiền là số nguyên VND (`int`/`long`), không dùng `double`/`float`.
- Hằng số tiền và giới hạn đặt thành `public static final` đầu `OrderService`, không để số cứng rải rác.

**Cách kiểm:**
```bash
grep -rn "LocalDate.now" backend/src      # không có kết quả
grep -rnE "double|float" backend/src      # không có kết quả
```

## 4. Cơ sở dữ liệu MySQL

- **Không sửa `database/init.sql`.** Bảng `reschedule_logs`, cột `payment_method` đã có sẵn; code phải chạy được với file gốc.
- Tên cột `snake_case`, khớp `@Column`. Không đổi tên/kiểu cột hiện có.
- Thao tác ghi nhiều bảng (đơn + lịch sử, đơn + điểm khách) dùng `@Transactional`.

**Cách kiểm:** `git diff --stat <commit đầu> HEAD -- database/` không có dòng nào. Chạy lại `init.sql` rồi khởi động backend không lỗi.

## 5. Frontend (React + Vite)

- Mọi `fetch` nằm trong `frontend/src/api/ordersApi.js`; `App.jsx` không gọi `fetch` trực tiếp.
- Lỗi từ server hiển thị ở `banner` bằng `err.message`; không `console.error`, không lỗi chưa bắt.
- Nhãn trạng thái/thanh toán lấy từ `STATUS_LABELS`/`PAYMENT_LABELS`; giao diện tiếng Việt.
- Sau mỗi thao tác ghi, tải lại danh sách từ server (không tự sửa state giả), để tải lại trang dữ liệu vẫn khớp.
- Nút bị vô hiệu chỉ là gợi ý giao diện; **luật thật nằm ở Backend**.

**Cách kiểm:**
```bash
grep -n "fetch(" frontend/src/App.jsx          # không có kết quả
cd frontend && npm run build                    # không lỗi
```

## 6. Không làm hỏng chức năng có sẵn

Tạo đơn, kiểm tra sức chứa, lọc theo trạng thái phải giữ nguyên. Sau mỗi bước chạy lệnh smoke sau (sau khi chạy lại `init.sql`):

```bash
B=http://localhost:8080/api
curl -s -X POST $B/orders -H 'Content-Type: application/json' \
  -d '{"customerId":1,"serviceType":"WASH_FOLD","weightKg":3,"washDate":"2026-12-28"}'   # 201
curl -s -X POST $B/orders -H 'Content-Type: application/json' \
  -d '{"customerId":1,"serviceType":"WASH_FOLD","weightKg":20,"washDate":"2026-12-27"}'  # 409 vượt sức chứa
curl -s "$B/orders?status=READY"                                                        # 200, chỉ đơn READY
```

## 7. Git và phạm vi sửa

- Một commit cho mỗi bước trong `docs/plan.md`; thông báo dạng `feat(4.2): ...`, `fix(4.1): ...`, `docs: ...`.
- Mỗi bước chỉ sửa các tệp nêu trong kế hoạch. Không sửa `build.gradle`, `package.json`, `vite.config.js`, `.env`, `init.sql`, `gradle/`.
- Không commit `.env`, `node_modules/`, `build/`, `.gradle/` (đã có trong `.gitignore`).

**Cách kiểm:** `git diff --stat <commit đầu> HEAD` chỉ liệt kê tệp thuộc phạm vi.

## 8. Chạy và build

- Backend: `cd backend && ./gradlew bootRun` (đọc `../.env`; cần MySQL đã chạy `init.sql`).
- Frontend: `cd frontend && npm install && npm run build` phải không lỗi; `npm run dev` chạy cổng 5173, proxy `/api` sang 8080.
