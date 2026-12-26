-- 只归还仍由本次申请持有的名额，旧补偿不能误删新申请。
if redis.call('HGET', KEYS[1], ARGV[1]) ~= ARGV[2] then return 0 end
redis.call('HINCRBY', KEYS[1], 'stock', 1)
redis.call('HDEL', KEYS[1], ARGV[1])
return 1
