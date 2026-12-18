# Đặc tả 4.2 – Dời lịch giặt và lịch sử dời

Hôm nay = `getToday()` (mặc định **2026-12-22**). Quy ước chung: xem `../CONVENTIONS.md`.

## 1. Luật dời lịch

`POST /api/orders/{id}/reschedule` body `{"newWashDate":"YYYY-MM-DD"}` → `200 {"order":{...}}`.

- Mỗi đơn dời tối đa **2 lần** (`rescheduleCount`).
- Mỗi lần chỉ dời **về sau**, tối đa **5 ngày**.
- Chỉ đơn `RECEIVED` có ngày giặt cũ **sau hôm nay** mới dời được.
- Ngày mới không được vượt sức chứa máy của dịch vụ trong ngày đó (tính các đơn không `CANCELLED`, **trừ chính đơn đang dời**).

### Phí dời lịch (cộng dồn vào `rescheduleFee`)

Ngày dời đầu tiên **6.000**, mỗi ngày tiếp theo **9.000**: `phí = 6.000 + 9.000 × (số ngày − 1)`.

| Số ngày dời | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| Phí lần dời | 6.000 | 15.000 | 24.000 | 33.000 | 42.000 |

Dữ liệu mẫu khớp: đơn 6 và 16 đã dời 1 ngày, phí 6.000 mỗi lần.

### Thứ tự kiểm tra (dừng ở lỗi đầu tiên)

1. Đơn không tồn tại → `404`.
2. Không phải `RECEIVED` → `409`.
3. Ngày giặt cũ là hôm nay hoặc đã qua → `409`.
4. Đã dời đủ 2 lần → `409`.
5. `newWashDate` sai định dạng / không có thật → `400`.
6. `newWashDate` không sau ngày cũ → `400`.
7. Dời quá 5 ngày → `400`.
8. Vượt sức chứa ngày mới → `409`.

### Trường hợp biên

- Dời đúng 5 ngày hợp lệ; 6 ngày là `400`.
- Đơn có ngày giặt là hôm nay (đơn 1) → `409`, không dời được.
- Đơn đã huỷ (đơn 10) và đơn `READY` → `409`.
- Đơn 6 đã dời 2 lần → `409` dù ngày mới hợp lệ.
- Sức chứa tính cả khối lượng đơn đang dời tại ngày mới; không tính chính nó ở ngày cũ.
- Ví dụ sức chứa: đơn 16 (8kg WASH_FOLD) dời sang 2026-12-27 → ngày đó đã có 12 + 15 = 27kg, thêm 8 vượt 30 → `409`.
- Body rỗng hoặc thiếu `newWashDate` → `400`.
- Thất bại thì **không** ghi gì (không đổi đơn, không thêm dòng lịch sử).

## 2. Bảng lịch sử

`reschedule_logs` đã có trong `init.sql` gốc (không sửa): `id, order_id, old_wash_date, new_wash_date, moved_days, fee, created_at`.

- Mỗi lần dời thành công thêm **một** dòng: `created_at` = hôm nay, `fee` = phí của riêng lần đó.
- Cập nhật đơn và ghi lịch sử nằm trong **một transaction**.
- Đơn 6 có 2 dòng, đơn 16 có 1 dòng từ dữ liệu mẫu.

`GET /api/orders/{id}/history` → `200 {"history":[...]}` sắp theo `id` tăng dần.
- Đơn chưa từng dời → `history: []` (không phải lỗi).
- Đơn không tồn tại → `404`.

## 3. Giao diện

- Ở đơn `RECEIVED`: ô chọn ngày mới + nút "Dời lịch"; nút vô hiệu khi `rescheduleCount >= 2`.
- Chưa chọn ngày → banner lỗi, không gọi server.
- Thành công: banner nêu ngày mới và tổng phí dời lịch; tải lại danh sách; nếu bảng lịch sử đang mở thì tải lại.
- Nút "Lịch sử" mở/ẩn bảng: ngày cũ, ngày mới, số ngày dời, phí, thời điểm dời; rỗng thì hiện "chưa từng được dời lịch".

## 4. Không làm (ngoài phạm vi)

- Không dời lùi về ngày sớm hơn, không hoàn tác lần dời, không hoàn phí.
- Không sửa hay xoá dòng lịch sử.
- Không gửi thông báo cho khách.
- Không sửa `init.sql` để thêm cột.

## 5. Bằng chứng

Lệnh `curl` cho mục này nằm trong `submission.md` mục 3.
