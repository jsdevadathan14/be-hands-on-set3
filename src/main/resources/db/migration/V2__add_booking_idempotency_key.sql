-- Safe retries: a client-sent Idempotency-Key identifies one booking request. UNIQUE makes the
-- database reject a second booking with the same key even across app instances. request_hash
-- detects a key reused with a different request.
ALTER TABLE booking ADD COLUMN idempotency_key VARCHAR(100);
ALTER TABLE booking ADD COLUMN request_hash VARCHAR(64);
ALTER TABLE booking ADD CONSTRAINT uk_booking_idempotency_key UNIQUE (idempotency_key);
