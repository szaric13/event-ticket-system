-- Return tickets only if the counter is loaded. INCRBY on a missing key would create a wrong, permanent one.
if redis.call('EXISTS', KEYS[1]) == 1 then
    redis.call('INCRBY', KEYS[1], ARGV[1])
end
return 1
