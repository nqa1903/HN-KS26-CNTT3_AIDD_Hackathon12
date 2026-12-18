# Đặc tả 4.3 – Lấy đồ, phí lưu kho, điểm thưởng và báo cáo

Hôm nay = `getToday()` (mặc định **2026-12-22**). Quy ước chung: xem `../CONVENTIONS.md`.

## 1. Lấy đồ

`POST /api/orders/{id}/pickup` body `{"paymentMethod":"CASH","lostWeightKg":0}` → `200 {"order":{...}}`.

- `paymentMethod` bắt buộc: `CASH`, `CARD`, `TRANSFER`, `E_WALLET`.
- `lostWeightKg` tuỳ chọn, số nguyên (xem mục 2).
- Số ngày trễ = `max(0, hôm nay − pickupDeadline)`.

| Trễ | Phí lưu kho (`storageFee`) | Điểm thưởng (`pointsEarned`) |
|---|---|---|
| 0 ngày (đúng hạn) | 0 | `washFee / 10.000` (làm tròn xuống) cộng vào `customers.points` |
| 1 ngày | 6.000 | 0 |
| n ngày (n ≥ 2) | `6.000 + 9.000 × (n − 1)` | 0 |

- **Trần phí lưu kho = `washFee`** của đơn: `storageFee = min(công thức, washFee)`.
- Khi lấy: `status = PICKED_UP`, `pickedUpDate` = hôm nay, `paymentMethod` lưu lại.
- Tổng thu = `washFee + rescheduleFee + storageFee`.
- Cập nhật đơn và điểm khách nằm trong **một transaction**.

### Thứ tự kiểm tra (dừng ở lỗi đầu tiên)

1. Đơn không tồn tại → `404`.
2. Không phải `READY` (kể cả chưa giặt xong `RECEIVED`, đã `PICKED_UP`, `CANCELLED`) → `409`.
3. `paymentMethod` thiếu/rỗng/sai → `400`.
4. `lostWeightKg` ngoài `0 … weightKg − 1` → `400`.
5. `lostWeightKg > 0` → `409` (xem mục 2).

### Ví dụ với dữ liệu gốc (hôm nay 2026-12-22)

| Đơn | Hạn lấy | Trễ | washFee | storageFee | Điểm |
|---|---|---|---|---|---|
| 12 | 12-22 | 0 | 140.000 | 0 | 14 |
| 13 | 12-20 | 2 | 135.000 | 15.000 | 0 |
| 14 | 12-18 | 4 | 180.000 | 33.000 | 0 |
| 15 | 12-15 | 7 | 40.000 | 40.000 (công thức 60.000, bị chặn trần) | 0 |

### Trường hợp biên

- Lấy đúng ngày hạn (trễ 0) vẫn được điểm.
- Đơn trễ không được điểm dù `washFee` lớn.
- `washFee` dưới 10.000 thì điểm 0 (làm tròn xuống).
- Lấy lần hai trên cùng đơn → `409`, không cộng điểm lần nữa.
- Body rỗng → `400` (thiếu `paymentMethod`).

## 2. Quyết định: đồ giặt bị thất lạc một phần

**Quyết định của dự án:** nếu `lostWeightKg > 0` thì **từ chối với `409`**, đơn **giữ nguyên `READY`**, không thu phí, không cộng điểm, không đổi gì trong cơ sở dữ liệu. Nhân viên phải xử lý bồi thường ngoài hệ thống trước, sau đó mới lấy đồ với `lostWeightKg` = 0 hoặc bỏ trống.

Lý do:
- Đề không có luật giảm tiền hay hoàn tiền khi thất lạc; tự đặt một công thức sẽ tạo số tiền sai không kiểm chứng được.
- Giữ `READY` cho phép làm lại sau khi nhân viên xử lý, không mất dữ liệu.
- `lostWeightKg` không hợp lệ (âm, hoặc ≥ `weightKg`, vì thất lạc toàn bộ không phải "một phần") là `400`, kiểm tra trước nên không nhầm với trường hợp thất lạc hợp lệ.

Không làm: giảm `washFee` theo kg, ghi nhận bồi thường, huỷ đơn khi thất lạc toàn bộ.

## 3. Báo cáo lấy đồ

`GET /api/reports/pickups?from=YYYY-MM-DD&to=YYYY-MM-DD` → `200`:

```json
{ "from":"...", "to":"...", "pickedUpCount":0, "lateCount":0, "totalAmount":0,
  "customers":[ { "customerId":1, "customerName":"...", "pickedUpCount":0, "lateCount":0,
                  "washFee":0, "rescheduleFee":0, "storageFee":0, "totalAmount":0, "pointsEarned":0 } ] }
```

- Chỉ tính đơn `PICKED_UP` có `pickedUpDate` trong `[from, to]` (**gồm cả hai đầu**).
- Gộp theo khách, sắp theo `customerId` tăng dần.
- Đơn "trễ" nếu `pickedUpDate > pickupDeadline`.
- `totalAmount` = tổng `washFee + rescheduleFee + storageFee`.
- Khoảng không có đơn nào → `200`, `pickedUpCount: 0`, `customers: []`.
- `from` hoặc `to` thiếu / sai định dạng / không có thật → `400`; `from > to` → `400`.

Ví dụ với dữ liệu gốc, `from=2026-12-01&to=2026-12-31`: `pickedUpCount` 6, `lateCount` 3 (đơn 18, 20, 22), `totalAmount` 800.000.

## 4. Giao diện

- Ở đơn `READY`: chọn hình thức thanh toán, ô tuỳ chọn "Kg thất lạc", nút "Lấy đồ". Chưa chọn thanh toán → banner lỗi, không gọi server.
- Thành công: banner nêu tổng thu, phí lưu kho, điểm; tải lại danh sách, danh sách khách (điểm) và báo cáo.
- Cột hiển thị: hạn lấy, phí lưu kho, điểm, thanh toán.
- Khu "Báo cáo lấy đồ": chọn từ ngày, đến ngày, nút "Xem báo cáo"; tóm tắt 3 số và bảng theo khách; sai tham số thì banner đỏ.

## 5. Không làm (ngoài phạm vi)

- Không đổi hay tạo thêm hình thức thanh toán; không xử lý thanh toán thật.
- Không hoàn điểm, không đổi điểm lấy ưu đãi.
- Không xuất báo cáo ra tệp, không biểu đồ.
- Không sửa dữ liệu `PICKED_UP` có sẵn.

## 6. Bằng chứng

Lệnh `curl` cho mục này nằm trong `submission.md` mục 4.
