local key = KEYS[1]
local schemaLen = tonumber(ARGV[1])
local filedSize = tonumber(ARGV[2])
local idx = tonumber(ARGV[3])
local delta = tonumber(ARGV[4])
local function read32Byte(s,off) -- 将一个 4字节的大端序二进制字符串转换为整数。
    local b = string.byte(s, off, off + 4) -- {} 是为了把“散落的多个返回值”打包成一个“数组（Table）”。
    local n = 0;
    for i = 1, 4 do
        n = n * 256 + b[i]
    end
end
local function write32Byte(n) -- 将一个整数 n 转换为 4字节的大端序二进制字符串。
    local s = {};
    -- 倒着循环：从第 4 个字节写到第 1 个字节
    -- 因为是从低位（最右边）开始拆解数字的
    for i = 4, 1 do
        -- 取模 256：获取当前最低 8 位的值（相当于 n & 0xFF）
        s[i] = n % 256;
        -- 地板除 256：数字右移 8 位（相当于 n >> 8）
        n = math.floor(n/256)
    end
    -- string.char 把数字转成字符（字节）
    -- unpack(t) 把表 t 拆开成参数列表 t[1], t[2], t[3], t[4]
    -- 最终返回一个长度为 4 的乱码字符串（即二进制数据）
    return  string.char(unpack(s))
end
-- 如果是新用户或新帖子，Redis 里还没有这个 Key (cnt 为 false 或 nil)。
local cnt = redis.call('GET', key)
if not cnt then
    cnt = string.rep(string.char(0), schemaLen * filedSize)
end
-- 计算内存偏移量 (Offset Calculation)
local off = (idx - 1) * filedSize;
local newVal = read32Byte(cnt, off) + delta;
if newVal < 0 then newVal = 0 end
local seg = write32Byte(newVal)
-- string.sub(cnt, 1, off)       : 截取【头部】，即目标位置之前的所有数据。
-- .. seg ..                     : 拼接【中间】，即新的 4 字节数据。
-- string.sub(cnt, off+fieldSize+1): 截取【尾部】，即目标位置之后的所有数据。
-- lua脚本下表从1开始 当结束位置小于开始位置时，返回空字符串 ""。
cnt = string.sub(cnt, 1, off ) .. seg .. string.sub(cnt, off + filedSize+1)
redis.call('SET', key, cnt)
return 1
