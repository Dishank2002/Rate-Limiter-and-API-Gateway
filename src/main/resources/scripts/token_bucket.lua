-- Token Bucket Rate Limiting (lazy refill, atomic execution)
--
-- KEYS[1]  = bucket key  e.g. rl:tb:ip:1.2.3.4:/api/v1/search
-- ARGV[1]  = capacity        (integer  — max tokens the bucket holds)
-- ARGV[2]  = refill_per_sec  (float    — tokens added per second)
-- ARGV[3]  = now_ms          (integer  — current epoch milliseconds)
-- ARGV[4]  = ttl_seconds     (integer  — key expiry; use windowSeconds * 2)
--
-- Returns a 3-element array:
--   [1] allowed        1 = request permitted, 0 = request denied
--   [2] remaining      tokens left in bucket after this request
--   [3] retry_after_ms 0 if allowed; milliseconds until next token otherwise

local key         = KEYS[1]
local capacity    = tonumber(ARGV[1])
local refill_ps   = tonumber(ARGV[2])
local now         = tonumber(ARGV[3])
local ttl         = tonumber(ARGV[4])

-- Read current bucket state in one round-trip
local data        = redis.call('HMGET', key, 'tokens', 'last_refill')
local tokens      = tonumber(data[1])
local last_refill = tonumber(data[2])

-- First ever request for this identity+route — bucket starts full
if tokens == nil then
    local remaining = capacity - 1
    redis.call('HMSET', key, 'tokens', tostring(remaining), 'last_refill', tostring(now))
    redis.call('EXPIRE', key, ttl)
    return {1, remaining, 0}
end

-- Lazy refill: add tokens proportional to time elapsed since last request
local elapsed_sec    = (now - last_refill) / 1000.0
local refill_amount  = elapsed_sec * refill_ps
tokens = math.min(capacity, tokens + refill_amount)

if tokens >= 1.0 then
    tokens = tokens - 1
    local remaining = math.floor(tokens)
    redis.call('HMSET', key, 'tokens', tostring(tokens), 'last_refill', tostring(now))
    redis.call('EXPIRE', key, ttl)
    return {1, remaining, 0}
else
    -- Time (ms) until the deficit recovers to 1 full token
    local wait_ms = math.ceil((1.0 - tokens) / refill_ps * 1000.0)
    redis.call('HMSET', key, 'tokens', tostring(tokens), 'last_refill', tostring(now))
    redis.call('EXPIRE', key, ttl)
    return {0, 0, wait_ms}
end
