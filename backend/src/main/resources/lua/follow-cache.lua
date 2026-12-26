-- 一个版本对应不可变快照。并发重建时已有完整集合就直接复用。
if redis.call('EXISTS', KEYS[1]) == 1 then return 0 end
-- ARGV 包含标记和全部主办方 ID，单条 SADD 不会暴露半个集合。
redis.call('SADD', KEYS[1], unpack(ARGV))
redis.call('EXPIRE', KEYS[1], 600)
return 1
