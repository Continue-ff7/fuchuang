local code = redis.call('hget', KEYS[1], 'code')
if not code then return 1 end
if code ~= ARGV[1] then
    local attempts = redis.call('hincrby', KEYS[1], 'attempts', 1)
    if attempts >= tonumber(ARGV[2]) then
        redis.call('del', KEYS[1])
        return 3
    end
    return 2
end
redis.call('del', KEYS[1])
return 0
