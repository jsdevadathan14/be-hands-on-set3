package com.roombooking.common;

/** A request that clashes with the current state (e.g. an overlapping booking): mapped to 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
