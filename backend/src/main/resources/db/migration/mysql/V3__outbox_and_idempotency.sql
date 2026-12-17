-- v0.3: transactional outbox + idempotency keys (see the postgresql folder for comments).
create table outbox_events (
    id bigint not null auto_increment,
    aggregate_id varchar(64) not null,
    topic varchar(100) not null,
    payload varchar(4000) not null,
    created_at datetime(6) not null,
    published_at datetime(6),
    attempts integer not null,
    last_error varchar(500),
    primary key (id)
) engine=InnoDB;
create index idx_outbox_unpublished on outbox_events (published_at, id);

create table idempotency_keys (
    id bigint not null auto_increment,
    user_id bigint not null,
    idem_key varchar(100) not null,
    request_hash varchar(64) not null,
    response_status integer,
    response_body varchar(4000),
    created_at datetime(6) not null,
    primary key (id),
    constraint uk_idempotency_user_key unique (user_id, idem_key)
) engine=InnoDB;
create index idx_idempotency_created on idempotency_keys (created_at);
