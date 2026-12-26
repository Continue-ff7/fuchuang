-- 查询开始时申请临时令牌。期间若发生已读、取关或投递，令牌会被删除。
if redis.call('GET', KEYS[2]) ~= ARGV[1] then return 0 end
redis.call('DEL', KEYS[1])
-- -1 的标记让空集合也可以被缓存，Java 从 ZCARD 中减掉这个成员。
redis.call('ZADD', KEYS[1], -1, '_ready', unpack(ARGV, 2))
redis.call('EXPIRE', KEYS[1], 120)
redis.call('DEL', KEYS[2])
return 1
