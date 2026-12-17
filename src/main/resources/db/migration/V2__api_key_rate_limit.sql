-- Null means the gateway's default.
alter table api_key
    add column requests_per_minute int check (requests_per_minute > 0),
    add column burst               int check (burst > 0);
