# 附录 A · 云 PACS 监控指标字典

> 配套文档：[《云 PACS 可视化监控系统技术方案》](../云PACS可视化监控系统技术方案.md)
> 版本：V1.0 ｜ 更新日期：2026-08-30

## 使用说明

| 列 | 含义 |
| --- | --- |
| 指标名称 | 业务可读名称，用于大屏与告警 |
| Key | Zabbix 监控项 Key（含 LLD 宏与用户宏） |
| 类型 | AGT=Agent2；DEP=依赖项；HTTP=HTTP Agent；CALC=计算型；TRAP=Trapper；SNMP=SNMP；EXT=外部检查；ICMP=Simple check；JMX=JMX；ODBC=数据库监控；SCR=Script；INT=Internal；BRW=Browser |
| 间隔 | 采集间隔 |
| 单位 | Zabbix 单位（`s`/`B`/`%`/`!ops`/空） |
| 保留 | history / trends（对应正文 7.2 分级） |
| 级别 | 建议告警级别：D=Disaster、H=High、A=Average、W=Warning、I=Info、—=不告警仅展示 |

**数据分级对照**：T1=90d/25M、T2=30d/13M、T3=14d/13M、T4=7d/13M、T6=7d/—

---

## A.1 L1 基础设施 — 主机（模板 `T-OS-Linux-Base`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| ICMP 可达性 | `icmpping` | ICMP | 30s | | T4 | 连续 3 次失败 | H |
| ICMP 丢包率 | `icmppingloss` | ICMP | 30s | % | T4 | >5% 持续 3m | A |
| ICMP 响应时间 | `icmppingsec` | ICMP | 30s | s | T4 | >0.15s 持续 5m | W |
| Agent 可用性 | `zabbix[host,agent,available]` | INT | 1m | | T2 | =0 持续 3m | A |
| Agent 版本 | `agent.version` | AGT | 1d | | T5 | 低于基线版本 | I |
| CPU 使用率 | `system.cpu.util` | AGT | 1m | % | T2 | min(10m)>90 | A |
| CPU iowait | `system.cpu.util[,iowait]` | AGT | 1m | % | T2 | avg(10m)>25 | W |
| CPU steal | `system.cpu.util[,steal]` | AGT | 1m | % | T3 | avg(10m)>10 | W |
| CPU 负载（5 分钟/核） | `system.cpu.load[all,avg5]` | AGT | 1m | | T2 | >核数×1.5 持续 10m | W |
| CPU 核数 | `system.cpu.num` | AGT | 1d | | T5 | — | — |
| 上下文切换 | `system.cpu.switches` | AGT | 1m | !ops | T3 | 突增 3× | — |
| 内存使用率 | `vm.memory.utilization` | AGT | 1m | % | T2 | min(10m)>92 | A |
| 可用内存 | `vm.memory.size[available]` | AGT | 1m | B | T2 | <5% 总量 | A |
| Swap 剩余率 | `system.swap.size[,pfree]` | AGT | 5m | % | T3 | <50 | W |
| OOM Kill 事件 | `logrt[/var/log/messages,"Out of memory",,,skip]` | AGT | 1m | | T6 | >0 | H |
| 文件系统发现 | `vfs.fs.get` | AGT | 1h | | — | — | — |
| 磁盘使用率 | `vfs.fs.dependent.size[{#FSNAME},pused]` | DEP | 1m | % | T2 | >90（影像盘 >85） | A / **D** |
| 磁盘可用空间 | `vfs.fs.dependent.size[{#FSNAME},free]` | DEP | 1m | B | T2 | 配合预测 | — |
| 磁盘剩余天数预测 | `timeleft()` 触发器 | — | — | | — | <14d | H |
| inode 剩余率 | `vfs.fs.dependent.inode[{#FSNAME},pfree]` | DEP | 5m | % | T2 | <15 | A |
| 磁盘只读检测 | `vfs.file.exists[]` + 写测试 | AGT | 5m | | T3 | 不可写 | D |
| 磁盘 IO 利用率 | `vfs.dev.util[{#DEVNAME}]` | AGT | 1m | % | T2 | avg(10m)>90 | W |
| 磁盘读写延迟 | `vfs.dev.read.await[{#DEVNAME}]` / `write.await` | AGT | 1m | s | T2 | >0.05 持续 10m | W |
| 磁盘读写 IOPS | `vfs.dev.read.rate` / `write.rate` | AGT | 1m | !ops | T2 | — | — |
| 网卡发现 | `net.if.discovery` | AGT | 1h | | — | — | — |
| 网卡入/出流量 | `net.if.in[{#IFNAME}]` / `net.if.out` | AGT | 1m | bps | T2 | >80% 带宽持续 10m | W |
| 网卡错包/丢包 | `net.if.in.errors` / `net.if.in.dropped` | AGT | 1m | | T3 | 增量>0 持续 5m | W |
| TCP 连接数 | `net.tcp.socket.count[,,,established]` | AGT | 1m | | T3 | >阈值 | W |
| TIME_WAIT 数 | `net.tcp.socket.count[,,,time_wait]` | AGT | 1m | | T3 | >30000 | W |
| 监听端口存活 | `net.tcp.listen[{$PORT}]` | AGT | 1m | | T2 | =0 | H |
| 关键进程数 | `proc.num[{#PROCNAME}]` | AGT | 1m | | T2 | =0 | H |
| 进程内存占用 | `proc.mem[{#PROCNAME},,,,rss]` | AGT | 1m | B | T3 | >阈值 | W |
| 系统启动时长 | `system.uptime` | AGT | 5m | uptime | T2 | <300s（意外重启） | A |
| 登录用户数 | `system.users.num` | AGT | 5m | | T3 | — | — |
| 系统时间偏差 | `system.localtime[utc]` + CALC | CALC | 5m | s | T2 | abs>60 | **H** |
| 打开文件描述符 | `kernel.maxfiles`、`proc.get` 派生 | AGT | 5m | % | T3 | >85% | W |
| 僵尸进程数 | `proc.num[,,zomb]` | AGT | 5m | | T3 | >20 | W |
| 硬件温度/电源/风扇 | IPMI 传感器 | IPMI | 5m | | T3 | 越限 | H |
| RAID 阵列状态 | `system.run[/usr/local/bin/raid_status.sh]` | AGT | 5m | | T2 | 非 Optimal | H |
| 安全登录失败数 | `logrt[/var/log/secure,"Failed password",,,skip]` | AGT | 1m | | T6 | 5m 内 >20 | W |

## A.2 L1 存储

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 对象存储桶发现 | `s3.bucket.discovery` | SCR | 1h | | — | — | — |
| 桶已用容量 | `s3.bucket.size[{#BUCKET}]` | DEP | 1h | B | T1 | >80% 配额 | A |
| 桶对象数 | `s3.bucket.objects[{#BUCKET}]` | DEP | 1h | | T1 | — | — |
| 存储总容量/已用/可用 | `storage.capacity.total/used/free` | HTTP | 5m | B | T1 | 使用率>85 | H |
| 存储剩余可用天数 | `timeleft(/H/storage.capacity.used,7d,{$CAP})` | 触发器 | — | d | — | <30d/<14d/<7d | W/H/D |
| S3 API 请求速率 | `s3.api.requests.rate` | HTTP | 1m | !ops | T2 | — | — |
| S3 API 错误率 | `s3.api.error.rate` | DEP | 1m | % | T1 | >0.1 持续 5m | H |
| S3 API 延迟 P95 | `s3.api.latency.p95` | DEP | 1m | s | T1 | >1 持续 10m | A |
| Ceph 集群健康 | `ceph.health` | AGT | 1m | | T1 | ≠HEALTH_OK | H（ERR=D） |
| Ceph OSD up/in 数 | `ceph.osd.up` / `ceph.osd.in` | AGT | 1m | | T1 | 少于总数 | H |
| Ceph PG 非 active+clean | `ceph.pg.degraded` 等 | AGT | 1m | | T1 | >0 持续 10m | A |
| Ceph OSD nearfull/full | `ceph.osd.nearfull` | AGT | 5m | | T1 | >0 | H |
| Ceph 读写吞吐/IOPS/延迟 | `ceph.rd_bytes` 等 | AGT | 1m | Bps | T2 | 延迟>50ms | W |
| Ceph 数据重建进度 | `ceph.recovery.percent` | AGT | 1m | % | T2 | 持续>1h 未完成 | W |
| NAS 挂载可用性 | `vfs.file.exists[{$MOUNT}/.probe]` + 写测试 | AGT | 5m | | T2 | 失败 | D |
| NAS 容量与 IOPS | SNMP / 厂商 API | SNMP | 5m | B | T2 | 使用率>85 | H |
| 冷热分层迁移积压 | `pacs.storage.tier.backlog` | TRAP | 5m | | T1 | >阈值或年龄>24h | A |
| 分层迁移失败数 | `pacs.storage.tier.failed` | TRAP | 5m | | T1 | >0 | A |
| 影像副本一致性巡检 | `pacs.storage.integrity.mismatch` | TRAP | 1d | | T1 | >0 | **D** |

## A.3 L1 网络与链路

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 到云端链路可达 | `icmpping[{$CLOUD.EP},4,,,1000]` | ICMP | 30s | | T1 | 连续 3 次失败 | **D**（院区离线） |
| 链路丢包率 | `icmppingloss[{$CLOUD.EP}]` | ICMP | 30s | % | T1 | >1 / >5 | W/H |
| 链路 RTT | `icmppingsec[{$CLOUD.EP},,,,avg]` | ICMP | 30s | s | T1 | >0.05 持续 10m | W |
| 链路抖动 | CALC（RTT 标准差 10m） | CALC | 1m | s | T1 | >0.02 | W |
| 专线带宽利用率（上行） | SNMP 接口 + CALC | CALC | 1m | % | T1 | >80 持续 10m | A |
| 接口状态（up/down） | `net.if.status[{#SNMPINDEX}]` | SNMP | 1m | | T2 | down（非计划） | H |
| 接口错包/CRC/丢弃 | `net.if.in.errors[{#SNMPINDEX}]` | SNMP | 1m | | T2 | 增量>0 持续 10m | W |
| 交换机 CPU/内存 | `system.cpu.util[snmp]` | SNMP | 1m | % | T2 | >85 | W |
| 交换机温度 | 厂商 OID | SNMP | 5m | °C | T3 | 越限 | H |
| 设备重启检测 | `system.uptime[snmp]` | SNMP | 5m | uptime | T2 | <10m | H |
| 防火墙会话数 | 厂商 OID | SNMP | 1m | | T2 | >85% 上限 | A |
| VPN 隧道状态 | 厂商 OID / 脚本 | SNMP | 1m | | T1 | down | H |
| DNS 解析可用性 | `net.dns[,{$DOMAIN},A,3,2]` | AGT | 1m | | T2 | =0 持续 3m | H |
| DNS 解析耗时 | `net.dns.perf[]` | AGT | 1m | s | T3 | >1 | W |
| TLS 证书剩余天数 | `web.certificate.get[{$FQDN}]` → DEP | HTTP | 12h | | T1 | <30/<7 | W/H |
| NTP 源可用性 | `system.run[chronyc tracking]` 解析 | AGT | 5m | | T2 | 不同步 | A |

## A.4 L2 中间件与数据库

### A.4.1 Nginx / 接入网关

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 进程存活 | `proc.num[nginx]` | AGT | 1m | | T2 | =0 | H |
| 活动连接数 | `nginx.connections.active` | AGT | 1m | | T2 | >90% worker 上限 | W |
| 请求速率 | `nginx.requests.rate` | AGT | 1m | !ops | T2 | — | — |
| 5xx 比例 | CALC（access log 或 stub） | CALC | 1m | % | T1 | >1 持续 5m | H |
| upstream 响应时间 P95 | 日志分析 → TRAP | TRAP | 1m | s | T1 | >2 | A |
| upstream 不可用节点数 | `nginx.upstream.down` | HTTP | 1m | | T1 | >0 | H |

### A.4.2 JVM（PACS Java 微服务，模板 `T-APP-JVM`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 堆内存使用率 | `jmx["java.lang:type=Memory","HeapMemoryUsage.used"]` + CALC | JMX | 1m | % | T2 | >90 持续 10m | A |
| 老年代使用率 | `jmx["java.lang:type=MemoryPool,name=G1 Old Gen",...]` | JMX | 1m | % | T2 | >90 且 FullGC 频繁 | H |
| Full GC 次数 | `jmx["java.lang:type=GarbageCollector,...","CollectionCount"]` | JMX | 1m | | T2 | 增量>3/5m | A |
| GC 累计耗时 | `...CollectionTime` → 变化率 | JMX | 1m | % | T2 | >10% 时间占比 | A |
| 线程数 | `jmx["java.lang:type=Threading","ThreadCount"]` | JMX | 1m | | T2 | >阈值 | W |
| 死锁线程数 | `jmx[...,"DeadlockedThreadCount"]` | JMX | 5m | | T2 | >0 | H |
| 类加载数 | `jmx["java.lang:type=ClassLoading",...]` | JMX | 5m | | T3 | 持续增长 | W |
| JVM 运行时长 | `jmx["java.lang:type=Runtime","Uptime"]` | JMX | 5m | s | T2 | <300s（意外重启） | A |

### A.4.3 PostgreSQL / MySQL

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 实例可用性 | `pgsql.ping` | AGT | 30s | | T1 | =0 | **D** |
| 连接使用率 | `pgsql.connections.sum` / `max_connections` | AGT | 1m | % | T1 | >85 | A |
| 事务速率 TPS | `pgsql.transactions.rate` | AGT | 1m | !ops | T2 | — | — |
| 慢查询数 | `pgsql.queries.slow.count` | AGT | 1m | | T1 | 增量>10/5m | A |
| 最长事务时长 | `pgsql.transactions.longest` | AGT | 1m | s | T1 | >300 | A |
| 锁等待数 | `pgsql.locks.waiting` | AGT | 1m | | T1 | >5 持续 5m | A |
| 死锁数 | `pgsql.deadlocks.rate` | AGT | 1m | | T1 | 增量>0 | A |
| 缓存命中率 | `pgsql.cache.hit` | AGT | 1m | % | T2 | <95 | W |
| 复制延迟（字节/秒） | `pgsql.replication.lag.sec` | AGT | 30s | s | T1 | >60 / >300 | A/H |
| 备库数量 | `pgsql.replication.count` | AGT | 1m | | T1 | 少于期望 | H |
| 数据库大小 | `pgsql.db.size[{#DBNAME}]` | AGT | 1h | B | T1 | 增长异常 | W |
| 表膨胀率 | `pgsql.bloating_tables` | AGT | 1h | | T2 | >阈值 | W |
| autovacuum 活动数 | `pgsql.autovacuum.count` | AGT | 5m | | T2 | 长期>0 且膨胀 | W |
| WAL 生成速率 | `pgsql.wal.write` | AGT | 1m | Bps | T2 | 突增 | W |
| 归档失败数 | `pgsql.archive.failed_count` | AGT | 5m | | T1 | >0 | H |

### A.4.4 Redis / Kafka / Elasticsearch / MinIO

| 指标名称 | Key | 类型 | 间隔 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- |
| Redis 可用性 | `redis.ping` | AGT | 30s | T1 | =0 | H |
| Redis 内存使用率 | `redis.memory.used_memory` / maxmemory | AGT | 1m | T2 | >85 | A |
| Redis 命中率 | CALC（hits/(hits+misses)） | CALC | 1m | T2 | <80 | W |
| Redis 阻塞客户端 | `redis.clients.blocked` | AGT | 1m | T2 | >0 持续 5m | W |
| Redis 主从延迟 | `redis.slave.repl_offset` 差值 | CALC | 1m | T1 | >10MB | A |
| Redis 持久化失败 | `redis.rdb.last_bgsave_status` | AGT | 5m | T1 | 失败 | A |
| Kafka Broker 存活 | `kafka.broker.state` | HTTP/JMX | 1m | T1 | 少于期望 | H |
| Kafka 消费组 Lag | `kafka.consumer.lag[{#GROUP},{#TOPIC}]` | HTTP | 1m | **T1** | >10000 或持续增长 15m | **H** |
| Kafka 离线分区数 | `kafka.partitions.offline` | JMX | 1m | T1 | >0 | **D** |
| Kafka ISR 收缩速率 | `kafka.isr.shrinks.rate` | JMX | 1m | T2 | >0 持续 | A |
| Kafka 生产/消费速率 | `kafka.messages.in.rate` | JMX | 1m | T2 | 骤降 60% | A |
| ES 集群状态 | `elasticsearch.cluster.health.status` | HTTP | 1m | T1 | yellow/red | A/**D** |
| ES 未分配分片 | `elasticsearch.cluster.unassigned_shards` | HTTP | 1m | T1 | >0 持续 10m | A |
| ES 查询延迟 P95 | `elasticsearch.query.latency` | HTTP | 1m | T2 | >1s | W |
| MinIO 在线节点/磁盘 | `minio.nodes.online` | HTTP | 1m | T1 | 少于期望 | H |
| MinIO API 错误率 | `minio.api.error.rate` | HTTP | 1m | T1 | >0.5% | H |

### A.4.5 Kubernetes

| 指标名称 | Key | 类型 | 间隔 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- |
| 节点 Ready 数 | `kube.node.ready.count` | HTTP | 1m | T1 | 少于期望 | H |
| 节点资源分配率 | `kube.node.cpu.allocatable.util` | HTTP | 1m | T2 | >85 | W |
| Pod Pending 数 | `kube.pod.pending[{#NS}]` | HTTP | 1m | T1 | >0 持续 10m | A |
| Pod CrashLoopBackOff 数 | `kube.pod.crashloop[{#NS}]` | HTTP | 1m | T1 | >0 | H |
| Pod 重启次数（增量） | `kube.pod.restarts[{#POD}]` | HTTP | 1m | T2 | 5m 内 >3 | A |
| Deployment 可用副本比 | `kube.deployment.replicas.available[{#DEPLOY}]` | HTTP | 1m | T1 | <期望 | H |
| PVC 使用率 | `kube.pvc.used[{#PVC}]` | HTTP | 5m | T1 | >85 | A |
| HPA 触顶 | `kube.hpa.current_replicas` = max | HTTP | 1m | T2 | 持续 15m | W |
| 节点驱逐/OOM 事件 | `kube.events.oom` | HTTP | 1m | T2 | >0 | A |

## A.5 L3 PACS 应用服务（模板 `T-APP-PACS-Service`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 业务指标快照（主项） | `pacs.biz.raw` | HTTP | 1m | | T3 | 采集失败/数据陈旧>3m | **H** |
| 健康检查状态 | `pacs.health.status` | HTTP | 30s | | T1 | ≠200 持续 2m | H |
| 健康检查耗时 | `pacs.health.rt` | HTTP | 30s | s | T2 | >2 | W |
| 服务实例数 | `pacs.service.instances[{$APP}]` | CALC | 1m | | T1 | <期望 | H |
| 服务版本 | `pacs.service.version` | DEP | 1h | | T5 | 变化 → Info 事件 | I |
| 接口 QPS | `pacs.api.qps[{#API}]` | DEP | 1m | !ops | T2 | 骤降 60% | A |
| 接口 5xx 错误率 | `pacs.api.error_rate[{#API}]` | DEP | 1m | % | **T1** | >1 持续 5m | **H** |
| 接口 4xx 比例 | `pacs.api.client_error_rate[{#API}]` | DEP | 1m | % | T2 | >10 突增 | W |
| 接口时延 P50/P95/P99 | `pacs.api.rt.p50/p95/p99[{#API}]` | DEP | 1m | s | **T1** | P95>SLO | A |
| 线程池活跃率 | `pacs.threadpool.active_pct[{#POOL}]` | DEP | 1m | % | T2 | >85 持续 5m | A |
| 线程池队列长度 | `pacs.threadpool.queue[{#POOL}]` | DEP | 1m | | T2 | >阈值 | A |
| 线程池拒绝数 | `pacs.threadpool.rejected[{#POOL}]` | DEP | 1m | | T1 | 增量>0 | **H** |
| DB 连接池使用率 | `pacs.datasource.active_pct` | DEP | 1m | % | T2 | >90 | A |
| DB 连接等待耗时 | `pacs.datasource.wait_ms` | DEP | 1m | s | T2 | >1 | A |
| 内部任务队列深度 | `pacs.task.queue.depth[{#QUEUE}]` | DEP | 1m | | T1 | >阈值且增长 | H |
| 任务处理速率 | `pacs.task.rate[{#QUEUE}]` | DEP | 1m | !ops | T2 | =0 且队列>0 | H |
| 任务失败数 | `pacs.task.failed[{#QUEUE}]` | DEP | 1m | | T1 | 增量>0 | A |
| 错误日志速率 | `logrt[/var/log/pacs/app.log,"(ERROR\|FATAL)",,,skip]` | AGT | 1m | | T6 | >3× 基线 | W |
| 分布式锁/选主状态 | `pacs.leader.status` | DEP | 1m | | T1 | 无主>1m | H |
| 缓存（本地/Redis）命中率 | `pacs.cache.hit_pct` | DEP | 1m | % | T2 | <60 | W |

## A.6 L4 影像业务层 ★

### A.6.1 影像接收（模板 `T-BIZ-Ingest-Pipeline` / `T-EDGE-Gateway`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Instance 接收速率 | `pacs.ingest.instance.rate` | DEP | 1m | !ops | **T1** | 工作时段=0 持续 10m | **H** |
| Instance 接收成功数 | `pacs.ingest.instance.success` | DEP | 1m | | T1 | — | — |
| Instance 接收失败数 | `pacs.ingest.instance.failed` | DEP | 1m | | T1 | 5m 内 >10 | A |
| 接收成功率（SLI-01） | `pacs.ingest.success_rate` | CALC | 1m | % | **T1** | <99.5 持续 5m | **H** |
| Study 新增速率 | `pacs.ingest.study.rate` | DEP | 1m | !ops | T1 | 低于同比基线 40% | A |
| Study 完成数 | `pacs.ingest.study.completed` | DEP | 1m | | T1 | — | — |
| 失败原因-关联拒绝 | `pacs.ingest.failed[assoc_reject]` | DEP | 1m | | T1 | 增量>0 持续 | A |
| 失败原因-超时 | `pacs.ingest.failed[timeout]` | DEP | 1m | | T1 | 5m>5 | A |
| 失败原因-存储错误 | `pacs.ingest.failed[storage_error]` | DEP | 1m | | T1 | >0 | **H** |
| 失败原因-去标识失败 | `pacs.ingest.failed[deid_error]` | DEP | 1m | | T1 | >0 | **D**（合规） |
| 失败原因-非法 DICOM | `pacs.ingest.failed[invalid_dicom]` | DEP | 1m | | T1 | 突增 | W |
| 接收队列深度 | `pacs.ingest.queue.depth` | DEP | 1m | | T1 | >500 且增长 | H |
| 队列最老任务年龄 | `pacs.ingest.queue.oldest_age` | DEP | 1m | s | T1 | >600 | **H** |
| 边缘上传积压字节 | `pacs.edge.upload.backlog_bytes` | DEP | 1m | B | T1 | >10GB 或持续增长 30m | H |
| 边缘上传速率 | `pacs.edge.upload.rate` | DEP | 1m | Bps | T1 | =0 且积压>0 | H |
| 传输重试率 | `pacs.edge.upload.retry_rate` | DEP | 1m | % | T1 | >5 | A |
| 网关本地缓存使用率 | `pacs.edge.cache.used_pct` | DEP | 1m | % | T1 | >80 | H |
| Study 完整性异常数 | `pacs.ingest.incomplete_study` | ODBC | 5m | | **T1** | >0 | **D** |
| 重复 SOP UID 数 | `pacs.ingest.duplicate_uid` | DEP | 5m | | T1 | 突增 | W |
| 单检查平均大小（按 Modality） | `pacs.ingest.study.avgsize[{#MODALITY}]` | DEP | 5m | B | T1 | 偏离基线 50% | W |
| DICOM 关联并发数 | `pacs.dicom.assoc.active` | DEP | 1m | | T2 | >85% 上限 | A |
| DICOM 关联建立失败数 | `pacs.dicom.assoc.failed` | DEP | 1m | | T1 | 增量>0 | A |

### A.6.2 归档与分层（模板 `T-BIZ-Archive`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 归档延迟 P50 | `pacs.archive.delay.p50` | DEP | 1m | s | T1 | — | — |
| 归档延迟 P95（SLI-02） | `pacs.archive.delay.p95` | DEP | 1m | s | **T1** | >300 / >900 | A/**H** |
| 归档延迟 P99 | `pacs.archive.delay.p99` | DEP | 1m | s | T1 | >1800 | H |
| 单次归档延迟（事件） | `pacs.archive.delay` | TRAP | 事件 | s | T1 | `nodata(10m)` | H |
| 24h 归档完成率（SLI-03） | `pacs.archive.completion_rate` | CALC | 5m | % | **T1** | <99.9 | **H** |
| 待归档积压数 | `pacs.archive.pending` | DEP | 1m | | T1 | >200 且增长 | H |
| 待归档最老年龄 | `pacs.archive.pending.oldest_age` | DEP | 1m | s | T1 | >1800 | **H** |
| 归档失败数 | `pacs.archive.failed` | DEP | 1m | | T1 | 增量>0 | A |
| 去标识失败数 | `pacs.archive.deid_failed` | DEP | 1m | | T1 | >0 | **D** |
| 压缩/转码耗时 P95 | `pacs.archive.transcode.p95` | DEP | 1m | s | T2 | >30 | W |
| 压缩失败率 | `pacs.archive.transcode.fail_rate` | DEP | 1m | % | T1 | >1 | A |
| 分层迁移速率 | `pacs.archive.tier.rate` | DEP | 5m | !ops | T2 | =0 且积压>0 | A |

### A.6.3 调阅与阅片（模板 `T-BIZ-View-Pipeline`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| WADO 请求速率 | `pacs.view.wado.qps` | DEP | 1m | !ops | T1 | 骤降 60% | A |
| WADO 错误数 | `pacs.view.wado.errors` | DEP | 1m | | T1 | — | — |
| 调阅可用性（SLI-04） | `pacs.view.availability` | CALC | 1m | % | **T1** | <99.9 持续 3m | **D** |
| 首图时间 P50 | `pacs.view.ttfi.p50` | DEP | 1m | s | T1 | — | — |
| 首图时间 P95（SLI-05） | `pacs.view.ttfi.p95` | DEP | 1m | s | **T1** | >3 持续 10m | A |
| 首图时间 P99 | `pacs.view.ttfi.p99` | DEP | 1m | s | T1 | >8 | A |
| 整套加载时间 P95（SLI-06） | `pacs.view.study_load.p95` | DEP | 1m | s | **T1** | >15 | A |
| 流化/解码失败率 | `pacs.view.stream.fail_rate` | DEP | 1m | % | T1 | >0.5 | H |
| 缓存命中率 | `pacs.view.cache_hit` | DEP | 1m | % | T1 | <60 | W |
| 预取成功率 | `pacs.view.prefetch.success` | DEP | 5m | % | T1 | <95 | W |
| 预取提前量中位数 | `pacs.view.prefetch.lead_time` | DEP | 5m | s | T2 | <0（未赶上） | W |
| 并发阅片会话数 | `pacs.view.sessions.active` | DEP | 1m | | T1 | >容量基线 | W |
| 大 Study 调阅耗时 P95 | `pacs.view.large_study.p95` | DEP | 5m | s | T1 | >30 | W |
| 移动端调阅成功率 | `pacs.view.mobile.success_rate` | DEP | 5m | % | T1 | <99 | A |

### A.6.4 DICOM 协议服务与拨测（模板 `T-BIZ-DICOM-Endpoint`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 拨测结果（主项） | `pacs.dicom.probe[{$DICOM.AE.TARGET}]` | EXT | 1m | | T3 | 采集失败 | A |
| C-ECHO 状态（SLI-07） | `pacs.dicom.cecho.status` | DEP | 1m | | **T1** | 连续 2 次失败 | **D** |
| C-ECHO RTT | `pacs.dicom.cecho.rtt` | DEP | 1m | s | T1 | >2 | A |
| C-FIND 状态（SLI-08） | `pacs.dicom.cfind.status` | DEP | 5m | | T1 | 失败 | H |
| C-FIND 耗时 | `pacs.dicom.cfind.rtt` | DEP | 5m | s | T1 | >3 | A |
| C-FIND 返回条数 | `pacs.dicom.cfind.count` | DEP | 5m | | T2 | =0（应有测试数据） | A |
| C-STORE 状态 | `pacs.dicom.cstore.status` | DEP | 5m | | T1 | 失败 | H |
| C-STORE 耗时 | `pacs.dicom.cstore.rtt` | DEP | 5m | s | T1 | >10 | A |
| C-MOVE 状态 | `pacs.dicom.cmove.status` | DEP | 5m | | T1 | 失败 | H |
| DICOM 端口连通性 | `net.tcp.service[tcp,{$AE.HOST},{$AE.PORT}]` | AGT | 1m | | T1 | =0 | H |
| QIDO-RS 拨测 | `pacs.dicomweb.qido.status` | HTTP | 5m | | T1 | ≠200 | H |
| WADO-RS 拨测 | `pacs.dicomweb.wado.status` | HTTP | 5m | | T1 | ≠200 | **D** |
| WADO-RS 拨测耗时 | `pacs.dicomweb.wado.rt` | HTTP | 5m | s | T1 | >3 | A |
| STOW-RS 拨测 | `pacs.dicomweb.stow.status` | HTTP | 5m | | T1 | ≠200 | H |
| DIMSE 错误码分布 | `pacs.dicom.status_code[{#CODE}]` | DEP | 5m | | T2 | 突增 | W |

### A.6.5 影像设备 Modality（模板 `T-BIZ-Modality`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 设备发现（LLD） | `pacs.modality.discovery` | DEP | 10m | | — | — | — |
| 设备网络可达 | `icmpping[{#MODALITY.IP}]` | ICMP | 1m | | T2 | 连续 3 次失败 | A |
| 设备 DICOM 端口 | `net.tcp.service[tcp,{#MODALITY.IP},{#PORT}]` | AGT | 5m | | T2 | =0 | A |
| 最近推送时长 | `pacs.modality.last_recv_age[{#AET}]` | DEP | 5m | s | **T1** | 工作时段 >{$MODALITY.IDLE.WARN} | A |
| 设备推送 Instance 数 | `pacs.modality.instance.rate[{#AET}]` | DEP | 5m | !ops | T1 | — | — |
| 设备推送失败数 | `pacs.modality.failed[{#AET}]` | DEP | 5m | | T1 | 增量>0 | A |
| 设备推送失败率 | `pacs.modality.fail_rate[{#AET}]` | CALC | 5m | % | T1 | >1 | A |
| MWL 查询成功率 | `pacs.mwl.success_rate` | DEP | 1m | % | **T1** | <99 持续 5m | **H** |
| MWL 查询耗时 P95 | `pacs.mwl.rt.p95` | DEP | 1m | s | T1 | >3 | A |
| MWL 查询量 | `pacs.mwl.query.rate` | DEP | 1m | !ops | T1 | 工作时段=0 持续 15m | H |

### A.6.6 集成接口

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| HL7 接收速率 | `pacs.integration.hl7.in.rate` | DEP | 1m | !ops | T1 | 工作时段=0 持续 15m | **H** |
| HL7 ACK 失败数 | `pacs.integration.hl7.ack_fail` | DEP | 1m | | T1 | 增量>0 | A |
| HL7 ACK 失败率（SLI-09） | `pacs.integration.hl7.ack_fail_rate` | CALC | 1m | % | **T1** | >1 持续 10m | **H** |
| HL7 队列积压 | `pacs.integration.hl7.queue` | DEP | 1m | | T1 | >100 | A |
| HL7 最老消息年龄 | `pacs.integration.hl7.oldest_age` | DEP | 1m | s | T1 | >300 | H |
| MLLP 端口连通 | `net.tcp.service[tcp,{$HL7.HOST},2575]` | AGT | 1m | | T1 | =0 | H |
| 报告回写成功率 | `pacs.integration.report.success_rate` | DEP | 5m | % | T1 | <99 | H |
| AI 任务成功率 | `pacs.integration.ai.success_rate` | DEP | 5m | % | T2 | <95 | A |
| AI 任务耗时 P95 | `pacs.integration.ai.rt.p95` | DEP | 5m | s | T2 | >120 | W |
| 区域平台接口可用性 | `pacs.integration.regional.status` | HTTP | 5m | | T1 | ≠200 | A |
| 云胶片服务可用性 | `pacs.integration.film.status` | HTTP | 5m | | T2 | ≠200 | A |

### A.6.7 租户维度（模板 `T-TENANT-Profile`，挂载于租户虚拟主机）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 租户健康度（0~3） | `pacs.tenant.health` | CALC | 1m | | T1 | ≥2 | 视级别 |
| 租户接收成功率 | `pacs.tenant.ingest.success_rate` | CALC | 1m | % | T1 | <99.5 | H |
| 租户调阅可用性 | `pacs.tenant.view.availability` | CALC | 1m | % | T1 | <99.9 | H |
| 租户 TTFI P95 | `pacs.tenant.view.ttfi.p95` | CALC | 1m | s | T1 | >3 | A |
| 租户日检查量 | `pacs.tenant.study.daily` | ODBC | 1h | | T1 | 同比降 50% | A |
| 租户存储用量 | `pacs.tenant.storage.used` | ODBC | 1h | B | T1 | >90% 配额 | A |
| 租户存储增长率 | `pacs.tenant.storage.growth` | CALC | 1d | Bps | T1 | 异常突增 | W |
| 租户带宽峰值 | `pacs.tenant.bandwidth.peak` | CALC | 5m | bps | T1 | >80% 专线 | A |
| 租户在线设备数 | `pacs.tenant.modality.online` | CALC | 5m | | T1 | 少于台账 | A |
| 租户在线用户数 | `pacs.tenant.users.online` | DEP | 5m | | T2 | — | — |
| 租户当前告警数 | `pacs.tenant.problems.count` | INT/CALC | 1m | | T2 | — | — |
| 租户本月 SLA | `sla.getsli` API | 外部 | 1d | % | T1 | <SLO | A |

## A.7 L5 用户体验（合成拨测，模板 `T-SYN-Viewer`）

| 指标名称 | Key | 类型 | 间隔 | 单位 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 端到端拨测结果（主项） | `pacs.synthetic.viewer` | BRW | 5m | | T3 | 执行失败 | H |
| 登录成功 | `pacs.synthetic.login.status` | DEP | 5m | | T1 | 连续 2 次失败 | **H** |
| 登录耗时 | `pacs.synthetic.login.duration` | DEP | 5m | s | T1 | >5 | A |
| 检索耗时 | `pacs.synthetic.search.duration` | DEP | 5m | s | T1 | >5 | A |
| 首图渲染耗时 | `pacs.synthetic.ttfi` | DEP | 5m | s | **T1** | >4 | A |
| 整套加载耗时 | `pacs.synthetic.study_load` | DEP | 5m | s | T1 | >20 | A |
| 页面 JS 错误数 | `pacs.synthetic.js_errors` | DEP | 5m | | T2 | >0 | W |
| 资源加载失败数 | `pacs.synthetic.failed_requests` | DEP | 5m | | T2 | >0 | W |
| 失败截图 | `pacs.synthetic.screenshot` | DEP | 5m | | T6 | — | — |

## A.8 监控自身（模板 `T-SELF-Zabbix`）

| 指标名称 | Key | 类型 | 间隔 | 保留 | 告警阈值 | 级别 |
| --- | --- | --- | --- | --- | --- | --- |
| 采集队列（>10m） | `zabbix[queue,10m]` | INT | 1m | T1 | >100 / >1000 | A/**H** |
| NVPS | `zabbix[wcache,values,all]` | INT | 1m | T1 | 趋势/容量 | — |
| 历史写缓存空闲率 | `zabbix[wcache,history,pfree]` | INT | 1m | T1 | <25 | **H** |
| 配置缓存空闲率 | `zabbix[rcache,buffer,pfree]` | INT | 1m | T1 | <25 | A |
| 值缓存空闲率 | `zabbix[vcache,buffer,pfree]` | INT | 1m | T1 | <25 | **H** |
| 值缓存命中率 | `zabbix[vcache,cache,hits]` | INT | 1m | T2 | <90% | W |
| 预处理队列 | `zabbix[preprocessing_queue]` | INT | 1m | T1 | >10000 | H |
| 各进程繁忙率 | `zabbix[process,<type>,avg,busy]` | INT | 1m | T2 | >75 | W |
| LLD 队列 | `zabbix[lld_queue]` | INT | 1m | T2 | >1000 | W |
| Proxy 最后通信 | `zabbix[proxy,{#PROXY},lastaccess]` | INT | 1m | **T1** | >300s | **H** |
| Proxy 未同步数据量 | `zabbix[proxy_history,,unsent]`（Proxy 侧） | INT | 1m | T1 | 持续增长 | A |
| 触发器总数/监控项总数 | `zabbix[triggers]`、`zabbix[items]` | INT | 1h | T2 | 增长异常 | — |
| 不支持的监控项数 | `zabbix[items_unsupported]` | INT | 5m | T1 | >20 或突增 | A |
| DB 大小 | `pgsql.db.size[zabbix]` | AGT | 1h | T1 | 增长异常 | W |
| Housekeeper 耗时 | `zabbix[process,housekeeper,avg,busy]` | INT | 5m | T2 | >50% | W |
| Server HA 节点状态 | `zabbix[cluster,discovery,nodes]` → LLD | INT | 1m | T1 | 备节点异常 | A |

---

## A.9 指标数量汇总

| 层级 | 指标条目（模板定义） | 实例化后估算（含 LLD） |
| --- | --- | --- |
| L1 主机与硬件 | 40 | ~54,000 |
| L1 存储 | 19 | ~4,000 |
| L1 网络与链路 | 16 | ~46,800 |
| L2 中间件与数据库 | 55 | ~25,700 |
| L3 应用服务 | 22 | ~10,800 |
| L4 影像业务 | 78 | ~62,000 |
| L5 体验拨测 | 9 | ~1,700 |
| 自监控 | 16 | ~3,000 |
| **合计** | **≈ 255 条模板指标** | **≈ 208,000 个监控项** |

> 与正文 6.10 的 NVPS 估算一致（约 21.4 万监控项，含少量未列出的辅助项）。
