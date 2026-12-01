package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class FresherSqlTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String readSql(String relativePath) throws Exception {
        String raw = Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
        return raw.replaceAll("(?m)^--.*$", "").trim();
    }

    @Test
    void f1_refundsTable_rangBuocDayDu() throws Exception {
        jdbcTemplate.execute("DROP TABLE IF EXISTS refunds");
        try {
            jdbcTemplate.execute(readSql("sql/fresher/f1_refunds.sql"));

            jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (1, 100000, 'Bận việc')");
            Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM refunds WHERE booking_id = 1");
            assertEquals(1L, ((Number) row.get("id")).longValue());
            assertEquals("PENDING", row.get("status"));
            assertNotNull(row.get("created_at"));

            jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason, status) VALUES (2, 50000, ?, 'APPROVED')", "a".repeat(200));
            jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason, status) VALUES (3, 50000, 'Huỷ', 'REJECTED')");

            assertThrows(DataAccessException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (99999, 50000, 'Lý do')"));
            assertThrows(DataAccessException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (4, 0, 'Lý do')"));
            assertThrows(DataAccessException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason, status) VALUES (4, 50000, 'Lý do', 'CANCELLED')"));
            assertThrows(DataAccessException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (1, 50000, 'Trùng')"));
            assertThrows(DataAccessException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (4, 50000, NULL)"));
            assertThrows(DataAccessException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (4, 50000, ?)", "b".repeat(201)));
        } finally {
            jdbcTemplate.execute("DROP TABLE IF EXISTS refunds");
        }
    }

    @Test
    void f2_doanhThuTheoNgay_dungSoLieuCotVaSapXep() throws Exception {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/fresher/f2_doanh_thu_theo_ngay.sql"));
        assertEquals(3, rows.size());
        assertEquals(List.of("NGAY", "SO_LUOT_DAT", "DOANH_THU"),
                rows.get(0).keySet().stream().map(String::toUpperCase).toList());

        assertEquals(Date.valueOf("2026-12-04"), rows.get(0).get("ngay"));
        assertEquals(4L, ((Number) rows.get(0).get("so_luot_dat")).longValue());
        assertEquals(1331000L, ((Number) rows.get(0).get("doanh_thu")).longValue());

        assertEquals(Date.valueOf("2026-12-05"), rows.get(1).get("ngay"));
        assertEquals(8L, ((Number) rows.get(1).get("so_luot_dat")).longValue());
        assertEquals(1709500L, ((Number) rows.get(1).get("doanh_thu")).longValue());

        assertEquals(Date.valueOf("2026-12-06"), rows.get(2).get("ngay"));
        assertEquals(1L, ((Number) rows.get(2).get("so_luot_dat")).longValue());
        assertEquals(170000L, ((Number) rows.get(2).get("doanh_thu")).longValue());
    }

    @Test
    void f3_phongNhieuSuat_dungTapPhongCotVaSapXep() throws Exception {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(readSql("sql/fresher/f3_phong_nhieu_suat.sql"));
        assertEquals(4, rows.size());
        assertEquals(List.of("ROOM_NAME", "SO_SUAT", "TONG_GHE_TRONG"),
                rows.get(0).keySet().stream().map(String::toUpperCase).toList());

        assertEquals("Phòng 1", rows.get(0).get("room_name"));
        assertEquals(4L, ((Number) rows.get(0).get("so_suat")).longValue());
        assertEquals(199L, ((Number) rows.get(0).get("tong_ghe_trong")).longValue());

        assertEquals("Phòng IMAX", rows.get(1).get("room_name"));
        assertEquals(4L, ((Number) rows.get(1).get("so_suat")).longValue());
        assertEquals(148L, ((Number) rows.get(1).get("tong_ghe_trong")).longValue());

        assertEquals("Phòng 2", rows.get(2).get("room_name"));
        assertEquals(3L, ((Number) rows.get(2).get("so_suat")).longValue());
        assertEquals(125L, ((Number) rows.get(2).get("tong_ghe_trong")).longValue());

        assertEquals("Phòng 3", rows.get(3).get("room_name"));
        assertEquals(3L, ((Number) rows.get(3).get("so_suat")).longValue());
        assertEquals(80L, ((Number) rows.get(3).get("tong_ghe_trong")).longValue());
    }
}
