-- Count thousandths of a token so fractional refills survive each write.
local capacity = tonumber(ARGV[1]) * 1000
local rate = tonumber(ARGV[2]) -- milli-tokens per millisecond
local clock = redis.call('TIME')
local now = clock[1] * 1000 + math.floor(clock[2] / 1000)
local state = redis.call('HMGET', KEYS[1], 'balance', 'updated')
local balance = tonumber(state[1]) or capacity
local previous = tonumber(state[2]) or now
now = math.max(now, previous)
balance = math.min(capacity, balance + (now - previous) * rate)

local retry = 0
if balance >= 1000 then
    balance = balance - 1000
else
    retry = math.ceil((1000 - balance) / rate)
end
redis.call('HSET', KEYS[1], 'balance', balance, 'updated', now)
redis.call('PEXPIRE', KEYS[1], math.ceil(capacity / rate))
return {math.floor(balance / 1000), retry}
