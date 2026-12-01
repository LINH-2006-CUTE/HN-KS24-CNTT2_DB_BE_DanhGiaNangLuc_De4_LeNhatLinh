package vn.rikkei.cinemabox.booking;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.rikkei.cinemabox.common.InvalidStateException;
import vn.rikkei.cinemabox.common.NotEnoughSeatsException;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;
    private final TransactionTemplate transactionTemplate;
    private final ConcurrentHashMap<Long, ReentrantLock> showtimeLocks = new ConcurrentHashMap<>();

    public BookingService(
            BookingRepository bookingRepository,
            CustomerRepository customerRepository,
            ShowtimeRepository showtimeRepository,
            PaymentGateway paymentGateway,
            PlatformTransactionManager transactionManager) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public BookingResponse create(CreateBookingRequest req) {
        ReentrantLock lock = showtimeLocks.computeIfAbsent(req.showtimeId(), id -> new ReentrantLock(true));
        lock.lock();
        try {
            return transactionTemplate.execute(status -> createInTransaction(req));
        } finally {
            lock.unlock();
        }
    }

    public BookingResponse cancel(Long bookingId) {
        Long showtimeId = bookingRepository.findShowtimeIdById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + bookingId));
        ReentrantLock lock = showtimeLocks.computeIfAbsent(showtimeId, id -> new ReentrantLock(true));
        lock.lock();
        try {
            return transactionTemplate.execute(status -> cancelInTransaction(bookingId));
        } finally {
            lock.unlock();
        }
    }

    private BookingResponse createInTransaction(CreateBookingRequest req) {
        Customer customer = customerRepository.findById(req.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + req.customerId()));
        Showtime showtime = showtimeRepository.findByIdForUpdate(req.showtimeId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + req.showtimeId()));

        if (showtime.getAvailableSeats() < req.quantity()) {
            throw new NotEnoughSeatsException("Suất chiếu không còn đủ ghế");
        }

        long baseAmount = showtime.getPrice() * req.quantity();
        long totalAmount = "GOLD".equals(customer.getMemberLevel())
                ? (baseAmount * 95) / 100
                : baseAmount;

        // Trừ ghế trước khi gọi cổng thanh toán; nếu thanh toán lỗi (RuntimeException), transaction tự rollback.
        showtime.setAvailableSeats(showtime.getAvailableSeats() - req.quantity());
        showtimeRepository.saveAndFlush(showtime);

        String paymentRef = paymentGateway.charge(customer.getId(), totalAmount);

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(req.quantity());
        booking.setTotalAmount(totalAmount);
        booking.setStatus("CONFIRMED");
        booking.setPaymentRef(paymentRef);

        Booking saved = bookingRepository.saveAndFlush(booking);
        return BookingResponse.from(saved);
    }

    private BookingResponse cancelInTransaction(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + bookingId));

        if (!"CONFIRMED".equals(booking.getStatus())) {
            throw new InvalidStateException("Chỉ có thể huỷ vé ở trạng thái CONFIRMED");
        }

        Showtime showtime = showtimeRepository.findByIdForUpdate(booking.getShowtime().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu"));

        showtime.setAvailableSeats(showtime.getAvailableSeats() + booking.getQuantity());
        showtimeRepository.saveAndFlush(showtime);

        booking.setStatus("CANCELLED");
        Booking saved = bookingRepository.saveAndFlush(booking);
        return BookingResponse.from(saved);
    }
}
