# 附录 D · 部署与性能调优参数

> 配套文档：[《云 PACS 可视化监控系统技术方案》](../云PACS可视化监控系统技术方案.md) 第 11 章
> 基线版本：Zabbix 7.0 LTS + PostgreSQL 16 + TimescaleDB 2.x ｜ 中型规模（100 家医院 / 峰值 8,000 NVPS 设计上限）

## D.1 部署清单与顺序

| 步骤 | 内容 | 验证方式 |
| --- | --- | --- |
| 1 | 基础环境（时钟同步、内核参数、防火墙、证书 CA） | `chronyc sources`、`sysctl -a` 核对 |
| 2 | PostgreSQL 16 + TimescaleDB 安装与 Patroni 集群 | `patronictl list` 显示 1 Leader 2 Replica |
| 3 | 创建 Zabbix 库与超表、压缩策略 | 见 D.4 SQL |
| 4 | Zabbix Server 节点 ×2（HA） | 前端 → 报表 → 系统信息显示 2 个 HA 节点 |
| 5 | Frontend ×2 + SLB | 登录成功，健康检查通过 |
| 6 | 云端 Proxy ×3 并加入 Proxy Group | 前端 → 管理 → 代理，状态在线 |
| 7 | 媒介类型与动作（企微/短信/电话/ITSM） | 发送测试消息成功 |
| 8 | 导入模板包（Git → `configuration.import`） | 模板数量与 Git 一致 |
| 9 | CMDB 同步服务上线 | 主机数与 CMDB 一致 |
| 10 | Grafana + Zabbix 数据源 + Dashboard provisioning | D1 正常渲染 |
| 11 | WebDriver 节点 + 合成拨测 | 拨测项返回数据 |
| 12 | 医院侧 Proxy 批量部署（Ansible） | 每院 `lastaccess` < 60s |
| 13 | 告警联调与降噪验证 | 演练 TC-01~TC-14 |
| 14 | 值班墙与轮播 | 现场验收 |

## D.2 `zabbix_server.conf` 关键参数（16C/32GB 节点）

```ini
### 基础
ListenPort=10051
LogType=file
LogFile=/var/log/zabbix/zabbix_server.log
LogFileSize=100
DebugLevel=3
PidFile=/run/zabbix/zabbix_server.pid
SocketDir=/run/zabbix
Timeout=10                      # 7.0 起可在监控项级别覆盖（DICOM 拨测项设 30）
TrapperTimeout=300
UnavailableDelay=60
UnreachablePeriod=45
UnreachableDelay=15

### 高可用（7.0 原生 HA）
HANodeName=zbx-node1            # 备节点写 zbx-node2
NodeAddress=10.20.0.11:10051    # 供 Proxy/Agent 定位当前 Active 节点
# 故障切换延迟由前端 GUI 设置（建议 15s，范围 10~15min）

### 数据库
DBHost=pg-vip.mon.internal
DBName=zabbix
DBUser=zabbix
DBPassword=<vault>
DBSchema=public
DBTLSConnect=required
StartDBSyncers=8

### 采集进程（按 D.7 公式校准，以自监控 busy% 为准动态调整）
StartPollers=100
StartPollersUnreachable=30
StartAgentPollers=20            # 7.0 异步 agent 轮询器
StartHTTPAgentPollers=20        # 7.0 异步 HTTP 轮询器
StartSNMPPollers=20             # 7.0 异步 SNMP 轮询器
StartBrowserPollers=4           # 7.0 Browser 监控项
StartTrappers=30
StartPingers=30
StartDiscoverers=15
StartHistoryPollers=10
StartAlerters=15
StartEscalators=5
StartTimers=3
StartPreprocessors=32
StartLLDProcessors=4
StartReportWriters=3

### 缓存（关键）
CacheSize=2G                    # 配置缓存：主机/监控项/触发器多时上调
CacheUpdateFrequency=60
HistoryCacheSize=2G             # 历史写缓冲：DB 抖动时的缓冲垫
HistoryIndexCacheSize=512M
TrendCacheSize=256M
TrendFunctionCacheSize=256M
ValueCacheSize=4G               # 触发器/计算项取值缓存：本方案计算项多，必须给足
VMwareCacheSize=8M

### Housekeeping（配合 TimescaleDB）
HousekeepingFrequency=1
MaxHousekeeperDelete=5000
# history/trends 的清理交由 TimescaleDB drop_chunks，前端需开启
# "Override item history period" 与 "Override item trend period"

### 安全与外部脚本
TLSCAFile=/etc/zabbix/ca/ca.crt
TLSCertFile=/etc/zabbix/ca/server.crt
TLSKeyFile=/etc/zabbix/ca/server.key
ExternalScripts=/usr/lib/zabbix/externalscripts
AllowUnsupportedDBVersions=0
EnableGlobalScripts=0           # 仅在需要远程命令时按需开启并配合白名单
StatsAllowedIP=127.0.0.1,10.20.0.0/24
```

> **进程数调优方法**：上线后观察 `zabbix[process,<type>,avg,busy]`，**> 75% 增加 25%，< 20% 减少**；`zabbix[queue,10m]` 长期 > 100 说明整体采集能力不足。切忌一次性把所有进程调到很大 —— 会挤占数据库连接。

## D.3 `zabbix_proxy.conf`（云端 8C/16GB 与医院侧 4C/8GB）

```ini
ProxyMode=0                     # 0=主动模式（Proxy 主动连 Server）
Server=zbx-vip.mon.example.com  # HA 场景可写多个：node1,node2
Hostname=                       # 留空，使用 HostnameItem 或 ProxyGroup 自动注册
# 7.0 Proxy Group（云端池）
ProxyGroup=cloud-pool
ProxyLocalAddress=10.20.0.31:10051

### 本地数据库（医院侧小规模用 SQLite3；云端与大院用 PostgreSQL）
DBName=/var/lib/zabbix/zabbix_proxy.db
# DBHost=127.0.0.1 / DBName=zabbix_proxy （PostgreSQL 场景）

### 缓冲与断网续传（医院侧关键）
ProxyLocalBuffer=24             # 已上送数据本地保留 24 小时（便于排查）
ProxyOfflineBuffer=72           # 断网最多缓存 72 小时
ProxyMemoryBufferSize=256M      # 7.0 内存缓冲，减少磁盘写
ProxyMemoryBufferAge=600
DataSenderFrequency=1
ProxyConfigFrequency=60

### 进程（医院侧按 1/5 规模缩减）
StartPollers=40
StartPingers=15
StartTrappers=10
StartPreprocessors=8
StartDiscoverers=5
CacheSize=256M
HistoryCacheSize=512M
HistoryIndexCacheSize=128M

### 安全
TLSConnect=cert
TLSAccept=cert
TLSCAFile=/etc/zabbix/ca/ca.crt
TLSCertFile=/etc/zabbix/ca/proxy.crt
TLSKeyFile=/etc/zabbix/ca/proxy.key
Timeout=10
ExternalScripts=/usr/lib/zabbix/externalscripts
```

**医院侧带宽估算**：单院 500 监控项 / 60 s ≈ 8 NVPS，压缩后约 20~50 kbps；断网 8 小时后恢复，回传约 25 MB，按 2 Mbps 限速约 100 s 完成。

## D.4 PostgreSQL + TimescaleDB

### D.4.1 `postgresql.conf`（32C/128GB/NVMe）

```ini
max_connections = 600
shared_buffers = 32GB                  # 25% RAM
effective_cache_size = 90GB            # 70% RAM
work_mem = 32MB
maintenance_work_mem = 2GB
autovacuum_max_workers = 6
autovacuum_vacuum_cost_limit = 2000
autovacuum_naptime = 15s

wal_level = replica
max_wal_size = 32GB
min_wal_size = 4GB
checkpoint_timeout = 15min
checkpoint_completion_target = 0.9
wal_compression = on
synchronous_commit = on                # 同步备一台，保证 RPO≈0
max_wal_senders = 10
wal_keep_size = 8GB
archive_mode = on
archive_command = 'pgbackrest --stanza=zabbix archive-push %p'

random_page_cost = 1.1                 # NVMe
effective_io_concurrency = 200
default_statistics_target = 100
jit = off                              # Zabbix 场景 JIT 收益低且抖动大

shared_preload_libraries = 'timescaledb'
timescaledb.max_background_workers = 16
max_worker_processes = 40
max_parallel_workers = 16
max_parallel_workers_per_gather = 4

log_min_duration_statement = 3000
log_checkpoints = on
log_autovacuum_min_duration = 10000
```

### D.4.2 超表与压缩策略

```sql
-- 1) 扩展与超表（Zabbix 官方脚本 timescaledb.sql 已包含大部分逻辑，此处为核对与调整）
CREATE EXTENSION IF NOT EXISTS timescaledb;

-- history 类：1 天一个 chunk
SELECT create_hypertable('history',      by_range('clock', 86400), migrate_data => true);
SELECT create_hypertable('history_uint', by_range('clock', 86400), migrate_data => true);
SELECT create_hypertable('history_str',  by_range('clock', 86400), migrate_data => true);
SELECT create_hypertable('history_text', by_range('clock', 86400), migrate_data => true);
SELECT create_hypertable('history_log',  by_range('clock', 86400), migrate_data => true);

-- trends 类：7 天一个 chunk
SELECT create_hypertable('trends',      by_range('clock', 604800), migrate_data => true);
SELECT create_hypertable('trends_uint', by_range('clock', 604800), migrate_data => true);

-- 2) 压缩：history 超过 2 天、trends 超过 14 天自动压缩
ALTER TABLE history      SET (timescaledb.compress, timescaledb.compress_segmentby = 'itemid', timescaledb.compress_orderby = 'clock DESC');
ALTER TABLE history_uint SET (timescaledb.compress, timescaledb.compress_segmentby = 'itemid', timescaledb.compress_orderby = 'clock DESC');
ALTER TABLE trends       SET (timescaledb.compress, timescaledb.compress_segmentby = 'itemid', timescaledb.compress_orderby = 'clock DESC');
ALTER TABLE trends_uint  SET (timescaledb.compress, timescaledb.compress_segmentby = 'itemid', timescaledb.compress_orderby = 'clock DESC');

SELECT add_compression_policy('history',      INTERVAL '2 days');
SELECT add_compression_policy('history_uint', INTERVAL '2 days');
SELECT add_compression_policy('trends',       INTERVAL '14 days');
SELECT add_compression_policy('trends_uint',  INTERVAL '14 days');

-- 3) 观察压缩效果
SELECT hypertable_name,
       pg_size_pretty(before_compression_total_bytes) AS before,
       pg_size_pretty(after_compression_total_bytes)  AS after
FROM hypertable_compression_stats('history_uint');
```

> **前端配套设置**：`管理 → 一般 → 数据存储`（Housekeeping）中必须勾选 **Override item history period / trend period**，否则 Zabbix 不会调用 `drop_chunks`，压缩与分区删除都不会生效。
> **注意**：压缩后的 chunk 不可写入历史数据；若需补录历史（如离线 Proxy 回传超过 2 天的数据），需要先 `decompress_chunk`，因此压缩延迟必须 **大于 Proxy 最大离线缓存时间的常见值**。本方案 `ProxyOfflineBuffer=72h` 与压缩延迟 2 天存在交叠，处理策略：**将 history 压缩延迟设为 4 天**（大于 72 小时），以规避回传写入失败。

```sql
-- 采纳后的最终策略（覆盖上文 2 days）
SELECT remove_compression_policy('history', if_exists => true);
SELECT remove_compression_policy('history_uint', if_exists => true);
SELECT add_compression_policy('history',      INTERVAL '4 days');
SELECT add_compression_policy('history_uint', INTERVAL '4 days');
```

### D.4.3 Patroni 关键配置片段

```yaml
bootstrap:
  dcs:
    ttl: 30
    loop_wait: 10
    retry_timeout: 10
    maximum_lag_on_failover: 33554432     # 32MB
    synchronous_mode: true
    synchronous_mode_strict: false        # 备库全挂时允许降级，避免监控自身不可用
    postgresql:
      use_pg_rewind: true
      parameters:
        synchronous_commit: "on"
```

## D.5 前端（Nginx + PHP-FPM）

```ini
# php.ini
max_execution_time = 600
memory_limit = 512M
post_max_size = 32M
upload_max_filesize = 16M
max_input_time = 600
date.timezone = Asia/Shanghai
opcache.enable = 1
opcache.memory_consumption = 256
opcache.max_accelerated_files = 20000

# php-fpm pool
pm = dynamic
pm.max_children = 100
pm.start_servers = 20
pm.min_spare_servers = 10
pm.max_spare_servers = 30
pm.max_requests = 1000
```

```nginx
# nginx 关键片段
client_max_body_size 32m;
fastcgi_read_timeout 600;
gzip on; gzip_types text/css application/javascript application/json;
add_header X-Frame-Options "SAMEORIGIN";     # 若需门户 iframe 嵌入，改为 ALLOW-FROM/CSP frame-ancestors
add_header Content-Security-Policy "frame-ancestors 'self' https://ops.example.com;";
```

## D.6 Grafana

| 配置项 | 值 | 说明 |
| --- | --- | --- |
| 数据源 | Zabbix 插件（`alexanderzobnin-zabbix-app`），URL 指向前端 SLB `/api_jsonrpc.php` | 使用 API Token 认证 |
| 数据源缓存 | 开启，TTL 30 s | 减少 API 压力 |
| Trends 支持 | 开启（"Use trends" from 7d） | 长时间范围查询走 trends，显著提速 |
| 告警 | 关闭 Grafana 自身告警 | 告警统一在 Zabbix，避免双源 |
| 匿名访问 | 关闭；值班墙使用专用只读账号 | — |
| 会话 | 值班墙账号会话不过期（`login_maximum_lifetime_duration`） | 防止大屏掉登录 |
| Provisioning | Dashboard 与数据源均通过文件 provisioning（Git 管理） | 禁止生产 UI 直接编辑 |
| 渲染插件 | 安装 image renderer（用于报表与告警快照，可选） | — |

## D.7 容量与进程数速算

| 公式 | 说明 |
| --- | --- |
| `NVPS = Σ(监控项数 / 采集间隔)` | 采集能力基准 |
| `StartPollers ≈ 被动监控项 NVPS × 平均耗时(s) × 1.5` | 主动模式下大部分负载在 Trappers |
| `StartTrappers ≈ (主动 Agent 数 + Proxy 数 + Sender QPS) / 50` | 至少 20 |
| `StartPreprocessors ≈ 依赖项/JS 预处理 NVPS / 200` | 本方案依赖项多，取 32 |
| `ValueCacheSize ≈ 触发器引用的监控项数 × 平均历史窗口值数 × 32B × 2` | 计算型/聚合项多时翻倍 |
| `HistoryCacheSize ≈ NVPS × 60s × 100B × 3` | 保证 DB 抖动 3 分钟不丢数 |
| `CacheSize ≈ (主机数 × 2KB) + (监控项数 × 1.5KB) + (触发器数 × 1KB) × 1.5` | 配置缓存 |

**中型规模取值验证**：ValueCache 4G 可缓存约 6,000 万个值，覆盖本方案全部触发器窗口需求；HistoryCache 2G 可缓冲约 6 分钟写入。

## D.8 内核与系统参数

```ini
# /etc/sysctl.d/99-zabbix.conf
net.core.somaxconn = 4096
net.ipv4.tcp_max_syn_backlog = 8192
net.ipv4.ip_local_port_range = 10000 65000
net.ipv4.tcp_tw_reuse = 1
net.ipv4.tcp_fin_timeout = 15
net.core.rmem_max = 16777216
net.core.wmem_max = 16777216
vm.swappiness = 10
vm.overcommit_memory = 0
kernel.shmmax = 68719476736
fs.file-max = 2097152

# /etc/security/limits.d/zabbix.conf
zabbix soft nofile 65536
zabbix hard nofile 65536
zabbix soft nproc  32768
zabbix hard nproc  32768
```

## D.9 上线前检查清单

| # | 检查项 | 通过标准 |
| --- | --- | --- |
| 1 | HA 双节点状态 | 前端显示 1 Active + 1 Standby |
| 2 | 数据库主备与同步复制 | `patronictl list` 正常，复制延迟 < 1s |
| 3 | TimescaleDB 压缩生效 | `hypertable_compression_stats` 压缩比 > 5× |
| 4 | Housekeeping override 已开启 | 前端设置勾选 |
| 5 | 采集队列 | `zabbix[queue,10m]` < 100 |
| 6 | 缓存空闲率 | 全部 > 50% |
| 7 | 不支持的监控项 | < 5 个且均有说明 |
| 8 | Proxy 全部在线 | `lastaccess` < 60s |
| 9 | TLS 加密 | 所有 Agent/Proxy 连接均为加密（前端可见加密状态） |
| 10 | 通知渠道 | 企微/短信/电话/ITSM 测试全部送达 |
| 11 | 告警依赖 | 断网演练仅 1 条通知 |
| 12 | 大屏 | D1~D10 全部渲染正常，无 "No data" 面板 |
| 13 | 权限隔离 | 租户账号越权测试全部拒绝 |
| 14 | PHI 扫描 | history/日志/告警消息抽样零命中 |
| 15 | 备份 | 全量备份成功且完成一次恢复演练 |
| 16 | Runbook | P1/P2 触发器 100% 有 runbook 链接 |
