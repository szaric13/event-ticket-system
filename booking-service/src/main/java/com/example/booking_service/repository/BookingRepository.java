package com.example.booking_service.repository;

import com.example.booking_service.model.Booking;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    Optional<Booking> findByUserIdAndIdempotencyKey(String userId, String idempotencyKey);

    Optional<Booking> findByIdAndUserId(Long id, String userId);

    List<Booking> findByUserIdOrderByIdDesc(String userId, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> lockById(Long id);

    /** SKIP LOCKED lets several instances sweep at once: each takes rows no other instance is working on. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM bookings
            WHERE status IN ('RESERVING', 'PENDING') AND expires_at <= :now
            ORDER BY expires_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED""")
    List<Booking> lockOverdue(Instant now, int limit);
}
