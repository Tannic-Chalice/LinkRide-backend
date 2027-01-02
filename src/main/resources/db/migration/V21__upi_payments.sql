-- What each side said about a payment. LinkRide moves no money.
ALTER TABLE bookings
    ADD COLUMN payment_method      VARCHAR(8),
    ADD COLUMN payment_reference   VARCHAR(12),
    ADD COLUMN paid_amount         NUMERIC(10, 2),
    ADD COLUMN payment_disputed_at TIMESTAMPTZ;

ALTER TABLE users ADD COLUMN upi_id VARCHAR(100);
