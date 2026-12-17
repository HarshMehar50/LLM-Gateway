-- Takes one token from the bucket in KEYS[1]. Redis runs a script as one step, so concurrent requests can't both take
-- the last token. Uses the clock of Redis, so several gateways agree on the time.
-- ARGV: capacity, tokens added per minute
-- Returns 0 if a token was taken, otherwise the milliseconds until there is one.
local capacity = tonumber(ARGV[1])
local per_minute = tonumber(ARGV[2])
local time = redis.call('TIME')
local now = time[1] * 1000 + math.floor(time[2] / 1000)

local bucket = redis.call('HMGET', KEYS[1], 'tokens', 'updated')
local tokens = tonumber(bucket[1]) or capacity
local updated = tonumber(bucket[2]) or now
tokens = math.min(capacity, tokens + math.max(0, now - updated) * per_minute / 60000)

local wait = 0
if tokens >= 1 then
    tokens = tokens - 1
else
    wait = math.ceil((1 - tokens) * 60000 / per_minute)
end

redis.call('HSET', KEYS[1], 'tokens', tokens, 'updated', now)
-- Once the bucket would be full again, forgetting it changes nothing.
redis.call('PEXPIRE', KEYS[1], math.ceil(capacity * 60000 / per_minute) + 1000)
return wait
