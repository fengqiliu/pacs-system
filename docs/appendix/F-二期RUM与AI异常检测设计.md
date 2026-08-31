# 附录 F · 二期设计：真实用户体验监控（RUM）与 AI 异常检测

> 配套文档：[《云 PACS 可视化监控系统技术方案》](../云PACS可视化监控系统技术方案.md)
> 版本：V1.0 ｜ 编制日期：2026-08-30 ｜ 对应一期方案 FR-13（合成拨测）与 E.7 遗留问题清单

## F.0 二期定位

一期已建成"指标 → 告警 → 大屏"的确定性闭环。二期解决它剩下的两个结构性缺口：

| 缺口 | 一期现状 | 二期补什么 | 不做什么 |
| --- | --- | --- | --- |
| **看不见真实用户** | 合成拨测：固定账号、固定影像、固定网络、固定浏览器，一分钟一次 | RUM：真实医生、真实 Study、真实院内网络与终端的体验分布与长尾 | 不做会话回放（Session Replay）、不做前端行为分析/用户画像 |
| **阈值管不住周期与个性** | 静态阈值 + `baselinewma` 同比基线 | AI 异常检测：季节性建模、群体离群、多指标联合、告警聚类 | 不做无监督"全自动告警"；AI 不接管任何 P1 确定性规则 |

**二期的两条铁律**（贯穿本附录）：

1. **RUM 是最容易泄露 PHI 的模块** —— 阅片器 URL、页面标题、错误堆栈里天然带着患者与检查标识。默认全禁、显式白名单，见 F.8。
2. **AI 不直接发告警** —— 它只产出"异常分数"这一新指标，告警仍由 Zabbix 触发器统一裁决，从而完整继承依赖抑制、维护窗口、升级与自愈机制，并且可一键退回静态阈值。见 ADR-12。

---

# 第一部分 · 真实用户体验监控（RUM）

## F.1 为什么合成拨测不够

| 合成拨测的盲区 | 真实场景举例 | RUM 如何回答 |
| --- | --- | --- |
| 只覆盖一条黄金路径 | 医生打开的是 3,800 帧的 CT 薄层，拨测用的是 60 帧测试 Study | 按 Study 规模分桶统计 TTFI，暴露"大检查才慢" |
| 只覆盖一种终端 | 阅片工作站是双 4K 屏 + 老旧显卡，护士站是低配一体机 | 按 GPU/分辨率/浏览器版本分组，定位终端相关劣化 |
| 只覆盖一条网络 | 拨测走机房专线，医生在门诊楼走 Wi-Fi | 按院区/网络类型分组，区分"云端慢"与"院内慢" |
| 频率有限（1~5 min） | 上午 9:30 阅片高峰期的排队效应 | 真实并发下的分位数与长尾 |
| 无法覆盖交互 | 窗宽窗位调节卡顿、连续翻页掉帧 | 交互延迟（INP）与掉帧率 |
| 无法发现前端错误 | 某浏览器版本升级后 WebGL 上下文丢失 | JS 错误与 WebGL 上下文丢失计数 |

**结论**：二者互补而非替代 —— 合成拨测提供 7×24 的无人时段基线与可用性判定，RUM 提供真实分布与长尾。判定矩阵见 F.9。

## F.2 RUM 指标体系

### F.2.1 通用 Web 性能

| 指标 | 采集方式 | 说明 | 目标 |
| --- | --- | --- | --- |
| TTFB | Navigation Timing L2 | 首字节时间 | P95 ≤ 600 ms |
| FCP / LCP | PerformanceObserver `paint` / `largest-contentful-paint` | 首次内容/最大内容绘制 | LCP P95 ≤ 2.5 s |
| INP | PerformanceObserver `event` (Interaction to Next Paint) | 交互响应，阅片器的核心体验指标 | P95 ≤ 200 ms |
| CLS | `layout-shift` | 布局偏移（阅片器布局稳定性） | ≤ 0.1 |
| 路由切换耗时 | 自定义 mark（SPA soft navigation） | 工作列表 → 阅片器 | P95 ≤ 1 s |
| 静态资源加载失败数 | `resource` entries + `error` 事件 | CDN/网关问题的早期信号 | 0 |

### F.2.2 阅片器专属指标（二期的差异化核心）

| 指标 | Key（聚合后进 Zabbix） | 采集方式 | 说明 |
| --- | --- | --- | --- |
| **真实首图时间 TTFI** | `pacs.rum.ttfi.p95` | 从 `study_open` 用户动作 mark 到首帧 `requestAnimationFrame` 回调后的 `performance.mark` | 与合成 TTFI 同口径，可直接对照 |
| 首图字节量 | `pacs.rum.first_image.bytes` | Resource Timing `transferSize` 汇总 | 判断是否命中压缩/缩略图策略 |
| 首图解码耗时 | `pacs.rum.decode.p95` | `decode()` 前后打点 | 区分"网络慢"与"客户端解码慢" |
| 整套序列加载时间 | `pacs.rum.study_load.p95` | 全序列 ready 的 mark | 对应 SLI-06 的真实版本 |
| 客户端缓存命中率 | `pacs.rum.cache_hit` | Resource Timing `transferSize==0 && decodedBodySize>0` | 浏览器/Service Worker 缓存 |
| 预取命中率（客户端视角） | `pacs.rum.prefetch_hit` | 打开时该 Study 是否已预取完成 | 与服务端预取成功率对照 |
| **滚屏阅片掉帧率** | `pacs.rum.jank_rate` | `requestAnimationFrame` 帧间隔 > 50 ms 的占比 | 阅片流畅度，医生投诉最多但最难量化的一项 |
| 连续播放帧率（cine） | `pacs.rum.cine_fps` | 播放期间实际帧率 | 目标 ≥ 20 fps |
| 窗宽窗位交互延迟 | `pacs.rum.wl_latency.p95` | 自定义交互打点 | 与 INP 分开，因其触发高频重绘 |
| 翻页/换序列延迟 | `pacs.rum.series_switch.p95` | 自定义打点 | — |
| MPR/3D 重建耗时 | `pacs.rum.mpr.p95` | 自定义打点 | 仅重建型阅片器 |
| AI 结果叠加耗时 | `pacs.rum.ai_overlay.p95` | 自定义打点 | 与 AI 平台指标对照 |
| 阅片会话时长与 Study 数 | `pacs.rum.session.studies` | 会话汇总 | 容量与体验相关性分析 |

### F.2.3 错误与稳定性

| 指标 | 说明 | 级别 |
| --- | --- | --- |
| JS 未捕获异常数 / 率 | `window.onerror` + `unhandledrejection`，堆栈**必须脱敏** | 突增 → P3 |
| 资源加载失败数 | 影像块请求 4xx/5xx（按状态码分组） | 5xx 突增 → P2 |
| **WebGL 上下文丢失次数** | `webglcontextlost` 事件 —— 阅片器最典型的客户端崩溃前兆 | > 0 持续 → P3 |
| 页面崩溃/卡死 | `document.visibilitychange` + 心跳缺失推断；Chrome `crashed` 事件 | 突增 → P3 |
| 内存压力 | `performance.memory`（Chromium）或 `measureUserAgentSpecificMemory()` | 超阈值 → P4 |
| 客户端超时放弃率 | 用户在首图返回前关闭页面的比例 | > 2% → P3 |

### F.2.4 上下文维度（全部脱敏后使用）

| 维度 | 取值来源 | 用途 | 合规说明 |
| --- | --- | --- | --- |
| `tenant` / `campus` | 登录态注入 | 租户与院区下钻 | 编码，非医院全称以外的信息 |
| `dept_type` | 科室类型（放射/急诊/病房） | 场景差异分析 | **只到类型，不到具体科室或个人** |
| `workstation_id` | 工位标识的不可逆哈希前 8 位 | 定位问题终端 | 不含用户名/IP |
| `browser` / `os` / `gpu` | UA-CH + WebGL `UNMASKED_RENDERER` | 终端相关劣化定位 | 通用环境信息 |
| `screen` / `dpr` / `monitors` | Screen API | 多屏阅片工作站识别 | — |
| `net_type` / `downlink` | Network Information API | 网络相关劣化 | — |
| `study_size_bucket` | 帧数分桶：`<100 / 100-500 / 500-2000 / >2000` | **用分桶替代 Study 标识**，这是关键的合规设计 | 不可回溯到具体检查 |
| `modality_type` | CT/MR/DR/US… | 按设备类型分析 | 设备类型非患者信息 |
| `prefetched` | 布尔 | 预取效果评估 | — |

## F.3 RUM 架构与数据流

```mermaid
flowchart LR
    subgraph CLIENT[医生终端]
        SDK[pacs-rum-sdk<br/>埋点 · 采样 · 脱敏 · 批量]
    end
    subgraph GW[RUM 采集网关 x2 无状态]
        V[鉴权 · 校验 · 限流]
        S[二次脱敏 · URL 模板化]
        A[1 分钟窗口聚合]
    end
    subgraph STORE[存储]
        CH[(ClickHouse<br/>会话级明细 90 天)]
    end
    subgraph MON[既有监控闭环]
        ZBX[Zabbix<br/>Trapper 指标 · 触发器 · 告警]
        GF[Grafana D11 体验大屏]
    end
    SDK -->|sendBeacon 批量 gzip| V --> S
    S --> CH
    S --> A -->|zabbix_sender 聚合值| ZBX
    ZBX --> GF
    CH --> GF
    GF -.下钻慢会话瀑布.-> CH
```

### ADR-11：明细进 ClickHouse，聚合进 Zabbix

| 项目 | 内容 |
| --- | --- |
| 决策 | RUM 会话级明细写入 ClickHouse；按 `tenant × 端类型 × Study 分桶` 的 1 分钟聚合值通过 `zabbix_sender` 写入 Zabbix |
| 备选 | ① 全部写入 Zabbix；② 全部留在 ClickHouse 并用 Grafana 自行告警 |
| 理由 | RUM 是高基数、高维度的事件流，直接进 Zabbix 会让监控项数量失控（每租户 × 每浏览器 × 每分桶的组合爆炸），且 `history` 表不适合事件明细；反之若完全不进 Zabbix，则体验类告警脱离既有的抑制/依赖/升级闭环，形成第二套告警源 —— 这正是一期明确要避免的（见正文 3.4） |
| 代价 | 引入 ClickHouse 组件与一条聚合链路；聚合维度需预先设计，事后新增维度要改聚合逻辑 |
| 回退 | 关闭聚合链路后，Zabbix 侧 RUM 指标进入 `nodata` 告警，D11 大屏退化为纯 ClickHouse 视图，不影响一期任何功能 |

## F.4 前端 SDK 设计

| 设计项 | 规范 |
| --- | --- |
| 体积 | ≤ 15 KB（gzip），无第三方依赖，不引入 Polyfill 巨包 |
| 加载 | 异步加载，**不阻塞首屏**；初始化失败静默降级，绝不影响阅片主流程 |
| 隔离 | 所有回调 `try/catch` 包裹；序列化与压缩放入 `requestIdleCallback`，重负载可选 Web Worker |
| 自身开销预算 | CPU ≤ 1%、内存 ≤ 10 MB、上报流量 ≤ 2 KB/min/会话 |
| 上报通道 | `navigator.sendBeacon`（页面卸载时）+ `fetch(keepalive)`（常规批量，10 s 或 20 条触发） |
| 断网缓冲 | `localStorage` 缓冲，上限 50 条 / TTL 10 分钟，超限丢弃**最旧**数据（监控数据不值得挤占医生终端资源） |
| 时钟 | 客户端时钟不可信：以网关接收时间为准，同时上报 `clock_skew` 用于诊断 |
| 采样 | 见下表；采样决策在**会话级**做出，保证同一会话的事件完整可拼接 |
| 远程开关 | 启动时拉取一次远程配置（含 `enabled`、采样率、字段白名单），支持**按租户灰度与一键 kill switch** |
| 埋点 API | `rum.mark('study_open')` / `rum.measure('ttfi','study_open','first_frame')` / `rum.error(e)` / `rum.ctx({...})` |

**采样策略（尾部采样优先）**：

| 事件类型 | 采样率 | 理由 |
| --- | --- | --- |
| `study_open`（含 TTFI） | **100%** | 核心业务动作，量可控（每医生每天数十次） |
| 交互延迟 / 掉帧 | 会话级 20% | 高频事件，分布特征 20% 已足够 |
| 页面性能（LCP/CLS/TTFB） | 会话级 30% | 同上 |
| 错误 | **100%** | 错误天然稀疏且高价值 |
| 慢会话（TTFI > 5 s 或含错误） | **100% 补采** | 尾部采样：先按低采样率上报，命中慢阈值时补齐该会话全部事件 |
| 高峰自适应 | 网关返回 `backoff` 指令后客户端降采样 | 保护后端 |

## F.5 采集网关设计

| 职责 | 实现要点 |
| --- | --- |
| 鉴权 | 校验前端携带的短期 Token（与门户 SSO 同源签发），拒绝跨租户伪造；Token 中只含 `tenant`，不含用户身份 |
| 校验 | JSON Schema 校验；字段数量与长度上限；丢弃未知字段（**白名单而非黑名单**） |
| 二次脱敏 | 服务端再执行一遍 URL 模板化、堆栈脱敏、字符串正则清洗 —— 前端脱敏可被绕过，服务端是最后一道闸 |
| 限流 | 单租户 QPS 与字节数双限；超限返回 `429 + backoff` |
| IP 处理 | 只保留 /24 段用于院区判定，**不落原始 IP** |
| 聚合 | 1 分钟滚动窗口，按 `tenant × 端类型 × study_size_bucket` 计算 count / P50 / P95 / P99 / 错误数；分位数用 t-digest 或固定分桶直方图 |
| 上报 | 每分钟一次 `zabbix_sender` 批量推送（复用一期的 PSK 通道与 Trapper 白名单） |
| 明细写入 | 批量写 ClickHouse（每 5 s 或 1,000 行），异步、失败重试 3 次后丢弃并计数（RUM 明细可丢，不可阻塞） |
| 自监控 | 网关自身暴露 `/metrics`：接收量、丢弃量、脱敏命中次数、聚合延迟、写入失败数 —— 由 Zabbix 采集 |

## F.6 存储设计（ClickHouse）

```sql
-- 会话级明细：只存脱敏后的维度与数值，无任何患者/检查标识
CREATE TABLE rum_event
(
    ts              DateTime64(3),          -- 网关接收时间（权威时间）
    event_type      LowCardinality(String), -- study_open / interaction / vitals / error / resource
    tenant          LowCardinality(String),
    campus          LowCardinality(String),
    dept_type       LowCardinality(String),
    workstation_id  FixedString(8),         -- 不可逆哈希前 8 位
    session_id      UUID,                   -- 随机生成，仅用于同会话事件拼接
    browser         LowCardinality(String),
    browser_major   UInt16,
    os              LowCardinality(String),
    gpu             LowCardinality(String),
    screen_w        UInt16,
    screen_h        UInt16,
    monitors        UInt8,
    net_type        LowCardinality(String),
    downlink_mbps   Float32,
    modality_type   LowCardinality(String),
    study_size_bucket LowCardinality(String),
    prefetched      UInt8,
    metric          LowCardinality(String), -- ttfi / study_load / inp / jank_rate / decode ...
    value           Float64,
    error_type      LowCardinality(String),
    route_template  LowCardinality(String), -- 已模板化：/viewer/:studyKey
    clock_skew_ms   Int32
)
ENGINE = MergeTree
PARTITION BY toDate(ts)
ORDER BY (tenant, metric, ts)
TTL toDate(ts) + INTERVAL 90 DAY DELETE
SETTINGS index_granularity = 8192;

-- 1 分钟聚合物化视图：供 D11 大屏快速渲染（明细用于下钻）
CREATE MATERIALIZED VIEW rum_agg_1m
ENGINE = AggregatingMergeTree
PARTITION BY toDate(ts_min)
ORDER BY (tenant, metric, study_size_bucket, browser, ts_min)
TTL toDate(ts_min) + INTERVAL 400 DAY
AS SELECT
    toStartOfMinute(ts)                       AS ts_min,
    tenant, metric, study_size_bucket, browser,
    countState()                              AS cnt,
    quantilesState(0.5, 0.95, 0.99)(value)    AS q,
    avgState(value)                           AS avg_v
FROM rum_event
WHERE event_type IN ('study_open', 'interaction', 'vitals')
GROUP BY ts_min, tenant, metric, study_size_bucket, browser;
```

**容量估算**：100 家医院 × 每院 40 名医生 × 每人每日 60 次 `study_open` ≈ 24 万条/日核心事件；叠加采样后的交互与性能事件约 150 万行/日，单行约 120 B、ClickHouse 压缩比 8~15× → **约 15~25 MB/日**，90 天不足 3 GB。RUM 明细的存储成本可忽略，瓶颈在网关的聚合 CPU。

## F.7 与 Zabbix 集成

新增两项 SLI，纳入既有服务树与租户 SLA：

| 编号 | 服务能力 | 口径 | SLO | 告警 |
| --- | --- | --- | --- | --- |
| **SLI-11** | 真实首图体验 | RUM `study_open` 的 TTFI P95（按租户，剔除 `study_size_bucket=>2000` 的大检查另计） | ≤ 2.5 s | P95 > 4 s 持续 15 min → P3 |
| **SLI-12** | 阅片器前端稳定性 | 1 - (含错误会话数 / 总会话数) | ≥ 99.5% | < 99% 持续 15 min → P3；< 95% → P2 |

新增 Trapper 监控项（挂载于租户虚拟主机，模板 `T-RUM-Experience`）：

| Key | 类型 | 说明 |
| --- | --- | --- |
| `pacs.rum.ttfi.p50/p95/p99` | Trapper | 真实首图时间分位（**全局，跨全部分桶合并计算**——SLI-11 与 TRG-R01/R05 引用的正是这组不带后缀的 Key） |
| `pacs.rum.ttfi.p95[{#BUCKET}]` | Trapper | 按 Study 规模分桶的 TTFI（LLD，`{#BUCKET}` 取值含 `<100`/`100-500`/`500-2000`/`>2000`/`unknown`），仅用于下钻，不参与 SLI 计算 |
| `pacs.rum.study_load.p95` | Trapper | 整套加载 |
| `pacs.rum.inp.p95` / `pacs.rum.jank_rate` | Trapper | 交互延迟与掉帧率 |
| `pacs.rum.error.rate` / `pacs.rum.js_error.count` | Trapper | 前端错误 |
| `pacs.rum.webgl_lost.count` | Trapper | WebGL 上下文丢失 |
| `pacs.rum.sessions.count` | Trapper | 会话数（作为其余指标的置信度分母） |
| `pacs.rum.gateway.*` | HTTP Agent | 网关自监控 |

**关键触发器**：

| 编号 | 名称 | 表达式 | 级别 |
| --- | --- | --- | --- |
| TRG-R01 | 真实首图体验劣化 | `avg(/H/pacs.rum.ttfi.p95,15m)>4 and avg(/H/pacs.rum.sessions.count,15m)>10` | P3 |
| TRG-R02 | 前端错误率突增 | `avg(/H/pacs.rum.error.rate,15m)>3*trendavg(/H/pacs.rum.error.rate,1h:now/h-1d)+1` | P3 |
| TRG-R03 | 阅片器崩溃前兆 | `sum(/H/pacs.rum.webgl_lost.count,15m)>5` | P3 |
| TRG-R04 | 掉帧率超标 | `avg(/H/pacs.rum.jank_rate,15m)>10` | P4 |
| TRG-R05 | **RUM 劣化但合成正常** | `avg(/H/pacs.rum.ttfi.p95,15m)>4 and avg(/H/pacs.synthetic.ttfi,15m)<3` | P3（客户端/院内网络问题，路由到交付团队而非 SRE） |
| TRG-R06 | RUM 数据中断 | `nodata(/H/pacs.rum.sessions.count,15m)=1 and dayofweek()<6 and time()>080000 and time()<180000` | P3（监控盲区） |

> **置信度守卫**：所有 RUM 触发器都必须带 `sessions.count > N` 的条件。深夜只有 2 个会话时的 P95 没有统计意义，不加这个条件必然制造夜间噪声。

## F.8 RUM 隐私红线（本模块最高优先级）

阅片器的前端天然充满 PHI，业界 RUM 产品的默认配置在医疗场景**全部不可用**。本方案采取"默认全禁 + 显式白名单"：

| 风险点 | 默认行为（危险） | 本方案强制要求 |
| --- | --- | --- |
| 页面 URL | 上报完整 URL，其中常含 `?studyUID=1.2.840...&patientId=...` | **只上报路由模板**：`/viewer/:studyKey`；查询参数一律丢弃，仅白名单键（如 `view=mpr`）保留 |
| 页面标题 | 上报 `document.title` | **完全不采集** —— 阅片器标题常为"张某某 - CT 胸部平扫" |
| 错误堆栈 | 原样上报 | 只保留文件名+行列号与错误类型；message 经正则脱敏后截断至 200 字符 |
| 资源 URL | 上报影像块完整地址 | 路径模板化 + 去查询串，只保留 host 与资源类型 |
| 用户标识 | 上报账号/工号 | 只上报 `workstation_id`（工位标识的不可逆哈希前 8 位），且不做跨会话画像 |
| IP | 完整记录 | 只保留 /24 段用于院区判定 |
| 会话回放 / DOM 快照 | 部分 RUM 产品默认开启 | **明令禁止**，任何形式的 DOM/画面采集均不纳入本方案 |
| 截图 | 错误时自动截图 | **禁止**（与一期合成拨测不同 —— 合成拨测截的是合成数据，RUM 截的是真实患者影像） |
| 自定义上下文 | 允许业务任意透传 | `rum.ctx()` 只接受白名单键，未知键在 SDK 与网关两侧均被丢弃 |
| 本地缓冲 | 明文存 localStorage | 只缓冲已脱敏后的载荷；TTL 10 分钟；退出登录时清空 |

**脱敏正则基线**（SDK 与网关双侧执行，示例见 `examples/rum/rum_gateway.py`）：

```
DICOM UID       (\d+\.){3,}\d+                       → <uid>
身份证          \d{17}[\dXx]                          → <id>
手机号          1[3-9]\d{9}                           → <phone>
就诊/检查号      \b[A-Z]{0,3}\d{8,}\b                  → <num>
中文姓名字段     (患者|姓名|name)\s*[:：=]\s*\S+        → $1:<name>
邮箱            [\w.+-]+@[\w-]+\.[\w.]+               → <email>
```

**验收要求**：二期验收须执行"RUM PHI 抽样审计" —— 从 ClickHouse 随机抽取 20,000 行明细与全部 `route_template` 取值，人工 + 正则双重检查，命中数必须为 **0**；CI 中同样扫描 SDK 与网关的字段白名单变更，任何白名单新增需安全会签。

## F.9 合成拨测 × RUM 判定矩阵

这是二期最实用的产出之一，直接写进值班 Runbook：

| 合成拨测 | RUM | 判定 | 首查方向 | 责任方 |
| --- | --- | --- | --- | --- |
| 正常 | 正常 | 服务健康 | — | — |
| 异常 | 异常 | 服务端故障 | 服务端链路（D2/D3 下钻） | SRE |
| 异常 | 正常 | 拨测自身问题或路径差异 | 拨测节点、测试账号、测试数据 | SRE（不对外升级） |
| 正常 | 异常（全租户） | 真实负载下才暴露：容量/并发/大 Study | 并发会话数、缓存命中、大分桶 TTFI | SRE |
| 正常 | 异常（单租户） | 院内网络或终端 | 该院链路质量、院内交换机、终端型号分布 | 交付 + 医院 IT |
| 正常 | 异常（单浏览器/单 GPU） | 客户端兼容性 | 版本分布对比，灰度回滚前端 | 前端研发 |
| 正常 | 无数据 | RUM 链路故障 | SDK 开关、网关、Token | SRE |

## F.10 D11 · 真实用户体验大屏

| # | 面板 | 类型 | 数据源 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | SLI-11 / SLI-12 卡片 | Stat | Zabbix | 与 D1 同款视觉 |
| 2 | 真实 TTFI 分位曲线（P50/P95/P99） | Time series | Zabbix | 叠加合成拨测 TTFI 作对照线 —— **两条线的裂口就是"真实负载代价"** |
| 3 | TTFI 分布直方图 | Histogram | ClickHouse | 看长尾形状而非单一分位 |
| 4 | 按 Study 规模分桶的 TTFI | Bar chart | ClickHouse | 定位"只有大检查慢" |
| 5 | 按医院 × 时间的体验热力图 | Heatmap | ClickHouse | 单院劣化一眼可见 |
| 6 | 按浏览器/GPU/分辨率分组对比 | Table | ClickHouse | 终端兼容性问题 |
| 7 | 网络类型与下行带宽分布 | Pie + Time series | ClickHouse | 院内 Wi-Fi vs 有线 |
| 8 | 慢会话列表（Top 50） | Table | ClickHouse | 点击下钻单会话瀑布 |
| 9 | 单会话资源瀑布 | Trace/Table | ClickHouse | 首图各阶段耗时拆解（**不含任何检查标识**） |
| 10 | 前端错误 Top（按类型/浏览器） | Table | ClickHouse | — |
| 11 | 掉帧率与交互延迟 | Time series | Zabbix | — |
| 12 | 会话数与在线医生数 | Time series | Zabbix | 作为其余指标的置信度参考 |
| 13 | RUM 采集链路健康 | Stat 组 | Zabbix | 网关接收量、丢弃率、聚合延迟 |

---

# 第二部分 · AI 异常检测

## F.11 问题定义：静态阈值在哪些场景必然失效

| 失效场景 | 具体表现 | 一期的应对 | 仍然不足之处 |
| --- | --- | --- | --- |
| 强周期性 | 检查量白天是夜间的 30 倍，周一是周日的 5 倍 | 时段化触发器 + `baselinewma` 同比 | 节假日、院庆、突发公卫事件下仍误报 |
| 千院千面 | 三甲日均 3,000 检查，社区医院 30 检查，同一阈值必然二选一失效 | 每租户宏覆盖阈值 | 100 家医院 × 20 个指标 = 2,000 个阈值，无法人工维护 |
| 缓慢劣化 | TTFI 从 1.2 s 用三周漂到 2.4 s，始终没越过 3 s 阈值 | 无 | 完全漏报，直到用户投诉 |
| 多指标联合 | 单看缓存命中率 65%（正常）、单看队列 80（正常）、单看 TTFI 2.8 s（正常），三者同时出现却是故障前兆 | 复合触发器（人工枚举） | 组合爆炸，无法穷举 |

## F.12 分层策略：先榨干内置能力，再上模型

**这是本设计的核心态度** —— 直接上深度学习是二期最常见的失败模式。分层如下：

| 层 | 手段 | 覆盖场景占比（估计） | 引入成本 | 落地位置 |
| --- | --- | --- | --- | --- |
| **L0** | Zabbix 内置：`baselinewma` / `baselinedev` / `trendavg` / `forecast` / `timeleft` / `changecount` | **60~70%** | **零** —— 无新增组件 | 一期已用，二期继续扩展到更多指标 |
| L1 | 单指标季节性建模：STL 分解 + 稳健残差（MAD）判异；或 SARIMA/Prophet 预测区间 | +15% | 一个离线训练 + 在线打分服务 | 异常检测服务 |
| L2 | 群体离群（peer-group）：100 家医院同一指标，谁偏离群体中位数 | +8% | 同上，无需训练 | 异常检测服务 |
| L3 | 多指标联合：Isolation Forest / LOF 对（TTFI, 缓存命中, 队列深度, 错误率, 并发）打分 | +5% | 特征工程与模型管理 | 异常检测服务 |
| L4 | 告警聚类与根因候选排序：时间窗 + 标签/拓扑相似度聚类，相关性排序 | 降噪而非发现 | 中 | 异常检测服务 → 工单侧呈现 |

> **L0 必须先做满**：任何要求上 L1+ 的指标，先回答"用 `baselinewma` 同比七天基线为什么不够"。答不上来就不做。

## F.13 架构

```mermaid
flowchart LR
    subgraph SRC[数据源]
        TS[(TimescaleDB 只读副本<br/>trends / history)]
        CH[(ClickHouse<br/>RUM 明细)]
    end
    subgraph AD[异常检测服务]
        FE[特征构建<br/>重采样 · 缺失填充 · 日历特征]
        TR[离线训练 每日 02:00<br/>模型版本化]
        SC[在线打分 每分钟<br/>季节基线 · 群体离群 · 联合模型]
        EX[可解释性输出<br/>期望区间 · 偏离度 · 贡献项]
    end
    subgraph OUT[输出]
        SNDR[zabbix_sender]
        ZBX[Zabbix Trapper 项<br/>pacs.ai.anomaly.score.*]
        TRG[普通触发器裁决<br/>继承依赖/抑制/升级]
        GF[D12 异常检测大屏]
    end
    TS --> FE
    CH --> FE
    FE --> TR --> MODELS[(模型仓库<br/>对象存储)]
    MODELS --> SC
    FE --> SC --> EX --> SNDR --> ZBX --> TRG
    ZBX --> GF
```

### ADR-12：AI 只产出异常分数，不直接发告警

| 项目 | 内容 |
| --- | --- |
| 决策 | 异常检测服务把结果写回 Zabbix 的 Trapper 监控项（异常分数、期望上界、期望下界），由**普通触发器**判定是否告警 |
| 备选 | ① 检测服务自行发通知；② 接入独立的 AIOps 告警平台 |
| 理由 | 告警一旦分裂为两个来源，一期辛苦建立的依赖抑制、维护窗口、Cause/Symptom 归并、三级升级、值班排班全部失效，噪声必然反弹；写回 Zabbix 后，AI 异常与普通告警共享同一套闭环，且**值班界面无需学习新系统** |
| 附带收益 | 异常分数本身成为可视化对象（可画在指标曲线旁），并可用历史数据回溯评估模型质量 |
| 回退 | 停止打分服务 → 分数项进入 `nodata` → 对应触发器不再触发（须显式配置为不因 nodata 告警），静态阈值触发器不受任何影响 |

## F.14 算法选型与指标候选

| 算法 | 适用指标类型 | 优点 | 代价 | 可解释性 |
| --- | --- | --- | --- | --- |
| 季节朴素 + 稳健 z 分数（MAD） | 强周期业务量（检查量、接收速率、调阅量、HL7 量） | 实现简单、无需训练、抗离群 | 对趋势变化敏感需定期重算 | ★★★★★ 直接给出"同期望值 ± 区间" |
| STL 分解 + 残差 ESD | 同上，且含长期趋势 | 分离趋势/季节/残差，可解释性强 | 需 ≥ 4 个完整周期数据 | ★★★★★ |
| SARIMA / Prophet | 有假日效应的业务量 | 支持节假日回归量 | 训练开销大，参数敏感 | ★★★★ |
| 群体离群（peer-group MAD） | 多租户同类指标（TTFI、成功率、归档延迟） | **无需训练、天然适配多租户**、新医院立即可用 | 要求群体同质，需按医院规模分层 | ★★★★★ 直接给出"你与同类医院的差距" |
| Isolation Forest / LOF | 多维联合（体验+资源+队列） | 捕获组合异常 | 需特征工程，解释需 SHAP | ★★★ |
| 变点检测（BOCPD / PELT） | 缓慢劣化、发版影响 | 精准定位"从哪一刻开始变差" | 对噪声敏感 | ★★★★ |
| 日志模板异常（Drain + 频次突变） | 应用日志 | 发现未知错误类型 | 需日志平台配合 | ★★★ |

**指标候选清单**（二期只对下表指标启用 AI，其余维持静态阈值）：

| 指标 | 选用层 | 理由 |
| --- | --- | --- |
| `pacs.ingest.study.rate`（检查量） | L1 季节 + L2 群体 | 强周期 + 千院千面 |
| `pacs.ingest.instance.rate` | L1 | 同上 |
| `pacs.view.ttfi.p95` / `pacs.rum.ttfi.p95` | L1 + L2 + L4 变点 | 缓慢劣化的重灾区 |
| `pacs.archive.delay.p95` | L1 + L2 | 与负载强相关 |
| `pacs.view.sessions.active` | L1 | 容量规划输入 |
| `pacs.tenant.storage.growth` | L1 变点 | 增速突变预示业务变化或异常写入 |
| `pacs.integration.hl7.in.rate` | L1 | 强周期 |
| 多维联合（TTFI + 缓存命中 + 队列 + 错误率 + 并发） | L3 | 故障前兆组合 |
| **排除**：拨测成败、服务存活、去标识失败、容量剩余天数、证书到期 | — | 布尔/确定性/已有 `forecast`，用 AI 只会降低可靠性 |

## F.15 训练与打分流程

| 环节 | 规范 |
| --- | --- |
| 数据源 | 优先读 `trends`（小时聚合，量小且已去噪）；分钟级指标读 `history` 的只读副本；RUM 读 ClickHouse 聚合表 |
| 训练窗口 | 56 天（8 个完整周），不足 14 天视为冷启动 |
| 训练频率 | 每日 02:00 全量重训（低峰期），单指标训练 < 3 s，全量 < 20 min |
| 数据清洗 | 剔除维护窗口时段（读 Zabbix `maintenance.get`）、剔除已确认故障时段（读 `event.get` 中已确认的 P1/P2 区间）—— **不用故障数据训练"正常基线"，这是最常见的翻车点** |
| 日历特征 | 工作日/周末/法定节假日/调休（需接入节假日表）、院方排班（可选） |
| 冷启动 | 数据 < 14 天：不输出分数，输出 `status=warmup`；对应触发器不告警，大屏显示"学习中" |
| 模型存储 | 对象存储，按 `metric/tenant/version` 组织，保留最近 7 个版本可回滚 |
| 在线打分 | 每分钟一次，读最新值 + 模型 → 输出 4 个 Trapper 值 |
| 打分输出 | `pacs.ai.anomaly.score[<metric>]`（0~100）、`pacs.ai.expect.upper[<metric>]`、`pacs.ai.expect.lower[<metric>]`、`pacs.ai.model.status[<metric>]`（0=正常/1=预热/2=模型失效） |
| 服务自监控 | 打分延迟、失败数、模型年龄（超过 48 小时未更新 → 告警）、预热中指标数 |

**告警规则示例**（写回后由普通触发器裁决，可运行的完整模板见 [`examples/zabbix/templates/template_ai_anomaly_detection.yaml`](../../examples/zabbix/templates/template_ai_anomaly_detection.yaml)）：

```
# 异常分数持续超阈值，且该指标本身仍有数据、AI 判定未被全局关闭
TRG-AI01  min(/H/pacs.ai.anomaly.score[pacs.ingest.study.rate,seasonal],15m)>{$AI.SCORE.WARN}
          and last(/H/pacs.ai.model.status[pacs.ingest.study.rate,seasonal])=0
          and {$AI.ENABLED}=1
          → Average，标签 owner:sre-team, ai:true

# 模型失效或长期未更新（AI 自身的监控盲区防护）
# Zabbix 触发器表达式不支持对 pacs.ai.model.status[*] 做参数通配，
# 需按已接入的具体指标逐条 OR 拼接（新增指标时同步追加一行）：
TRG-AI90  last(/H/pacs.ai.model.status[pacs.ingest.study.rate,seasonal])=2
          or last(/H/pacs.ai.model.status[pacs.view.ttfi.p95,seasonal])=2
          or nodata(/H/pacs.ai.anomaly.score[pacs.ingest.study.rate,seasonal],{$AI.MODEL.STALE.MIN}m)=1
          → Warning，标签 service:监控自身, impact:blind-spot（与 {$AI.ENABLED} 无关：即便 AI 判定被全局关闭，模型陈旧仍应可见）
```

> 注意 `TRG-AI01` 里的 `model.status=0` 条件：**预热中或模型失效时绝不能产生异常告警** —— 否则模型一坏就是一场告警风暴。
>
> **`{$AI.ENABLED}` 必须是 Zabbix 全局宏**（Administration → General → Macros），而非模板或主机级宏。
> Zabbix 宏解析优先级为"主机宏 > 模板宏 > 全局宏"，若在模板或主机层也定义了同名宏，
> 值班在事故中修改全局宏将被该处的默认值覆盖，"一键回退"名存实亡。

## F.16 可解释性要求（医疗运维场景的硬要求）

每条 AI 告警的通知与大屏详情中，**必须**包含以下五要素，缺一不可上线：

| 要素 | 示例 |
| --- | --- |
| 实际值与期望区间 | 当前检查量 12/h，期望区间 [78, 132]（同期望值 −86%） |
| 偏离程度 | 稳健 z 分数 6.4（阈值 3.5） |
| 判定依据分解 | 季节项 105、趋势项 −3、残差 −90 → 残差主导 |
| 同类对比 | 同规模医院（n=23）当前中位数 96，本院处于第 1 百分位 |
| 时间上下文 | 最近变更：2 小时前 `dicom-gateway` 发版 v2.14.3；无维护窗口 |

大屏上的呈现方式：指标曲线 + **期望区间浅色带** + 异常点标记，让值班员一眼看出"偏离了多少"，而不是只看到一个分数。

## F.17 告警聚类与根因候选（L4）

| 步骤 | 方法 |
| --- | --- |
| 聚类 | 5 分钟滑窗内的告警，按 `tenant` / `app` / 主机组 / 拓扑邻接 计算相似度，层次聚类为"事件组" |
| 根因候选排序 | 组内按三条规则排序：① 层级更低者优先（链路 > 主机 > 中间件 > 应用 > 业务）；② 时间更早者优先；③ 与其他成员指标相关性更高者优先 |
| 呈现 | 通过 Zabbix `event.acknowledge` 写入事件评论，或以 Cause/Symptom 关系呈现；同时推送到工单，值班界面不新增系统 |
| 效果度量 | 事件组数 / 告警条数（目标 ≤ 1:8）、根因候选 Top1 命中率（目标 ≥ 70%，人工复盘标注） |

## F.18 质量评估与上线三阶段

| 阶段 | 时长 | 做法 | 进入下一阶段的条件 |
| --- | --- | --- | --- |
| **影子模式** | 4 周 | 只写分数、不接触发器；每日自动出具"若已启用将产生 N 条告警"的对比报告 | 精确率 ≥ 80%、召回率 ≥ 70%（对照人工标注的历史故障集） |
| **低级别并行** | 4 周 | 以 P4/P3 级别告警，与静态阈值并存；值班对每条 AI 告警标记有效/误报 | 误报率 ≤ 10%，且至少 3 次比静态阈值更早发现真实故障 |
| **常态运行** | — | 保留静态阈值作为兜底（AI 覆盖的指标静态阈值放宽而非删除） | 季度复盘决定是否扩展指标范围 |

**评估指标**：

| 指标 | 定义 | 目标 |
| --- | --- | --- |
| 精确率 | AI 告警中真实异常占比 | ≥ 85%（常态运行期） |
| 召回率 | 真实故障中被 AI 发现的占比 | ≥ 75% |
| 平均提前量 | AI 告警时间 vs 静态阈值告警时间之差 | ≥ 10 min |
| 缓慢劣化捕获数 | 静态阈值完全漏报而 AI 发现的故障数 | ≥ 2 次/季度（这是二期最主要的价值证明） |
| 模型可用率 | `model.status=0` 的指标占比 | ≥ 95% |

**标注集构建**：从一期运行 6 个月的事件库中，抽取全部 P1/P2 事件（预计 60~120 起）标注故障起止时间，另抽取等量的"正常但波动大"时段作为负样本；标注由 SRE 双人交叉完成，分歧由运维经理裁决。

## F.19 AI 红线与降级

| 红线 | 说明 |
| --- | --- |
| 不接管确定性告警 | DICOM 不可用、去标识失败、存储不可写、数据不一致等 P1 规则**永远保留静态判定**，AI 只做补充 |
| 不进入临床路径 | 本模块产出只用于运维决策，不得以任何形式影响影像处理、报告或诊断流程 |
| 训练数据零 PHI | 只使用聚合时序与脱敏维度，与一期红线一致；模型文件不得包含原始样本 |
| 模型可回滚 | 保留 7 个版本；任何一次重训导致误报率上升 > 5 个百分点，自动回滚上一版本 |
| 一键 Kill Switch | 全局宏 `{$AI.ENABLED}=0` 使所有 AI 触发器失效，5 分钟内生效，无需重启任何服务 |
| 人始终在环 | AI 不执行任何自愈动作；自愈仍只由一期的白名单确定性规则触发 |

## F.20 二期实施计划

| 阶段 | 周期 | 内容 | 出口条件 |
| --- | --- | --- | --- |
| S0 设计与合规评审 | 2 周 | RUM 字段白名单、脱敏规则、安全会签 | 安全与法务签字（RUM 无签字不得开工） |
| S1 RUM 链路 | 4 周 | SDK + 网关 + ClickHouse + Zabbix 集成 | 灰度 3 家医院，PHI 抽样审计 0 命中 |
| S2 RUM 可视化与告警 | 2 周 | D11 大屏、SLI-11/12、TRG-R01~R06 | 判定矩阵写入 Runbook 并演练通过 |
| S3 RUM 全量 | 2 周 | 按租户灰度 10% → 50% → 100% | SDK 开销达标（CPU ≤ 1%），无医生侧投诉 |
| S4 AI L0 扩展 | 2 周 | 把内置基线函数扩展到候选指标 | 至少 8 个指标从静态阈值切换到基线判定 |
| S5 AI 服务与影子模式 | 4 周 | 训练/打分服务、标注集、影子报告 | 精确率 ≥ 80%、召回率 ≥ 70% |
| S6 AI 低级别并行 | 4 周 | 接入触发器（P4/P3）、可解释性输出、D12 大屏 | 误报率 ≤ 10%，≥ 3 次早于静态阈值发现 |
| S7 告警聚类 | 3 周 | L4 聚类与根因候选排序 | 事件组 / 告警条数 ≤ 1:8 |

**总工期约 20 周**（S1~S3 与 S4~S5 可并行，实际约 14 周）。

| 工作包 | 人天 | 角色 |
| --- | --- | --- |
| RUM SDK（含阅片器埋点改造） | 30 | 前端 ×2 |
| RUM 网关与脱敏 | 20 | 后端 |
| ClickHouse 部署与建模 | 10 | SRE/DBA |
| RUM 集成、大屏与告警 | 15 | SRE + 可视化 |
| AI L0 扩展 | 8 | SRE |
| 异常检测服务（训练 + 打分 + 可解释性） | 35 | SRE/算法 |
| 标注集与评估 | 12 | SRE ×2 |
| 告警聚类 | 15 | SRE/算法 |
| 测试、灰度、文档、培训 | 20 | 全员 |
| **合计** | **≈ 165 人天** | 峰值 5~6 人并行 |

**新增资源**：ClickHouse 2 节点（8C/32G/1 TB SSD，可与现有大数据集群复用）、RUM 网关 2 节点（4C/8G）、异常检测服务 2 节点（8C/16G，含训练）。软件仍全部开源，无 License 成本。

## F.21 二期验收标准

| 类别 | 指标 | 目标 |
| --- | --- | --- |
| RUM 覆盖 | 接入阅片器的租户占比 | 100% |
| RUM 质量 | 会话事件完整率（study_open 有配对首帧事件） | ≥ 98% |
| RUM 开销 | SDK CPU / 内存 / 流量 | ≤ 1% / ≤ 10 MB / ≤ 2 KB·min⁻¹·会话⁻¹ |
| RUM 合规 | PHI 抽样审计（20,000 行明细 + 全部 route_template） | 命中 0 |
| RUM 价值 | 判定矩阵在真实故障中的正确归因次数 | ≥ 3 次（验收期） |
| AI 质量 | 精确率 / 召回率 | ≥ 85% / ≥ 75% |
| AI 价值 | 早于静态阈值发现的故障次数 | ≥ 3 次 |
| AI 价值 | 静态阈值完全漏报而 AI 发现的缓慢劣化 | ≥ 1 次 |
| AI 安全 | Kill Switch 生效时间 | ≤ 5 min |
| 降噪 | 事件组 / 告警条数 | ≤ 1:8 |

## F.22 交付物

| 交付物 | 形式 | 路径 |
| --- | --- | --- |
| 二期设计（本文） | Markdown | `docs/appendix/F-二期RUM与AI异常检测设计.md` |
| RUM 前端 SDK 参考实现 | JavaScript | [`examples/rum/pacs-rum-sdk.js`](../../examples/rum/pacs-rum-sdk.js) |
| RUM 采集网关参考实现（含 41 项脱敏/聚合/SLI-12 自测） | Python | [`examples/rum/rum_gateway.py`](../../examples/rum/rum_gateway.py) |
| ClickHouse 表结构 | SQL | [`examples/rum/clickhouse_schema.sql`](../../examples/rum/clickhouse_schema.sql) |
| 异常检测服务参考实现（含 29 项合成数据自测） | Python | [`examples/ai/anomaly_detector.py`](../../examples/ai/anomaly_detector.py) |
| RUM Zabbix 模板（租户虚拟主机） | YAML | [`examples/zabbix/templates/template_rum_experience.yaml`](../../examples/zabbix/templates/template_rum_experience.yaml) |
| RUM 网关自监控模板 | YAML | [`examples/zabbix/templates/template_rum_gateway.yaml`](../../examples/zabbix/templates/template_rum_gateway.yaml) |
| AI 异常检测写回模板（含 Kill Switch 说明） | YAML | [`examples/zabbix/templates/template_ai_anomaly_detection.yaml`](../../examples/zabbix/templates/template_ai_anomaly_detection.yaml) |
| D11 真实用户体验大屏（14 面板，Zabbix + ClickHouse 双数据源） | Grafana JSON | [`examples/grafana/D11-rum-experience.json`](../../examples/grafana/D11-rum-experience.json) |
| D12 异常检测大屏 | Grafana JSON | 二期实施时产出（面板设计见 F.16 可解释性五要素） |
