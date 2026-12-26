-- 只修正同一用户的展示信息，不覆盖角色或修改 TTL
if redis.call('HGET', KEYS[1], 'id') ~= ARGV[1] then return 0 end
redis.call('HMSET', KEYS[1], 'nickname', ARGV[2], 'avatar', ARGV[3])
return 1
