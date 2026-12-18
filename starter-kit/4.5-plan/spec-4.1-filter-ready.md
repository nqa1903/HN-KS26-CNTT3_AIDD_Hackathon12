# Đặc tả 4.1 – Lọc đơn, lọc theo dịch vụ, "Giặt xong"

Hôm nay = `getToday()` (mặc định **2026-12-22**). Quy ước chung: xem `../CONVENTIONS.md`.

## 1. Lọc danh sách đơn

`GET /api/orders?status=&serviceType=&washDate=` → `200 {"orders":[...]}` sắp theo `id` tăng dần.

| Tham số | Giá trị hợp lệ | Sai thì |
|---|---|---|
| `status` | `RECEIVED`, `READY`, `PICKED_UP`, `CANCELLED` | `400` |
| `serviceType` | `WASH_FOLD`, `DRY_CLEAN`, `BEDDING` | `400` |
| `washDate` | `YYYY-MM-DD`, ngày có thật | `400` |

Trường hợp biên:
- Không truyền hoặc truyền chuỗi rỗng = không lọc tham số đó.
- Nhiều tham số kết hợp bằng **AND** (`status=RECEIVED&serviceType=WASH_FOLD` → đơn 1, 3, 5, 8, 9, 16 với dữ liệu gốc).
- Hợp lệ nhưng không đơn nào khớp → `200` với `orders: []`, không phải lỗi.
- Tham số sai được kiểm tra trước khi lọc; chỉ một tham số sai là trả `400`.
- Phân biệt hoa thường: `ready` là sai (`400`).

## 2. Giặt xong

`POST /api/orders/{id}/ready` → `200 {"order":{...}}`.

Thứ tự kiểm tra:
1. Đơn không tồn tại → `404`.
2. Trạng thái không phải `RECEIVED` → `409`.
3. `washDate` > hôm nay → `409` ("chưa tới ngày giặt").
4. Thành công: `status = READY`, `pickupDeadline = washDate + 2 ngày`.

Trường hợp biên:
- `washDate` = hôm nay → được (đơn 1).
- `washDate` đã qua mà vẫn `RECEIVED` → được; hạn lấy vẫn là `washDate + 2`, có thể đã qua nên lấy sẽ bị tính phí lưu kho (đơn 3: hạn 2026-12-23).
- Hạn lấy tính từ **ngày giặt**, không phải từ hôm nay. Dữ liệu mẫu xác nhận: đơn 12 giặt 12-20, hạn 12-22.
- Gọi lần hai trên cùng đơn → `409` (đã `READY`).
- Đơn `CANCELLED`, `PICKED_UP` → `409`.

## 3. Giao diện

- Bộ lọc: chọn trạng thái, dịch vụ, ngày giặt; đổi bất kỳ bộ lọc nào là tải lại danh sách từ server.
- Nút "Giặt xong" chỉ hiện ở đơn `RECEIVED`, bị vô hiệu khi `washDate` > hôm nay (chỉ để gợi ý).
- Thành công: banner xanh nêu mã đơn và hạn lấy. Lỗi: banner đỏ với `err.message`.

## 4. Không làm (ngoài phạm vi)

- Không có thao tác huỷ đơn, hoàn tác "giặt xong", sửa số kg.
- Không phân trang, sắp xếp theo cột, tìm theo tên khách.
- Không đổi luật tạo đơn và kiểm tra sức chứa đã có.

## 5. Bằng chứng

Lệnh `curl` cho mục này nằm trong `submission.md` mục 2.
