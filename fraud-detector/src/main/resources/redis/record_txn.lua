--[[
Records one transaction in all sliding windows and returns every aggregate the
rules and the ML features need, in ONE atomic round trip.

Why a Lua script?
  * Atomic: Redis runs it to completion with no other command interleaved, so
    "read the counters, then add this txn" can never race with another
    detector instance processing the same payer or payee.
  * One round trip instead of ~20 commands; the detector also pipelines one
    script call per txn for a whole Kafka batch.

Data structures (all keys expire, so Redis only ever holds recent state):
  KEYS[1] txn:<payer>      ZSET  member=txnId score=tsMs   payer's recent PAY txns (velocity, 10-min count)
  KEYS[2] stats:<payer>    HASH  count,sum,sumsq,lat,lon,ts,city  running amount stats + last location
  KEYS[3] devices:<payer>  SET   deviceIds seen for this payer
  KEYS[4] fanin:<payee>    ZSET  member=payerVpa score=tsMs  distinct payers per payee (PAY)
  KEYS[5] collect:<payee>  ZSET  member=payerVpa score=tsMs  distinct COLLECT targets per requester
  KEYS[6] round:<payer>    ZSET  member=txnId score=tsMs   just-under-limit amounts
  KEYS[7] seen:<txnId>     STRING                          idempotency marker

A ZSET of distinct members scored by time is the sliding window: ZADD
overwrites the score of an existing member, so ZCOUNT over [ts-window, ts]
counts DISTINCT payers seen in the window.

ARGV: 1 txnId, 2 tsMs, 3 amount, 4 deviceId, 5 lat, 6 lon, 7 city, 8 txnType,
      9 payerVpa, 10 roundCandidate(0/1), 11 velocityWindowMs, 12 historyWindowMs,
      13 fanInWindowMs, 14 collectWindowMs, 15 roundWindowMs, 16 statsTtlSec,
      17 deviceTtlSec, 18 seenTtlMs
]]
local ts = tonumber(ARGV[2])
local amount = tonumber(ARGV[3])
local isPay = ARGV[8] == 'PAY'
local isCollect = ARGV[8] == 'COLLECT'

-- Kafka is at-least-once: a redelivered txn must not be counted twice.
local fresh = redis.call('SET', KEYS[7], '1', 'NX', 'PX', ARGV[18])
local dup = not fresh

-- History as it was BEFORE this transaction (average amount, last location, known devices).
local s = redis.call('HMGET', KEYS[2], 'count', 'sum', 'sumsq', 'lat', 'lon', 'ts', 'city')
local knownDevices = redis.call('SCARD', KEYS[3])
local deviceKnown = 0
if ARGV[4] ~= '' then
  deviceKnown = redis.call('SISMEMBER', KEYS[3], ARGV[4])
end

local function window_add(key, member, windowMs)
  redis.call('ZADD', key, ts, member)
  redis.call('ZREMRANGEBYSCORE', key, '-inf', ts - windowMs)
  redis.call('PEXPIRE', key, windowMs)
end

if not dup then
  if isPay then
    -- Payer-side state only tracks money actually leaving the payer (PAY).
    -- A COLLECT is a request initiated by the payee, so it must not pollute
    -- the payer's device / location / spend history.
    window_add(KEYS[1], ARGV[1], tonumber(ARGV[12]))
    redis.call('HINCRBY', KEYS[2], 'count', 1)
    redis.call('HINCRBYFLOAT', KEYS[2], 'sum', amount)
    redis.call('HINCRBYFLOAT', KEYS[2], 'sumsq', amount * amount)
    if ARGV[5] ~= '' then
      redis.call('HSET', KEYS[2], 'lat', ARGV[5], 'lon', ARGV[6], 'ts', ARGV[2], 'city', ARGV[7])
    end
    redis.call('EXPIRE', KEYS[2], ARGV[16])
    if ARGV[4] ~= '' then
      redis.call('SADD', KEYS[3], ARGV[4])
      redis.call('EXPIRE', KEYS[3], ARGV[17])
    end
    window_add(KEYS[4], ARGV[9], tonumber(ARGV[13]))
    if ARGV[10] == '1' then
      window_add(KEYS[6], ARGV[1], tonumber(ARGV[15]))
    end
  elseif isCollect then
    window_add(KEYS[5], ARGV[9], tonumber(ARGV[14]))
  end
end

-- Bounded on BOTH sides: [ts - window, ts]. An out-of-order event (e.g. one
-- stamped hours ago) must only see what happened in ITS window, not every
-- later payment.
local function count(key, windowMs)
  return redis.call('ZCOUNT', key, ts - tonumber(windowMs), ts)
end

-- Every element is a string so the client can decode the reply uniformly.
return {
  dup and '1' or '0',
  tostring(count(KEYS[1], ARGV[11])),   -- velocity count (includes this txn)
  tostring(count(KEYS[1], ARGV[12])),   -- txns in the history window (10 min)
  s[1] or '', s[2] or '', s[3] or '',   -- prev count, sum, sum of squares
  s[4] or '', s[5] or '', s[6] or '', s[7] or '',   -- last lat, lon, tsMs, city
  tostring(knownDevices),
  tostring(deviceKnown),
  tostring(count(KEYS[4], ARGV[13])),   -- distinct payers to this payee
  tostring(count(KEYS[5], ARGV[14])),   -- distinct COLLECT targets of this payee
  tostring(count(KEYS[6], ARGV[15]))    -- just-under-limit amounts by this payer
}
