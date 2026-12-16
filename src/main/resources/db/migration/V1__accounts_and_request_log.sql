create table team (
    id         bigint generated always as identity primary key,
    name       varchar(100) not null unique,
    created_at timestamptz  not null default now()
);

-- "user" is a reserved word in Postgres.
create table app_user (
    id         bigint generated always as identity primary key,
    team_id    bigint       not null references team,
    name       varchar(100) not null,
    created_at timestamptz  not null default now(),
    unique (team_id, name),
    unique (id, team_id)
);

create table api_key (
    id         bigint generated always as identity primary key,
    team_id    bigint       not null references team,
    user_id    bigint, -- null for a key that the whole team shares
    name       varchar(100) not null,
    key_prefix varchar(10)  not null, -- to recognise a key in a list
    key_hash   char(64)     not null unique, -- SHA-256; the key itself is never stored
    created_at timestamptz  not null default now(),
    revoked_at timestamptz,
    foreign key (user_id, team_id) references app_user (id, team_id)
);
create index on api_key (team_id);

create table request_log (
    id              bigint generated always as identity primary key,
    created_at      timestamptz  not null default now(),
    api_key_id      bigint       not null references api_key,
    requested_model varchar(100), -- null if the request was not valid
    answered_model  varchar(100), -- this and the next four are null if no model answered
    provider        varchar(50),
    provider_model  varchar(100),
    finish_reason   varchar(20),
    input_tokens    bigint,
    output_tokens   bigint,
    attempts        int          not null, -- provider calls made, over all models
    status          int          not null, -- HTTP status returned to the caller
    error           varchar(50), -- kind of provider failure
    latency_ms      bigint       not null
);
create index on request_log (created_at);
create index on request_log (api_key_id, created_at);
