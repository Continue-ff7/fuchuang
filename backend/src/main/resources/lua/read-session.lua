if redis.call('exists', KEYS[1]) == 0 then return {} end
redis.call('expire', KEYS[1], ARGV[1])
return redis.call('hgetall', KEYS[1])
