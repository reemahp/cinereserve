-- v0.4: seat tiers with a price per tier for every show.
alter table seats add column tier varchar(20) default 'STANDARD' not null;

alter table shows add column premium_price numeric(10,2);
alter table shows add column recliner_price numeric(10,2);
-- Existing shows: premium = 1.5 x standard, recliner = 2 x standard (the same defaults the API uses).
update shows set premium_price = round(price * 1.5, 2), recliner_price = round(price * 2, 2);
alter table shows alter column premium_price set not null;
alter table shows alter column recliner_price set not null;
