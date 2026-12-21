package com.roombooking.booking;

import com.roombooking.room.Room;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

/** A room booking over the half-open interval [startTime, endTime), in office wall-clock time. */
@Entity
@Table(name = "booking")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "organiser_email", nullable = false, length = 254)
    private String organiserEmail;

    /** Always contains the organiser. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "booking_attendee", joinColumns = @JoinColumn(name = "booking_id"))
    @Column(name = "email", nullable = false, length = 254)
    private Set<String> attendees = new LinkedHashSet<>();

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BookingStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Client-sent Idempotency-Key of the create request (UNIQUE), or null when none was sent. */
    @Column(name = "idempotency_key", length = 100, unique = true)
    private String idempotencyKey;

    /** SHA-256 of the normalised create request, to spot a key reused with a different request. */
    @Column(name = "request_hash", length = 64)
    private String requestHash;

    protected Booking() {
    }

    public Booking(Room room, String title, String organiserEmail, Set<String> attendees,
                   LocalDateTime startTime, LocalDateTime endTime, Instant createdAt,
                   String idempotencyKey, String requestHash) {
        this.room = room;
        this.title = title;
        this.organiserEmail = organiserEmail;
        this.attendees = new LinkedHashSet<>(attendees);
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = BookingStatus.ACTIVE;
        this.createdAt = createdAt;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
    }

    public void cancel() {
        this.status = BookingStatus.CANCELLED;
    }

    public Long getId() {
        return id;
    }

    public Room getRoom() {
        return room;
    }

    public String getTitle() {
        return title;
    }

    public String getOrganiserEmail() {
        return organiserEmail;
    }

    public Set<String> getAttendees() {
        return attendees;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }
}
