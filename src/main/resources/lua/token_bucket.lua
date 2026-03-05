-- 设置令牌桶，限制一段时间的水流(流量)
local key = KEYS[1]           -- Redis的键名（如：user:123:rate）
local capacity = tonumber(ARGV[1])  -- 桶容量（最大令牌数）
local rate = tonumber(ARGV[2])      -- 令牌生成速度（个/秒）
local now = redis.call('TIME')[1]   -- 当前时间戳（秒）

local last = redis.call('HGET', key, 'last')   -- 上次检查时间
local tokens = redis.call('HGET', key, 'tokens') -- 当前剩余令牌数
if not last then -- 如果没有上次检查时间为无，则将第一次检查时间设置为现在，并且初始化容量
    last = now;
    tokens = capacity
end  -- 第一次使用时初始化
local elapsed = tonumber(now) - tonumber(last)  -- 过了多少秒
local add = elapsed * rate  -- 这段时间应该加的令牌数
tokens = math.min(capacity, tonumber(tokens) + add)  -- 加令牌（但不能超过容量）

if tokens < 1 then  -- 桶里令牌不足1个
    redis.call('HSET', key, 'last', now)  -- 更新最后时间
    redis.call('HSET', key, 'tokens', tokens)  -- 保存当前令牌数
    return 0  -- 返回0表示“请求被拒绝”
end

tokens = tokens - 1  -- 拿走一个令牌
redis.call('HSET', key, 'last', now)  -- 更新最后操作时间
redis.call('HSET', key, 'tokens', tokens)  -- 保存新的令牌数
redis.call('PEXPIRE', key, 60000)  -- 设置60秒后自动删除这个桶（节省内存）
return 1  -- 返回1表示“请求通过”