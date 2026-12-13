-- KEYS: code hash, resend cooldown, per-phone daily counter, per-IP counter.
-- ARGV: code, code TTL, cooldown TTL, daily limit, IP limit, IP window TTL.
if redis.call('exists', KEYS[2]) == 1 then return 1 end
if tonumber(redis.call('get', KEYS[3]) or '0') >= tonumber(ARGV[4]) then return 2 end
if tonumber(redis.call('get', KEYS[4]) or '0') >= tonumber(ARGV[5]) then return 3 end
redis.call('hmset', KEYS[1], 'code', ARGV[1], 'attempts', '0')
redis.call('expire', KEYS[1], ARGV[2])
redis.call('set', KEYS[2], ARGV[1], 'EX', ARGV[3])
local daily = redis.call('incr', KEYS[3])
if daily == 1 then redis.call('expire', KEYS[3], 86400) end
local ip = redis.call('incr', KEYS[4])
if ip == 1 then redis.call('expire', KEYS[4], ARGV[6]) end
return 0
