
-- 1. 接收参数
local cntKey = KEYS[1]                -- Redis 的 Key
local schemaLen = tonumber(ARGV[1])   -- 总格子数 (比如 5)
local fieldSize = tonumber(ARGV[2])   -- 每个格子大小 (固定为 4 字节)
local idx = tonumber(ARGV[3])         -- 当前要改第几个格子 (比如 1=点赞)
local delta = tonumber(ARGV[4])       -- 增加还是减少 (比如 +1)

-- 辅助函数：读取 4 字节并转为数字 (Read 32-bit Big Endian)
-- 作用：把 Redis 里的 4 个乱码字节，翻译成 Lua 能看懂的整数
local function read32be(s, off)
    -- 取出从 off+1 开始的 4 个字节
    local b = {string.byte(s, off+1, off+4)}
    local n = 0
    -- 循环计算：按 256 进制还原整数
    for i=1,4 do n = n * 256 + b[i] end
    return n
end

-- 辅助函数：将数字转为 4 字节 (Write 32-bit Big Endian)
-- 作用：把算好的整数，拆解回 4 个字节，准备存回 Redis
local function write32be(n)
    local t = {}
    -- 循环取余：把整数拆成 4 部分
    for i=4,1,-1 do t[i] = n % 256; n = math.floor(n/256) end
    -- 打包成二进制字符串
    return string.char(unpack(t))
end

-- 2. 获取当前 Redis 里的二进制数据
local cnt = redis.call('GET', cntKey)

-- 3. 初始化 (如果 Key 不存在)
-- 如果是第一次操作，生成一个全 0 的二进制串。
-- 长度 = 格子数 * 格子大小 (比如 5 * 4 = 20 字节)
if not cnt then cnt = string.rep(string.char(0), schemaLen * fieldSize) end

-- 4. 计算偏移量 (Offset)
-- 比如要改第 1 个格子(idx=1)，off = 1 * 4 = 4
local off = idx * fieldSize

-- 5. 计算新值
-- read32be(cnt, off): 读出旧值
-- + delta: 加上变动值
local v = read32be(cnt, off) + delta

-- 6. 安全边界检查
-- 防止因为重复回放“取消点赞”消息，导致数值变成负数
if v < 0 then v = 0 end

-- 7. 转换新值
-- 把计算结果 v 转回 4 字节二进制 seg
local seg = write32be(v)

-- 8. 字符串拼接 (Splicing)
-- Redis 的字符串修改需要重新拼接：[头部] + [新修改的4字节] + [尾部]
cnt = string.sub(cnt, 1, off) .. seg .. string.sub(cnt, off+fieldSize+1)

-- 9. 写回 Redis
redis.call('SET', cntKey, cnt)

return 1

