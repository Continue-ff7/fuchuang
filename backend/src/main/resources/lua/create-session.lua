redis.call('hmset', KEYS[1], 'id', ARGV[1], 'phone', ARGV[2], 'nickname', ARGV[3], 'role', ARGV[4], 'avatar', ARGV[5])
redis.call('expire', KEYS[1], ARGV[6])
return 1
