-- 版本推进和删除合并执行，避免后台重建恰好穿插到两条命令之间。
redis.call('incr', KEYS[2])
redis.call('del', KEYS[1])
return 1
