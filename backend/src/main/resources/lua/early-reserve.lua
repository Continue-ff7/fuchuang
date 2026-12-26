-- 单个 Hash 保存 stock、start、end 和 u:用户ID -> 申请ID
-- ARGV: 用户字段、申请ID、当前毫秒
local k = KEYS[1]
if redis.call('EXISTS', k) == 0 then return -1 end
local owner = redis.call('HGET', k, ARGV[1])
if owner then
    if owner == ARGV[2] then return 1 end
    return 2
end
local now = tonumber(ARGV[3])
if now < tonumber(redis.call('HGET', k, 'start')) then return 3 end
if now >= tonumber(redis.call('HGET', k, 'end')) then return 4 end
if tonumber(redis.call('HGET', k, 'stock')) <= 0 then return 5 end
redis.call('ZADD', KEYS[2], now, ARGV[4])
redis.call('HINCRBY', k, 'stock', -1)
redis.call('HSET', k, ARGV[1], ARGV[2])
return 0
