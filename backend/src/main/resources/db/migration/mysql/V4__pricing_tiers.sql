-- v0.4: seat tiers with a price per tier for every show.
alter table seats add column tier enum ('PREMIUM','RECLINER','STANDARD') default 'STANDARD' not null;

alter table shows add column premium_price decimal(10,2);
alter table shows add column recliner_price decimal(10,2);
update shows set premium_price = round(price * 1.5, 2), recliner_price = round(price * 2, 2);
alter table shows modify premium_price decimal(10,2) not null;
alter table shows modify recliner_price decimal(10,2) not null;
