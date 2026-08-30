-- ---------------------------------------------------------------------------
-- 云 PACS RUM 明细存储（ClickHouse）
-- 字段与 examples/rum/rum_gateway.py 的 sanitize_batch() 输出严格一一对应。
--
-- 合规约束（见 docs/appendix/F-二期RUM与AI异常检测设计.md F.8）：
--   本表**不存在**任何可回溯到患者或具体检查的列 —— 没有 PatientID、没有
--   Accession Number、没有 Study/Series/SOP UID、没有页面标题、没有完整 URL。
--   检查规模以 study_size_bucket 分桶表达，终端以 workstation_id 哈希表达。
-- ---------------------------------------------------------------------------

CREATE DATABASE IF NOT EXISTS pacs_rum;

CREATE TABLE IF NOT EXISTS pacs_rum.rum_event
(
    ts                DateTime64(3),            -- 网关接收时间（权威时间；客户端时钟不可信）
    event_type        LowCardinality(String),   -- study_open / interaction / vitals / error / resource
    tenant            LowCardinality(String),   -- 以鉴权 Token 为准，非客户端自报
    campus            LowCardinality(String),
    dept_type         LowCardinality(String),   -- 只到科室类型，不到具体科室或个人
    workstation_id    FixedString(8),           -- 工位标识不可逆哈希前 8 位
    session_id        String,                   -- 随机会话串，仅用于同会话事件拼接（用 String 而非 UUID：坏数据不应导致整批写入失败）
    browser           LowCardinality(String),
    browser_major     UInt16,
    os                LowCardinality(String),
    gpu               LowCardinality(String),
    screen_w          UInt16,
    screen_h          UInt16,
    dpr               Float32,
    net_type          LowCardinality(String),
    downlink_mbps     Float32,
    modality_type     LowCardinality(String),
    study_size_bucket LowCardinality(String),   -- <100 / 100-500 / 500-2000 / >2000 / unknown
    prefetched        UInt8,
    metric            LowCardinality(String),   -- ttfi / study_load / inp / jank_rate / decode ...
    value             Float64,
    error_type        LowCardinality(String),
    error_msg         String,                   -- 已双侧脱敏并截断至 200 字符
    route_template    LowCardinality(String),   -- 已模板化：/viewer/:uid/series/:id
    clock_skew_ms     Int32
)
ENGINE = MergeTree
PARTITION BY toDate(ts)
ORDER BY (tenant, metric, ts)
TTL toDate(ts) + INTERVAL 90 DAY DELETE
SETTINGS index_granularity = 8192;

-- 1 分钟聚合物化视图：D11 大屏默认查这张表，明细表只在下钻时查询
CREATE MATERIALIZED VIEW IF NOT EXISTS pacs_rum.rum_agg_1m
ENGINE = AggregatingMergeTree
PARTITION BY toDate(ts_min)
ORDER BY (tenant, metric, study_size_bucket, browser, ts_min)
TTL toDate(ts_min) + INTERVAL 400 DAY
AS SELECT
    toStartOfMinute(ts)                          AS ts_min,
    tenant,
    metric,
    study_size_bucket,
    browser,
    countState()                                 AS cnt,
    quantilesState(0.5, 0.95, 0.99)(value)       AS q,
    avgState(value)                              AS avg_v,
    uniqState(session_id)                        AS sessions
FROM pacs_rum.rum_event
WHERE event_type IN ('study_open', 'interaction', 'vitals')
GROUP BY ts_min, tenant, metric, study_size_bucket, browser;

-- 错误聚合：与性能指标分开，便于错误率单独计算
CREATE MATERIALIZED VIEW IF NOT EXISTS pacs_rum.rum_error_1m
ENGINE = SummingMergeTree
PARTITION BY toDate(ts_min)
ORDER BY (tenant, error_type, browser, ts_min)
TTL toDate(ts_min) + INTERVAL 400 DAY
AS SELECT
    toStartOfMinute(ts) AS ts_min,
    tenant,
    error_type,
    browser,
    count()             AS cnt
FROM pacs_rum.rum_event
WHERE event_type = 'error'
GROUP BY ts_min, tenant, error_type, browser;

-- ---------------------------------------------------------------------------
-- 常用查询
-- ---------------------------------------------------------------------------

-- 1) 某租户近 24h 的 TTFI 分位（D11 面板 2）
-- SELECT ts_min,
--        quantilesMerge(0.5, 0.95, 0.99)(q) AS p
-- FROM pacs_rum.rum_agg_1m
-- WHERE tenant = {tenant:String} AND metric = 'ttfi' AND ts_min >= now() - INTERVAL 24 HOUR
-- GROUP BY ts_min ORDER BY ts_min;

-- 2) 按检查规模分桶的 TTFI P95（D11 面板 4：定位"只有大检查慢"）
-- SELECT study_size_bucket,
--        quantilesMerge(0.95)(q)[1] AS p95,
--        countMerge(cnt)            AS n
-- FROM pacs_rum.rum_agg_1m
-- WHERE metric = 'ttfi' AND ts_min >= now() - INTERVAL 1 HOUR
-- GROUP BY study_size_bucket HAVING n > 20 ORDER BY p95 DESC;

-- 3) 慢会话 Top 50（D11 面板 8 → 点击下钻面板 9 的单会话瀑布）
-- SELECT session_id, tenant, browser, study_size_bucket, max(value) AS ttfi_ms
-- FROM pacs_rum.rum_event
-- WHERE metric = 'ttfi' AND ts >= now() - INTERVAL 1 HOUR
-- GROUP BY session_id, tenant, browser, study_size_bucket
-- ORDER BY ttfi_ms DESC LIMIT 50;

-- 4) PHI 抽样审计（验收必跑：命中数必须为 0）
-- SELECT count() FROM pacs_rum.rum_event
-- WHERE ts >= now() - INTERVAL 7 DAY
--   AND (match(route_template, '(\\d+\\.){3,}\\d+')      -- 残留 DICOM UID
--     OR match(error_msg,      '(\\d+\\.){3,}\\d+')
--     OR match(error_msg,      '1[3-9]\\d{9}')            -- 手机号
--     OR match(error_msg,      '\\d{17}[\\dXx]'));        -- 身份证
