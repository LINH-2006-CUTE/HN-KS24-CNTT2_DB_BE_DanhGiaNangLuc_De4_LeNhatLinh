# Bài làm CinemaBox – Database + Backend

Họ tên:
Mã sinh viên:
Lớp:

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/movies/{id}/showtimes
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Em kết hợp khoá theo từng suất chiếu ở tầng ứng dụng (`ConcurrentHashMap<Long, ReentrantLock>` với fair lock) bao bên ngoài `TransactionTemplate`, và khoá bi quan `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE` qua `ShowtimeRepository.findByIdForUpdate`) bên trong transaction, đồng thời bổ sung ràng buộc `CHECK (available_seats >= 0)` ngay trong `schema.sql`. Nhờ tách khoá theo `showtimeId`, các suất chiếu khác nhau vẫn xử lý song song bình thường, còn các luồng đặt cùng một suất chiếu phải xếp hàng tuần tự và transaction chỉ mở khi đã giữ khoá (tránh chiếm dụng connection pool trong lúc chờ và đảm bảo transaction commit xong trước khi nhả khoá). Cách này đã được kiểm chứng bằng các bài test đa luồng trong `BookingApiTest` (nhiều luồng cùng đặt 1 suất, nhiều luồng đặt đồng thời 2 suất, và nhiều luồng lẫn giao dịch bị thanh toán từ chối).

### Cách bạn hoàn tác khi thanh toán lỗi

Trong `BookingService.createInTransaction`, sau khi kiểm tra khách hàng, suất chiếu và trừ `available_seats` (gọi `saveAndFlush`), hệ thống mới gọi `PaymentGateway.charge(customerId, totalAmount)`. Khi cổng thanh toán ném `PaymentFailedException` (một `RuntimeException`), `TransactionTemplate` tự động rollback toàn bộ giao dịch, hoàn nguyên `available_seats` về giá trị trước đó và không chèn bất kỳ bản ghi `bookings` nào; đồng thời `GlobalExceptionHandler` bắt `PaymentFailedException` và trả mã HTTP `402 PAYMENT_FAILED`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- `MovieShowtimeAndSqlInternTest`:
  - `i1_phimTuoiLon_dungDongCotVaSapXep`: kiểm tra truy vấn I1 lọc phim T16/T18, đúng cột và sắp xếp.
  - `i2_suatPhimHanhDong_dungDongCotVaSapXep`: kiểm tra truy vấn I2 JOIN 3 bảng, lọc `ACTION` và khoảng ngày 04–06/12/2026.
  - `i3_veNgay0512_dungDongCotVaSapXep`: kiểm tra truy vấn I3 JOIN 4 bảng, vé `CONFIRMED` ngày 05/12/2026.
  - `getShowtimes_phimCoSuatChieu_tra200Dung5TruongVaThuTu`: kiểm tra `GET /api/movies/1/showtimes` trả 200, đủ 5 trường, định dạng `yyyy-MM-ddTHH:mm:ss` và thứ tự `startTime` tăng dần.
  - `getShowtimes_phimChuaCoSuat_tra200MangRong`: kiểm tra phim có nhưng chưa có suất trả `200 []`.
  - `getShowtimes_phimKhongTonTai_tra404NotFound`: kiểm tra phim không tồn tại trả `404 NOT_FOUND`.
- `FresherSqlTest`:
  - `f1_refundsTable_rangBuocDayDu`: kiểm tra `CREATE TABLE refunds` đủ cột, giá trị mặc định, `FK`, `UNIQUE`, `CHECK`, `NOT NULL`, độ dài `reason`.
  - `f2_doanhThuTheoNgay_dungSoLieuCotVaSapXep`: kiểm tra F2 gom nhóm vé `CONFIRMED` theo ngày chiếu.
  - `f3_phongNhieuSuat_dungTapPhongCotVaSapXep`: kiểm tra F3 lọc phòng có từ 3 suất trở lên, đúng cột và thứ tự.
- `CustomerApiTest`:
  - `taoKhachHangHopLe_docLaiVaTrungEmailTra409`: kiểm tra `POST /api/customers` (201, mặc định `STANDARD`), `GET /api/customers/{id}` (200) và trùng email trả `409 CONFLICT`.
  - `validateVaLoiDauVao_tra400KhongLuu`: kiểm tra validate trả `400 VALIDATION_FAILED` kèm `details`, JSON hỏng trả `400 BAD_REQUEST`, id không tồn tại trả `404 NOT_FOUND`.
  - `phanTrangLocVaThamSoSai`: kiểm tra phân trang mặc định `page=0, size=6`, trang cuối, trang vượt quá, lọc `memberLevel`, và các tham số sai trả `400 BAD_REQUEST`.
- `BookingApiTest`:
  - `datVeThanhCong_tinhGiamGiaGoldVaTruGhe`: kiểm tra `POST /api/bookings` trả `201`, giảm 5% cho hạng `GOLD` và trừ đúng số ghế.
  - `thanhToanBiTuChoi_tra402VaHoanTacDuLieu`: kiểm tra khi `FakePaymentGateway` từ chối (`> 1.000.000đ`), API trả `402 PAYMENT_FAILED`, số ghế và bảng `bookings` được hoàn tác hoàn toàn.
  - `duLieuSai_khongTonTai_hetGhe_vaRangBuocCSDLGheKhongAm`: kiểm tra lỗi `400 VALIDATION_FAILED`, `404 NOT_FOUND`, `409 NOT_ENOUGH_SEATS` và ràng buộc CSDL chặn `available_seats < 0`.
  - `huyVe_traLaiGheVaChanHuyLai`: kiểm tra `POST /api/bookings/{id}/cancel` chuyển trạng thái `CANCELLED`, trả lại ghế, và huỷ lại trả `409 INVALID_STATE`.
  - `dongThoiNhieuNguoiDatMotSuat_khongBanVuotGhe`: kiểm tra 12 luồng đồng thời đặt 1 suất có 5 ghế — đúng 5 luồng `201`, 7 luồng `409`, không bán vượt ghế.
  - `dongThoiLanThanhToanLoi_maTraVeVaDuLieuVanDung`: kiểm tra đồng thời các luồng hợp lệ lẫn luồng vượt hạn mức thanh toán — các luồng hợp lệ không bị từ chối nhầm, số ghế còn lại + số vé `CONFIRMED` khớp ban đầu.
  - `dongThoiHaiSuatChieu_khongSuatNaoBanVuot`: kiểm tra 12 luồng đồng thời đặt vào 2 suất chiếu khác nhau — không suất nào bán vượt ghế.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách tổ chức khoá và transaction khi nhiều request đặt vé cùng lúc có gọi `FakePaymentGateway` mất 80ms | Dùng `ConcurrentHashMap<Long, ReentrantLock>` theo `showtimeId` bọc ngoài `TransactionTemplate` kết hợp `PESSIMISTIC_WRITE` trong DB | Giữ hoàn toàn và sửa bổ sung fair lock `new ReentrantLock(true)`; đã kiểm chứng bằng 3 test đa luồng (`dongThoiNhieuNguoiDatMotSuat`, `dongThoiLanThanhToanLoi`, `dongThoiHaiSuatChieu`) chạy xanh |
| 2 | Cách hoàn tác dữ liệu khi thanh toán bị từ chối | Trừ ghế và `saveAndFlush` trước khi gọi `PaymentGateway.charge`, để `PaymentFailedException` kích hoạt rollback của `TransactionTemplate` | Giữ và kiểm chứng bằng test `thanhToanBiTuChoi_tra402VaHoanTacDuLieu` xác nhận `available_seats` giữ nguyên và không sinh dòng `bookings` |
| 3 | Cách kiểm tra và hoàn thiện xử lý lỗi chung `ApiError` và test tự động cho API khách hàng và đặt vé | Bổ sung handler trong `GlobalExceptionHandler` cho `VALIDATION_FAILED`, `BAD_REQUEST`, `CONFLICT`, `NOT_ENOUGH_SEATS`, `PAYMENT_FAILED`, `INVALID_STATE` và tách test theo từng nhóm | Giữ các handler và sửa bổ sung thêm ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql` cùng test `duLieuSai_khongTonTai_hetGhe_vaRangBuocCSDLGheKhongAm` |
