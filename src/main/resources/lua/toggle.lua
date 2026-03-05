local bmKey = KEYS[1];
local offset = tonumber(ARGV[1]);
local action = ARGV[2]; -- 'add' or 'remove
local val = redis.call("GETBIT", bmKey, offset)
    if action == 'add' then
    -- 如果之前已经是 1（已点赞），说明是重复请求
    -- 直接返回 0，表示“无事发生”，Java端看到 0 就不发消息了
    if val == 1 then return 0 end
    redis.call("SETBIT", bmKey, offset, 1)
    return 1
    elseif action == 'remove' then
        -- 如果之前已经是 0（未点赞），说明是重复请求
        if val == '0' then return 0 end
        -- 如果之前是 1，把它改成 0
        redis.call("SETBIT", bmKey, offset, 0)
    return 1
    end
return -1



