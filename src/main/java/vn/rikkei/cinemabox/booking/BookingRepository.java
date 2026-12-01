package vn.rikkei.cinemabox.booking;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("SELECT b.showtime.id FROM Booking b WHERE b.id = :id")
    Optional<Long> findShowtimeIdById(@Param("id") Long id);
}
