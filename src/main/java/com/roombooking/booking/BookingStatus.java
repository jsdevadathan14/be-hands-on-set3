package com.roombooking.booking;

public enum BookingStatus {
    /** Holds the room and makes its attendees busy. */
    ACTIVE,
    /** Kept for history; no longer blocks the room or its attendees. */
    CANCELLED
}
