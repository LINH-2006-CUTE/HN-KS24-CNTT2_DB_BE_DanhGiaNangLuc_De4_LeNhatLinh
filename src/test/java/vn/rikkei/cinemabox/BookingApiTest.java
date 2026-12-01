package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Showtime createTestShowtime(long price, int availableSeats) {
        Showtime s = new Showtime();
        s.setMovie(movieRepository.findById(9L).orElseThrow());
        s.setRoom(roomRepository.findById(1L).orElseThrow());
        s.setStartTime(LocalDateTime.of(2026, 12, 10, 19, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.saveAndFlush(s);
    }

    @Test
    void datVeThanhCong_tinhGiamGiaGoldVaTruGhe() throws Exception {
        Showtime showtime = createTestShowtime(85000L, 10);
        // Khách id=1 hạng GOLD, 3 vé * 85.000 = 255.000 -> giảm 5% còn 242.250
        String body = """
                { "customerId": 1, "showtimeId": %d, "quantity": 3 }
                """.formatted(showtime.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(1))
                .andExpect(jsonPath("$.showtimeId").value(showtime.getId()))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.totalAmount").value(242250))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(7, updated.getAvailableSeats());
    }

    @Test
    void thanhToanBiTuChoi_tra402VaHoanTacDuLieu() throws Exception {
        Showtime showtime = createTestShowtime(250000L, 10);
        long bookingsBefore = bookingRepository.count();

        // Khách id=2 hạng STANDARD, 5 vé * 250.000 = 1.250.000 > 1.000.000 -> FakePaymentGateway từ chối
        String body = """
                { "customerId": 2, "showtimeId": %d, "quantity": 5 }
                """.formatted(showtime.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        // Số ghế phải giữ nguyên và không có vé nào được lưu thêm
        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(10, after.getAvailableSeats());
        assertEquals(bookingsBefore, bookingRepository.count());
    }

    @Test
    void duLieuSai_khongTonTai_hetGhe_vaRangBuocCSDLGheKhongAm() throws Exception {
        Showtime showtime = createTestShowtime(80000L, 2);
        long bookingsBefore = bookingRepository.count();

        // quantity ngoài 1..5 -> 400 VALIDATION_FAILED
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": %d, "quantity": 6 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        // Khách / suất chiếu không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 9999, "showtimeId": %d, "quantity": 1 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": 9999, "quantity": 1 }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // Không đủ ghế -> 409 NOT_ENOUGH_SEATS
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": %d, "quantity": 3 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(2, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
        assertEquals(bookingsBefore, bookingRepository.count());

        // CSDL tự chặn available_seats âm (DB-JA1)
        assertThrows(DataAccessException.class, () ->
                jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtime.getId()));
    }

    @Test
    void huyVe_traLaiGheVaChanHuyLai() throws Exception {
        Showtime showtime = createTestShowtime(80000L, 5);
        String res = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 2, "showtimeId": %d, "quantity": 2 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long bookingId = Long.parseLong(res.replaceAll(".*\"id\":(\\d+).*", "$1"));

        assertEquals(3, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        // Huỷ lần 1 -> 200, status CANCELLED, ghế trả về 5
        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bookingId))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertEquals(5, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        // Huỷ lần 2 -> 409 INVALID_STATE
        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        // Vé không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings/99999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void dongThoiNhieuNguoiDatMotSuat_khongBanVuotGhe() throws Exception {
        Showtime showtime = createTestShowtime(80000L, 5);
        int threads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            Callable<Integer> task = () -> {
                ready.countDown();
                start.await();
                MvcResult result = mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        { "customerId": 2, "showtimeId": %d, "quantity": 1 }
                                        """.formatted(showtime.getId())))
                        .andReturn();
                return result.getResponse().getStatus();
            };
            futures.add(pool.submit(task));
        }

        ready.await();
        start.countDown();

        int ok201 = 0;
        int conflict409 = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 201) ok201++;
            else if (code == 409) conflict409++;
        }
        pool.shutdown();

        assertEquals(5, ok201);
        assertEquals(7, conflict409);
        assertEquals(0, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        List<Booking> confirmed = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(showtime.getId()) && "CONFIRMED".equals(b.getStatus()))
                .toList();
        assertEquals(5, confirmed.size());
        confirmed.forEach(b -> assertNotNull(b.getPaymentRef()));
    }

    @Test
    void dongThoiLanThanhToanLoi_maTraVeVaDuLieuVanDung() throws Exception {
        // Suất có 4 ghế, giá 250.000:
        // - Đặt 5 vé (1.250.000) nếu không đủ ghế -> 409; nếu đủ ghế (vd đặt 4? Không, 5 > 4 nên ta chọn 6 ghế ban đầu, giá 250.000)
        // Chọn 6 ghế, giá 250.000:
        //   + 3 luồng đặt 5 vé (1.250.000 > 1tr): khi còn >=5 ghế -> 402 PAYMENT_FAILED (hoàn tác, không mất ghế); khi còn <5 ghế -> 409 NOT_ENOUGH_SEATS
        //   + 6 luồng đặt 2 vé (500.000 <= 1tr): đúng 3 luồng thành công 201 (6 ghế), 3 luồng 409 NOT_ENOUGH_SEATS
        Showtime showtime = createTestShowtime(250000L, 6);
        int totalThreads = 9;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            final int qty = (i < 3) ? 5 : 2;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        { "customerId": 2, "showtimeId": %d, "quantity": %d }
                                        """.formatted(showtime.getId(), qty)))
                        .andReturn().getResponse().getStatus();
            }));
        }

        ready.await();
        start.countDown();

        int ok201 = 0;
        int failed402 = 0;
        int conflict409 = 0;
        int other = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 201) ok201++;
            else if (code == 402) failed402++;
            else if (code == 409) conflict409++;
            else other++;
        }
        pool.shutdown();

        assertEquals(0, other);
        // Cả 6 ghế phải được bán sạch cho các request hợp lệ (3 request * 2 vé = 6 vé),
        // không bị request thanh toán lỗi làm hụt ghế hay từ chối nhầm.
        assertEquals(3, ok201);
        assertTrue(failed402 + conflict409 == 6);

        int remainingSeats = showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats();
        int soldQty = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(showtime.getId()) && "CONFIRMED".equals(b.getStatus()))
                .mapToInt(Booking::getQuantity)
                .sum();
        assertEquals(0, remainingSeats);
        assertEquals(6, remainingSeats + soldQty);
    }

    @Test
    void dongThoiHaiSuatChieu_khongSuatNaoBanVuot() throws Exception {
        Showtime s1 = createTestShowtime(80000L, 4);
        Showtime s2 = createTestShowtime(90000L, 3);
        int threadsPerShowtime = 6;
        int totalThreads = threadsPerShowtime * 2;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            long targetShowtimeId = (i % 2 == 0) ? s1.getId() : s2.getId();
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        { "customerId": 2, "showtimeId": %d, "quantity": 1 }
                                        """.formatted(targetShowtimeId)))
                        .andReturn().getResponse().getStatus();
            }));
        }

        ready.await();
        start.countDown();

        int ok201 = 0;
        int conflict409 = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 201) ok201++;
            else if (code == 409) conflict409++;
        }
        pool.shutdown();

        assertEquals(7, ok201);
        assertEquals(5, conflict409);
        assertEquals(0, showtimeRepository.findById(s1.getId()).orElseThrow().getAvailableSeats());
        assertEquals(0, showtimeRepository.findById(s2.getId()).orElseThrow().getAvailableSeats());
    }
}
