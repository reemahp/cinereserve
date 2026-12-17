-- v0.2: seats are first HELD for a few minutes, then BOOKED when the (mock) payment succeeds.
--   bookings.status   adds PENDING_PAYMENT and EXPIRED
--   show_seats.status adds HELD

-- Databases created by v0.1 (Hibernate ddl-auto) have CHECK constraints on the enum columns. Drop them.
alter table bookings drop constraint if exists bookings_status_check;
alter table show_seats drop constraint if exists show_seats_status_check;

alter table bookings add column expires_at timestamp(6) with time zone;
alter table bookings add column paid_at timestamp(6) with time zone;
alter table bookings add column payment_reference varchar(40);

-- The expiry job looks for "PENDING_PAYMENT and expires_at < now".
create index idx_bookings_status_expires on bookings (status, expires_at);
