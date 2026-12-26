-- 写入前比较回源开始时的版本；期间发生过业务失效，就不允许旧查询回填。
local current = redis.call('get', KEYS[2]) or '0'
if current ~= ARGV[1] then return 0 end
redis.call('set', KEYS[1], ARGV[2], 'PX', ARGV[3])
return 1
