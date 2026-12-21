package com.roombooking.room;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    /**
     * Loads the room with a row lock (SELECT … FOR UPDATE), held until the transaction ends. Every
     * booking create for a room takes this lock first, so overlap check + insert run one at a time per
     * room, even across app instances sharing the database. Different rooms don't block each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "10000"))
    @Query("select r from Room r where r.id = :id")
    Optional<Room> findByIdForUpdate(@Param("id") Long id);

    List<Room> findAllByOrderByNameAsc();

    List<Room> findByActiveTrueAndCapacityGreaterThanEqualOrderByCapacityAscNameAsc(int minCapacity);
}
