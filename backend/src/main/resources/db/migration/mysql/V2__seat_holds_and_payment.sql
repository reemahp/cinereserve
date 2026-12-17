-- v0.2: seats are first HELD for a few minutes, then BOOKED when the (mock) payment succeeds.
alter table bookings modify status enum ('CANCELLED','CONFIRMED','EXPIRED','PENDING_PAYMENT') not null;
alter table show_seats modify status enum ('AVAILABLE','BOOKED','HELD') not null;

alter table bookings add column expires_at datetime(6);
alter table bookings add column paid_at datetime(6);
alter table bookings add column payment_reference varchar(40);

create index idx_bookings_status_expires on bookings (status, expires_at);
