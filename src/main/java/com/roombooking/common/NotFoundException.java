package com.roombooking.common;

/** An unknown resource (room, booking): mapped to 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
