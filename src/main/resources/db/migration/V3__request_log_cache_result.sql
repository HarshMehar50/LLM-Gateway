-- EXACT, MISS or BYPASS. Null if the request got no answer.
alter table request_log add column cache_result varchar(20);
