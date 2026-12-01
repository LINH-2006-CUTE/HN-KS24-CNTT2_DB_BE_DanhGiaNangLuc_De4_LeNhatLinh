package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class MovieShowtimeAndSqlInternTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String readSql(String relativePath) throws Exception {
        String raw = Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
        return raw.replaceAll("(?m)^--.*$", "").trim();
    }

    @Test
    void i1_phimTuoiLon_dungDongCotVaSapXep() throws Exception {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/intern/i1_phim_tuoi_lon.sql"));
        assertEquals(3, rows.size());
        assertEquals(List.of("TITLE", "AGE_RATING", "DURATION_MIN"),
                rows.get(0).keySet().stream().map(String::toUpperCase).toList());
        assertEquals("Ngôi Nhà Trong Sương", rows.get(0).get("title"));
        assertEquals("T18", rows.get(0).get("age_rating"));
        assertEquals("Hành Tinh Cát Đỏ", rows.get(1).get("title"));
        assertEquals("T16", rows.get(1).get("age_rating"));
        assertEquals("Mật Mã Biển Đông", rows.get(2).get("title"));
        assertEquals("T16", rows.get(2).get("age_rating"));
    }

    @Test
    void i2_suatPhimHanhDong_dungDongCotVaSapXep() throws Exception {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/intern/i2_suat_phim_hanh_dong.sql"));
        assertEquals(7, rows.size());
        assertEquals(List.of("TITLE", "ROOM_NAME", "START_TIME"),
                rows.get(0).keySet().stream().map(String::toUpperCase).toList());
        assertEquals("Mật Mã Biển Đông", rows.get(0).get("title"));
        assertEquals("Phòng 2", rows.get(0).get("room_name"));
        assertEquals(Timestamp.valueOf("2026-12-04 17:00:00"), rows.get(0).get("start_time"));
        assertEquals("Hành Tinh Cát Đỏ", rows.get(6).get("title"));
        assertEquals(Timestamp.valueOf("2026-12-06 20:00:00"), rows.get(6).get("start_time"));
    }

    @Test
    void i3_veNgay0512_dungDongCotVaSapXep() throws Exception {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/intern/i3_ve_ngay_05_12.sql"));
        assertEquals(8, rows.size());
        assertEquals(List.of("BOOKING_ID", "FULL_NAME", "TITLE", "START_TIME", "QUANTITY"),
                rows.get(0).keySet().stream().map(String::toUpperCase).toList());
        assertEquals(13L, ((Number) rows.get(0).get("booking_id")).longValue());
        assertEquals(Timestamp.valueOf("2026-12-05 00:00:00"), rows.get(0).get("start_time"));
        // Hai vé cùng lúc 09:30:00: booking_id 2 trước booking_id 12
        assertEquals(2L, ((Number) rows.get(1).get("booking_id")).longValue());
        assertEquals(12L, ((Number) rows.get(2).get("booking_id")).longValue());
        // Hai vé cùng lúc 14:00:00: booking_id 5 trước booking_id 6
        assertEquals(5L, ((Number) rows.get(3).get("booking_id")).longValue());
        assertEquals(6L, ((Number) rows.get(4).get("booking_id")).longValue());
        assertEquals(14L, ((Number) rows.get(7).get("booking_id")).longValue());
        assertEquals(Timestamp.valueOf("2026-12-05 21:45:00"), rows.get(7).get("start_time"));
    }

    @Test
    void getShowtimes_phimCoSuatChieu_tra200Dung5TruongVaThuTu() throws Exception {
        mvc.perform(get("/api/movies/1/showtimes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].roomName").value("Phòng IMAX"))
                .andExpect(jsonPath("$[0].startTime").value("2026-12-04T19:00:00"))
                .andExpect(jsonPath("$[0].price").value(120000))
                .andExpect(jsonPath("$[0].availableSeats").value(35))
                .andExpect(jsonPath("$[1].id").value(4))
                .andExpect(jsonPath("$[1].roomName").value("Phòng IMAX"))
                .andExpect(jsonPath("$[1].startTime").value("2026-12-05T14:00:00"))
                .andExpect(jsonPath("$[1].price").value(120000))
                .andExpect(jsonPath("$[1].availableSeats").value(48));

        assertTrue(true);
    }

    @Test
    void getShowtimes_phimChuaCoSuat_tra200MangRong() throws Exception {
        mvc.perform(get("/api/movies/9/showtimes"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void getShowtimes_phimKhongTonTai_tra404NotFound() throws Exception {
        mvc.perform(get("/api/movies/9999/showtimes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/movies/9999/showtimes"));
    }
}
