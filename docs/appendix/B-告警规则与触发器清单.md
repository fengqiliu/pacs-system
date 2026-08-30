# 附录 B · 告警规则与触发器清单

> 配套文档：[《云 PACS 可视化监控系统技术方案》](../云PACS可视化监控系统技术方案.md) 第 8 章
> 版本：V1.0 ｜ 表达式语法基于 Zabbix 5.4+ 新版触发器语法

## B.1 阅读说明

- `{HOST}` 在实际模板中写作 `/{HOST.HOST}/key` 形式，本清单为可读性统一简写为 `/H/key`。
- 级别：**D**=Disaster(P1)、**H**=High(P2)、**A**=Average(P3)、**W**=Warning(P4)、**I**=Information(P5)。
- 所有触发器必须携带标签：`service`、`sli`（如适用）、`impact`、`owner`、`runbook`。
- "依赖"列表示该触发器依赖的上游触发器，上游 PROBLEM 时本触发器被抑制。

---

## B.2 P1（Disaster）级告警 —— 多租户业务中断或数据风险

| 编号 | 名称 | 表达式 | 恢复表达式 | 依赖 | 标签 | Runbook |
| --- | --- | --- | --- | --- | --- | --- |
| TRG-D01 | 云端 DICOM 服务不可用 | `count(/H/pacs.dicom.cecho.status,#3,"eq",1)>=2` | `count(/H/pacs.dicom.cecho.status,#3,"eq",0)=3` | — | `service:影像接收``sli:SLI-07``impact:all-tenant``owner:sre` | RB-DICOM-001 |
| TRG-D02 | 影像调阅服务不可用 | `avg(/H/pacs.view.availability,3m)<99.9` | `avg(/H/pacs.view.availability,10m)>99.95` | TRG-D06 | `service:影像调阅``sli:SLI-04``impact:all-tenant` | RB-VIEW-001 |
| TRG-D03 | 影像去标识化失败 | `sum(/H/pacs.archive.deid_failed,5m)>0` | `sum(/H/pacs.archive.deid_failed,30m)=0` | — | `service:归档``impact:compliance``owner:sre,security` | RB-COMP-001 |
| TRG-D04 | 影像一致性巡检发现不一致 | `last(/H/pacs.storage.integrity.mismatch)>0` | 手动关闭 | — | `service:存储``impact:data-integrity` | RB-STOR-001 |
| TRG-D05 | 存储集群健康 ERROR | `find(/H/ceph.health,,"like","ERR")=1` | `find(/H/ceph.health,,"like","OK")=1` | — | `service:存储``impact:all-tenant` | RB-STOR-002 |
| TRG-D06 | 存储集群不可写（对象存储 API 大面积失败） | `avg(/H/s3.api.error.rate,3m)>5` | `avg(/H/s3.api.error.rate,10m)<0.5` | — | `service:存储``impact:all-tenant` | RB-STOR-003 |
| TRG-D07 | 影像盘空间耗尽 | `last(/H/vfs.fs.dependent.size[/data/dicom,pused])>95` | `last(...)<90` | — | `service:存储``impact:all-tenant` | RB-STOR-004 |
| TRG-D08 | 数据库主实例不可用 | `count(/H/pgsql.ping,#3,"eq",0)>=3` | `last(/H/pgsql.ping)=1` | TRG-D09 | `service:平台``impact:all-tenant` | RB-DB-001 |
| TRG-D09 | 核心主机不可达 | `count(/H/icmpping,#3,"eq",0)=3` | `count(/H/icmpping,#3,"eq",1)>=2` | TRG-H10 | `service:基础设施``impact:node` | RB-INFRA-001 |
| TRG-D10 | Kafka 分区离线（影像任务链路阻断） | `last(/H/kafka.partitions.offline)>0` | `last(...)=0` | — | `service:平台``impact:all-tenant` | RB-MQ-001 |
| TRG-D11 | ES 集群 RED | `last(/H/elasticsearch.cluster.health.status)=2` | `last(...)=0` | — | `service:检索``impact:all-tenant` | RB-ES-001 |
| TRG-D12 | 监控平台采集积压严重 | `min(/H/zabbix[queue,10m],5m)>1000` | `max(/H/zabbix[queue,10m],10m)<200` | — | `service:监控自身``impact:monitoring` | RB-ZBX-001 |
| TRG-D13 | 监控值缓存耗尽 | `max(/H/zabbix[vcache,buffer,pfree],5m)<10` | `min(...,10m)>30` | — | `service:监控自身``impact:monitoring` | RB-ZBX-002 |

## B.3 P2（High）级告警 —— 单租户中断或 SLI 跌破 SLO

| 编号 | 名称 | 表达式 | 依赖 | 标签 |
| --- | --- | --- | --- | --- |
| TRG-H01 | 院区链路中断（医院离线） | `count(/H/icmpping[{$CLOUD.EP}],#3,"eq",0)=3` | — | `service:链路``impact:single-tenant``scope:edge` |
| TRG-H02 | 影像接收成功率跌破 SLO | `avg(/H/pacs.ingest.success_rate,5m)<99.5` | TRG-H01 | `service:影像接收``sli:SLI-01` |
| TRG-H03 | 工作时段影像接收停滞 | `avg(/H/pacs.ingest.instance.rate,10m)<{$PACS.INGEST.RATE.MIN} and dayofweek()<6 and time()>080000 and time()<180000` | TRG-H01 | `service:影像接收``impact:single-tenant` |
| TRG-H04 | 接收队列最老任务超时 | `last(/H/pacs.ingest.queue.oldest_age)>600` | TRG-H01 | `service:影像接收` |
| TRG-H05 | 边缘上传持续积压 | `min(/H/pacs.edge.upload.backlog_bytes,30m)>{$EDGE.BACKLOG.MAX} and (last(/H/pacs.edge.upload.backlog_bytes)-min(/H/pacs.edge.upload.backlog_bytes,30m))>0` | TRG-H01 | `service:影像接收``scope:edge` |
| TRG-H06 | 网关本地缓存将满 | `last(/H/pacs.edge.cache.used_pct)>80` | — | `service:影像接收``scope:edge` |
| TRG-H07 | 归档延迟严重超标 | `avg(/H/pacs.archive.delay.p95,10m)>900` | TRG-D06 | `service:归档``sli:SLI-02` |
| TRG-H08 | 归档积压最老任务超时 | `last(/H/pacs.archive.pending.oldest_age)>1800` | TRG-D06 | `service:归档` |
| TRG-H09 | 24h 归档完成率不达标 | `last(/H/pacs.archive.completion_rate)<99.9` | — | `service:归档``sli:SLI-03` |
| TRG-H10 | 主机 Agent 不可用 | `count(/H/zabbix[host,agent,available],#3,"eq",0)=3` | TRG-D09 | `service:基础设施` |
| TRG-H11 | 关键服务进程消失 | `last(/H/proc.num[{$PROC}])=0` | TRG-D09,TRG-H10 | `service:应用` |
| TRG-H12 | 服务健康检查失败 | `count(/H/pacs.health.status,#3,"ne",200)>=2` | TRG-H11 | `service:应用` |
| TRG-H13 | 接口 5xx 错误率超标 | `avg(/H/pacs.api.error_rate[{#API}],5m)>1` | TRG-H12 | `service:应用``sli:SLI-04` |
| TRG-H14 | 线程池出现拒绝 | `sum(/H/pacs.threadpool.rejected[{#POOL}],5m)>0` | — | `service:应用` |
| TRG-H15 | 业务埋点数据陈旧/中断 | `nodata(/H/pacs.biz.raw,5m)=1 or last(/H/pacs.biz.raw)=0` | TRG-H11 | `service:监控覆盖``impact:blind-spot` |
| TRG-H16 | Trapper 指标停止上报 | `nodata(/H/pacs.archive.delay,10m)=1` | TRG-H11 | `service:监控覆盖` |
| TRG-H17 | MWL 查询失败率超标 | `avg(/H/pacs.mwl.success_rate,5m)<99` | TRG-H01 | `service:集成``impact:single-tenant` |
| TRG-H18 | HL7 ACK 失败率超标 | `avg(/H/pacs.integration.hl7.ack_fail_rate,10m)>1` | — | `service:集成``sli:SLI-09` |
| TRG-H19 | 工作时段 HL7 消息中断 | `avg(/H/pacs.integration.hl7.in.rate,15m)=0 and dayofweek()<6 and time()>080000 and time()<180000` | TRG-H01 | `service:集成` |
| TRG-H20 | 存储剩余可用天数不足 14 天 | `timeleft(/H/storage.capacity.used,7d,{$CAP.TOTAL})<14d` | — | `service:存储``impact:capacity` |
| TRG-H21 | 磁盘剩余可用天数不足 14 天 | `timeleft(/H/vfs.fs.dependent.size[{#FSNAME},used],7d,{$FS.TOTAL})<14d` | — | `service:基础设施``impact:capacity` |
| TRG-H22 | 影像盘使用率超阈值 | `min(/H/vfs.fs.dependent.size[/data/dicom,pused],5m)>{$DISK.CRITICAL.PUSED}` | — | `service:存储` |
| TRG-H23 | Kafka 消费 Lag 持续增长 | `min(/H/kafka.consumer.lag[{#GROUP},{#TOPIC}],15m)>10000 and (last(...)-min(...,15m))>0` | TRG-D10 | `service:平台` |
| TRG-H24 | 数据库复制延迟严重 | `min(/H/pgsql.replication.lag.sec,5m)>300` | TRG-D08 | `service:平台` |
| TRG-H25 | K8s 副本不足 | `last(/H/kube.deployment.replicas.available[{#DEPLOY}])<last(/H/kube.deployment.replicas.desired[{#DEPLOY}])` | — | `service:平台` |
| TRG-H26 | Pod CrashLoopBackOff | `last(/H/kube.pod.crashloop[{#NS}])>0` | — | `service:平台` |
| TRG-H27 | Proxy 失联（可能医院断网） | `fuzzytime(/H/zabbix[proxy,{#PROXY},lastaccess],300)=0` | — | `service:监控自身``scope:edge` |
| TRG-H28 | 合成拨测连续失败 | `count(/H/pacs.synthetic.login.status,#2,"eq",0)=2` | TRG-D02 | `service:用户体验` |
| TRG-H29 | 系统时间偏差过大 | `abs(last(/H/system.localtime[utc])-last(/H/system.localtime[utc],#1))>60`（实际以 NTP 偏差项实现） | — | `service:基础设施``impact:data-quality` |
| TRG-H30 | 证书 7 天内过期 | `last(/H/cert.expiry.days)<7` | — | `service:平台``impact:availability` |
| TRG-H31 | 存储错误型接收失败 | `sum(/H/pacs.ingest.failed[storage_error],5m)>0` | TRG-D06 | `service:影像接收` |
| TRG-H32 | Study 完整性异常（缺图） | `last(/H/pacs.ingest.incomplete_study)>0` | — | `service:影像接收``impact:data-integrity` |

## B.4 P3（Average）级告警 —— 业务降级

| 编号 | 名称 | 表达式 |
| --- | --- | --- |
| TRG-A01 | 首图时间劣化 | `avg(/H/pacs.view.ttfi.p95,10m)>{$PACS.TTFI.WARN}` |
| TRG-A02 | 整套加载时间劣化 | `avg(/H/pacs.view.study_load.p95,10m)>15` |
| TRG-A03 | 归档延迟劣化 | `avg(/H/pacs.archive.delay.p95,10m)>{$PACS.ARCHIVE.DELAY.WARN}` |
| TRG-A04 | 影像流化失败率上升 | `avg(/H/pacs.view.stream.fail_rate,5m)>0.5` |
| TRG-A05 | 检查量异常下跌（同比基线） | `avg(/H/pacs.ingest.study.rate,1h)<0.4*baselinewma(/H/pacs.ingest.study.rate,1h:now/h,"d",7)` |
| TRG-A06 | 接收失败-超时增多 | `sum(/H/pacs.ingest.failed[timeout],5m)>5` |
| TRG-A07 | DICOM 关联拒绝持续发生 | `sum(/H/pacs.ingest.failed[assoc_reject],10m)>3` |
| TRG-A08 | C-FIND 查询失败 | `last(/H/pacs.dicom.cfind.status)<>0` |
| TRG-A09 | 影像设备长时间无推送 | `last(/H/pacs.modality.last_recv_age[{#AET}])>{$MODALITY.IDLE.WARN} and dayofweek()<6 and time()>080000 and time()<180000` |
| TRG-A10 | 设备推送失败率超标 | `avg(/H/pacs.modality.fail_rate[{#AET}],10m)>1` |
| TRG-A11 | 专线带宽持续高负载 | `min(/H/link.bandwidth.util,10m)>80` |
| TRG-A12 | 链路丢包严重 | `avg(/H/icmppingloss[{$CLOUD.EP}],5m)>5` |
| TRG-A13 | CPU 持续高负载 | `min(/H/system.cpu.util,10m)>90` |
| TRG-A14 | 内存严重不足 | `min(/H/vm.memory.utilization,10m)>92` |
| TRG-A15 | 磁盘空间告急 | `min(/H/vfs.fs.dependent.size[{#FSNAME},pused],5m)>90` |
| TRG-A16 | inode 不足 | `last(/H/vfs.fs.dependent.inode[{#FSNAME},pfree])<15` |
| TRG-A17 | JVM 堆持续高位 | `min(/H/jvm.heap.used_pct,10m)>90` |
| TRG-A18 | Full GC 频繁 | `sum(/H/jvm.gc.full.count,5m)>3` |
| TRG-A19 | DB 连接数接近上限 | `min(/H/pgsql.connections.pct,5m)>85` |
| TRG-A20 | DB 慢查询增多 | `sum(/H/pgsql.queries.slow.count,5m)>10` |
| TRG-A21 | Redis 内存高水位 | `min(/H/redis.memory.used_pct,10m)>85` |
| TRG-A22 | ES 集群 YELLOW 持续 | `min(/H/elasticsearch.cluster.health.status,10m)>=1` |
| TRG-A23 | Pod 频繁重启 | `(last(/H/kube.pod.restarts[{#POD}])-min(/H/kube.pod.restarts[{#POD}],5m))>3` |
| TRG-A24 | 不支持的监控项增多 | `last(/H/zabbix[items_unsupported])>20` |
| TRG-A25 | AI 任务成功率下降 | `avg(/H/pacs.integration.ai.success_rate,15m)<95` |
| TRG-A26 | 报告回写失败率上升 | `avg(/H/pacs.integration.report.success_rate,15m)<99` |
| TRG-A27 | 分层迁移积压 | `min(/H/pacs.storage.tier.backlog,30m)>{$TIER.BACKLOG.MAX}` |
| TRG-A28 | 存储 API 延迟劣化 | `avg(/H/s3.api.latency.p95,10m)>1` |
| TRG-A29 | 租户存储配额接近上限 | `last(/H/pacs.tenant.storage.used)>0.9*{$TENANT.QUOTA}` |
| TRG-A30 | 移动端调阅成功率下降 | `avg(/H/pacs.view.mobile.success_rate,15m)<99` |

## B.5 P4（Warning）级告警 —— 风险预警（不打扰，仅进群/工单）

| 编号 | 名称 | 表达式 |
| --- | --- | --- |
| TRG-W01 | 磁盘使用率 80% | `min(/H/vfs.fs.dependent.size[{#FSNAME},pused],10m)>80` |
| TRG-W02 | 存储剩余天数 < 30 天 | `timeleft(/H/storage.capacity.used,7d,{$CAP.TOTAL})<30d` |
| TRG-W03 | 链路丢包 > 1% | `avg(/H/icmppingloss[{$CLOUD.EP}],10m)>1` |
| TRG-W04 | 链路时延升高 | `avg(/H/icmppingsec[{$CLOUD.EP}],10m)>0.05` |
| TRG-W05 | 网卡错包增长 | `(sum(/H/net.if.in.errors[{#IFNAME}],10m))>0` |
| TRG-W06 | 缓存命中率下降 | `avg(/H/pacs.view.cache_hit,15m)<60` |
| TRG-W07 | 预取成功率下降 | `avg(/H/pacs.view.prefetch.success,30m)<95` |
| TRG-W08 | 应用错误日志突增 | `sum(/H/log.error.rate,10m)>3*trendavg(/H/log.error.rate,1h:now/h-1h)+5` |
| TRG-W09 | 单检查平均大小异常 | `abs(avg(/H/pacs.ingest.study.avgsize[{#MODALITY}],1h)-trendavg(/H/pacs.ingest.study.avgsize[{#MODALITY}],1h:now/h-7d))>0.5*trendavg(...)` |
| TRG-W10 | 并发阅片会话超基线 | `avg(/H/pacs.view.sessions.active,10m)>{$VIEW.SESSION.BASE}` |
| TRG-W11 | 证书 30 天内过期 | `last(/H/cert.expiry.days)<30` |
| TRG-W12 | 交换机 CPU 高 | `min(/H/system.cpu.util[snmp],10m)>85` |
| TRG-W13 | Zabbix 进程繁忙率高 | `avg(/H/zabbix[process,poller,avg,busy],10m)>75` |
| TRG-W14 | 登录失败次数异常 | `sum(/H/security.login.failed,5m)>20` |
| TRG-W15 | 主机意外重启 | `last(/H/system.uptime)<300` |

## B.6 P5（Information）级事件 —— 仅记录

| 编号 | 名称 | 表达式 |
| --- | --- | --- |
| TRG-I01 | 服务版本变更（发版） | `change(/H/pacs.service.version)<>0` |
| TRG-I02 | 新影像设备接入 | LLD 新对象事件（通过动作记录） |
| TRG-I03 | 新医院纳管 | 自动注册动作记录 |
| TRG-I04 | 配置变更 | Zabbix 审计日志（非触发器，报表呈现） |

---

## B.7 触发器依赖关系树

```mermaid
flowchart TB
    L[TRG-H01 院区链路中断] --> M[TRG-D09 主机不可达]
    M --> A1[TRG-H10 Agent 不可用]
    A1 --> A2[TRG-H11 进程消失]
    A2 --> A3[TRG-H12 健康检查失败]
    A3 --> A4[TRG-H13 接口错误率]
    A3 --> A5[TRG-H15 埋点中断]
    L --> B1[TRG-H02 接收成功率]
    L --> B2[TRG-H03 接收停滞]
    L --> B3[TRG-H04 队列超时]
    L --> B4[TRG-H17 MWL 失败]
    S[TRG-D06 存储不可写] --> S1[TRG-H31 存储型接收失败]
    S --> S2[TRG-H07 归档延迟]
    S --> S3[TRG-D02 调阅不可用]
    K[TRG-D10 Kafka 分区离线] --> K1[TRG-H23 消费 Lag]
```

> **依赖配置口诀**：**从"最靠近物理层的原因"指向"业务表现"**。配置后需通过 TC-02 断网演练验证：断掉一家医院专线，最终只应收到 1 条 TRG-H01 通知。

## B.8 动作（Action）配置清单

| 动作名称 | 条件 | 操作 | 升级 |
| --- | --- | --- | --- |
| ACT-01 P1 灾难告警 | Severity=Disaster 且 `env=prod` | 立即：值班群 @所有人 + 短信 + 电话；创建 ITSM 工单 | 5m→值班工程师电话；15m→主管；30m→经理 |
| ACT-02 P2 高级告警 | Severity=High 且 `env=prod` | 立即：值班群 + 短信；创建工单 | 10m→值班工程师；30m→主管 |
| ACT-03 P3 中级告警 | Severity=Average 且 `env=prod` | 值班群消息 | 60m→值班工程师 |
| ACT-04 P4 预警 | Severity=Warning | 企微群（不 @）+ 待办清单 | 无 |
| ACT-05 租户告警抄送 | 标签 `impact:single-tenant` 且租户订阅 | 抄送医院 IT 群（脱敏模板） | 无 |
| ACT-06 自愈动作 | 标签 `autoheal:true` 且命中白名单 | 执行远程脚本 → 结果回写事件 | 失败 2 次 → 转 ACT-02 |
| ACT-07 内部服务通知 | 标签 `owner:pacs-app-team` | 研发群 | 无 |
| ACT-08 恢复通知 | 事件恢复 | 原通知对象发送恢复消息（含持续时长） | — |
| ACT-09 未 ACK 提醒 | P1/P2 且 5 分钟未 ACK | 重复提醒（每 5 分钟，最多 6 次） | — |
| ACT-10 内部低级事件 | Severity=Information | 仅记录，不通知 | — |

## B.9 维护窗口策略

| 场景 | 配置 | 说明 |
| --- | --- | --- |
| 计划发布 | 发布流水线调用 `maintenance.create`，范围=相关主机组，类型="有数据采集" | 采集继续、告警抑制，SLA 计算排除 |
| 医院侧计划停机 | 交付人员提前录入，按租户主机组 | 避免误报，报表标注 |
| 设备保养 | 按设备 AE 标签维护 | 抑制该设备无推送告警 |
| 夜间批处理 | 周期性维护窗口（每日 01:00-03:00），仅抑制 P4 | 保留 P1/P2 |
| 紧急抑制 | 值班可对单触发器临时抑制 ≤ 2 小时，需填写原因并自动记录 | 防止滥用 |

## B.10 告警质量月度评审模板

| 项目 | 本月 | 上月 | 目标 | 措施 |
| --- | --- | --- | --- | --- |
| 告警总量 | | | 环比不增 | |
| P1/P2 数量 | | | — | |
| 误报数/率 | | | ≤5% | |
| 漏报数 | | | 0 | |
| 平均 ACK 时长 | | | ≤5min | |
| MTTR | | | ≤30min | |
| 告警收敛比 | | | ≤5:1 | |
| Top10 噪声触发器 | | | 治理 ≥3 条 | |
| 自愈成功次数 | | | — | |
| Runbook 覆盖率（P1/P2） | | | 100% | |
