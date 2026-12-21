package com.roombooking.booking;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @EntityGraph(attributePaths = {"room", "attendees"})
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findDetailedById(@Param("id") Long id);

    /**
     * Active bookings in the room that overlap [start, end). Half-open intervals: a booking ending
     * exactly at {@code start} does not overlap, so back-to-back bookings are allowed.
     */
    @Query("""
            select b from Booking b
            where b.room.id = :roomId
              and b.status = com.roombooking.booking.BookingStatus.ACTIVE
              and b.startTime < :end and b.endTime > :start
            order by b.startTime, b.id""")
    List<Booking> findClashes(@Param("roomId") Long roomId, @Param("start") LocalDateTime start,
                              @Param("end") LocalDateTime end, Limit limit);

    /** Active bookings in the room that start within [dayStart, nextDayStart), in time order. */
    @EntityGraph(attributePaths = {"room", "attendees"})
    @Query("""
            select b from Booking b
            where b.room.id = :roomId
              and b.status = com.roombooking.booking.BookingStatus.ACTIVE
              and b.startTime >= :dayStart and b.startTime < :nextDayStart
            order by b.startTime, b.id""")
    List<Booking> findActiveForRoomOnDay(@Param("roomId") Long roomId,
                                         @Param("dayStart") LocalDateTime dayStart,
                                         @Param("nextDayStart") LocalDateTime nextDayStart);
}
