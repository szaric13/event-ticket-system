-- Atomically take ARGV[1] tickets from the counter at KEYS[1].
-- Returns 1 when taken, 0 when there are too few, -1 when the counter is not loaded.
local available = redis.call('GET', KEYS[1])
if not available then
    return -1
end
if tonumber(available) < tonumber(ARGV[1]) then
    return 0
end
redis.call('DECRBY', KEYS[1], ARGV[1])
return 1
