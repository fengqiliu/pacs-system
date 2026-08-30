# 云 PACS 产品可视化监控系统技术方案（基于 Zabbix）

> 文档编号：PACS-OPS-MON-DS-001
> 版本：V1.0
> 编制日期：2026-08-30
> 密级：内部公开
> 适用产品：云 PACS（医学影像归档与通信系统 SaaS/混合云版本）

## 修订记录

| 版本 | 日期 | 修订人 | 修订说明 |
| --- | --- | --- | --- |
| V0.1 | 2026-08-12 | 运维架构组 | 初稿，完成架构与指标体系框架 |
| V0.9 | 2026-08-25 | 运维架构组 | 补充告警、可视化、合规章节，内部评审 |
| V1.0 | 2026-08-30 | 运维架构组 | 评审意见闭环，形成正式发布版 |

## 读者对象

| 角色 | 关注章节 |
| --- | --- |
| 产品经理 / 项目经理 | 1、2、9、14、15 |
| 运维架构师 / SRE | 全文 |
| 后端研发（PACS 应用） | 5、6.4、6.5、8、10.6 |
| 前端 / 可视化研发 | 9 |
| DBA / 基础设施 | 4、7、11 |
| 信息安全 / 合规 | 10、12.4 |
| 医院侧 IT（交付） | 9.3、11.6 |

## 附属文档

| 编号 | 名称 | 路径 |
| --- | --- | --- |
| 附录 A | 监控指标字典 | [`docs/appendix/A-监控指标字典.md`](appendix/A-监控指标字典.md) |
| 附录 B | 告警规则与触发器清单 | [`docs/appendix/B-告警规则与触发器清单.md`](appendix/B-告警规则与触发器清单.md) |
| 附录 C | 可视化大屏设计规格 | [`docs/appendix/C-可视化大屏设计规格.md`](appendix/C-可视化大屏设计规格.md) |
| 附录 D | 部署与性能调优参数 | [`docs/appendix/D-部署与性能调优参数.md`](appendix/D-部署与性能调优参数.md) |
| 附录 E | 实施计划与验收标准 | [`docs/appendix/E-实施计划与验收标准.md`](appendix/E-实施计划与验收标准.md) |
| 附录 F | 二期设计：RUM 与 AI 异常检测 | [`docs/appendix/F-二期RUM与AI异常检测设计.md`](appendix/F-二期RUM与AI异常检测设计.md) |
| 示例代码 | 拨测脚本 / 模板 / Webhook / 大屏 JSON | [`examples/`](../examples/) |

---

## 目录

1. [概述](#1-概述)
2. [需求分析](#2-需求分析)
3. [技术选型](#3-技术选型)
4. [总体架构设计](#4-总体架构设计)
5. [监控对象与指标体系](#5-监控对象与指标体系)
6. [数据采集方案](#6-数据采集方案)
7. [数据存储与生命周期管理](#7-数据存储与生命周期管理)
8. [告警与事件管理](#8-告警与事件管理)
9. [可视化设计](#9-可视化设计)
10. [多租户、权限与安全合规](#10-多租户权限与安全合规)
11. [部署实施方案](#11-部署实施方案)
12. [测试与验收](#12-测试与验收)
13. [运维与运营](#13-运维与运营)
14. [项目实施计划](#14-项目实施计划)
15. [风险管理](#15-风险管理)
16. [成本估算](#16-成本估算)
17. [参考资料](#17-参考资料)

---

# 1. 概述

## 1.1 编写目的

本文档面向云 PACS 产品，给出一套**以 Zabbix 为核心的、覆盖"基础设施 → 中间件 → 应用 → 影像业务 → 用户体验"全栈的可视化监控系统**技术方案，作为该功能模块的设计依据、开发依据与验收依据。文档同时定义了指标体系、采集实现、告警策略、可视化规范、多租户权限与医疗合规红线，可直接指导实施落地。

## 1.2 业务背景

云 PACS 与传统院内 PACS 的差异，决定了监控方案不能照搬通用 IT 监控：

| 维度 | 传统院内 PACS | 云 PACS | 对监控的影响 |
| --- | --- | --- | --- |
| 部署形态 | 单院区、单机房 | 中心云 + N 个医院边缘节点（混合云） | 需分布式采集、跨网络、断网续传 |
| 租户模型 | 单租户 | 多医院多租户 SaaS | 指标必须带租户维度，视图必须隔离 |
| 数据特征 | 单检查 20MB～2GB，海量小文件（Instance） | 同左，且需上行带宽传输至云端 | 需监控吞吐、积压、带宽、传输失败率 |
| 关键链路 | 院内 LAN | 专线 / VPN / Internet | 链路质量成为一等公民指标 |
| 服务对象 | 院内医生 | 院内医生 + 远程会诊 + 移动端 + 区域平台 | 需端到端体验监控 |
| 故障影响 | 影响一家医院 | 可能影响数十家医院 | 需要爆炸半径可视化与租户级 SLA |
| 数据合规 | 院内闭环 | 数据出院区，受等保三级/个人信息保护法约束 | 监控链路严禁携带 PHI |

典型业务链路（也是监控的主链路）：

```mermaid
flowchart LR
    A[影像设备 Modality<br/>CT/MR/DR/US] -->|DICOM C-STORE| B[院内 DICOM 网关<br/>Edge Gateway]
    B -->|去标识/压缩/断点续传| C[云端接入网关<br/>DICOM / STOW-RS]
    C --> D[存储服务<br/>对象存储 + 元数据库]
    D --> E[归档与分层<br/>热/温/冷]
    D --> F[影像调阅服务<br/>WADO-RS / 影像流化]
    F --> G[Web 阅片器 / 移动端]
    H[HIS/RIS] <-->|HL7 v2 / MWL| B
    D --> I[AI 辅助诊断 / 后处理]
    style C fill:#e3f2fd
    style D fill:#e3f2fd
    style F fill:#e3f2fd
```

## 1.3 现状与痛点

| 编号 | 痛点 | 具体表现 | 业务代价 |
| --- | --- | --- | --- |
| P1 | 故障被动发现 | 90% 的故障由医院电话投诉触发，而非监控告警 | MTTD 长达 30~120 分钟 |
| P2 | 缺少业务视角 | 只有 CPU/内存/磁盘，"影像传不上来""片子打不开"无指标 | 资源全绿但业务已挂 |
| P3 | 定位靠人肉 | 一次调阅慢需登录 6~8 台机器逐一排查 | MTTR > 2 小时 |
| P4 | 多租户不可见 | 无法回答"哪家医院受影响""这家医院用了多少存储" | 无法支撑 SLA 承诺与运营计费核对 |
| P5 | 告警噪声大 | 单日告警 2000+ 条，重复与抖动占 70%，值班麻木 | 真实告警被淹没 |
| P6 | 无容量预测 | 存储写满前无预警，突发扩容 | 影像写入中断，属重大事故 |
| P7 | 无对外视图 | 医院方要求提供可视化运行报表，只能手工出 Excel | 交付与续约受影响 |

## 1.4 建设目标

**总目标**：构建"一屏看全局、下钻定根因、告警可闭环、SLA 可交付"的云 PACS 可视化监控平台。

| 目标编号 | 目标 | 当前基线 | 目标值（上线 6 个月内） | 度量方式 |
| --- | --- | --- | --- | --- |
| G1 | 监控覆盖率 | ~45%（仅基础设施） | 核心资产 100%、核心业务链路 100% | CMDB 资产数 vs Zabbix 纳管数 |
| G2 | 故障发现时间 MTTD | 30~120 min | P1/P2 故障 ≤ 2 min | 事件系统首告警时间 - 故障实际发生时间 |
| G3 | 故障定位时间 MTTI | > 60 min | ≤ 10 min | 从告警到定位根因组件 |
| G4 | 平均恢复时间 MTTR | > 120 min | ≤ 30 min | 工单闭环统计 |
| G5 | 告警准确率 | ~40% | ≥ 95%（误报率 ≤ 5%） | 月度告警复盘 |
| G6 | 告警收敛率 | 无 | 单次故障告警条数 ≤ 5 条 | 事件关联统计 |
| G7 | 主动发现比例 | 10% | ≥ 90%（监控先于用户投诉） | 告警时间 vs 工单创建时间 |
| G8 | SLA 报表 | 手工 | 每租户自动出具月度 SLA 报表 | Zabbix Services/SLA 报表 |
| G9 | 容量预警 | 无 | 存储/带宽在耗尽前 ≥ 14 天预警 | `timeleft()` 预测触发器 |

## 1.5 设计原则

| 原则 | 说明 | 落地要求 |
| --- | --- | --- |
| 业务优先 | 先定义"业务坏了没"，再定义"资源坏了没" | 顶层指标必须是 SLI，而非 CPU |
| 分层解耦 | 采集、存储、告警、展示各层可独立演进 | Zabbix 只做指标与事件；日志走 ELK，链路走 APM |
| 模板化 | 拒绝逐主机手工配置 | 一切监控项通过模板 + LLD 下发 |
| 自动化 | 资产纳管、模板挂载、租户标签自动完成 | CMDB → Zabbix API 自动同步 |
| 低侵入 | 不影响生产业务性能 | 采集开销 ≤ 单机 3% CPU；DB 查询走只读副本 |
| 可下钻 | 每个红点都能三次点击定位到根因 | 大屏 → 专题 → 主机 → 监控项，链路预定义 |
| 安全合规 | 监控数据绝不承载患者隐私 | PHI 禁采清单 + 采集侧脱敏 + 审计 |
| 开箱可视 | 交付即有大屏，不需二次开发 | 随产品发布内置模板与 Dashboard |

## 1.6 术语与缩略语

| 缩略语 | 全称 | 说明 |
| --- | --- | --- |
| PACS | Picture Archiving and Communication System | 医学影像归档与通信系统 |
| RIS / HIS | Radiology / Hospital Information System | 放射科 / 医院信息系统 |
| DICOM | Digital Imaging and Communications in Medicine | 医学数字影像与通信标准 |
| AE Title | Application Entity Title | DICOM 应用实体标识 |
| C-ECHO / C-FIND / C-MOVE / C-STORE | DICOM DIMSE 服务 | 分别为连通性验证、查询、移动、存储 |
| MWL | Modality Worklist | 设备工作列表 |
| WADO-RS / QIDO-RS / STOW-RS | DICOMweb 服务 | 影像检索 / 查询 / 上传的 RESTful 接口 |
| Study / Series / Instance | 检查 / 序列 / 图像实例 | DICOM 三级数据模型 |
| Modality | 影像设备类型 | CT、MR、DR、US、MG、XA 等 |
| TTFI | Time To First Image | 首图打开时间，阅片体验核心指标 |
| PHI | Protected Health Information | 受保护的健康信息（患者隐私） |
| NVPS | New Values Per Second | Zabbix 每秒新值处理量，核心容量指标 |
| LLD | Low-Level Discovery | Zabbix 低级别自动发现 |
| SLI / SLO / SLA | Service Level Indicator / Objective / Agreement | 服务水平指标 / 目标 / 协议 |
| MTTD / MTTI / MTTR | Mean Time To Detect / Identify / Repair | 平均发现 / 定位 / 恢复时间 |
| ADR | Architecture Decision Record | 架构决策记录 |

---

# 2. 需求分析

## 2.1 干系人与使用场景

| 角色 | 核心诉求 | 典型场景 | 对应视图 |
| --- | --- | --- | --- |
| NOC 值班员 | 一眼看出"现在有没有事、影响谁" | 7×24 值班大屏轮播 | D1 全局运营总览 |
| SRE / 运维工程师 | 快速定位根因 | 收到告警后下钻排查 | D3~D7 专题与明细 |
| PACS 研发 | 观察自身服务健康与发版影响 | 灰度发布后观察错误率与延迟 | D6 应用与中间件健康 |
| 交付 / 实施 | 医院侧链路与设备是否正常 | 新医院上线联调 | D5 租户视图、D8 设备状态 |
| 医院 IT | 本院运行状况与 SLA | 每月查看运行报表 | 租户受限视图 + SLA 报表 |
| 产品 / 运营 | 容量、用量、增长趋势 | 季度容量与成本复盘 | D4 存储容量与预测 |
| 管理层 | 全局健康度与 SLA 达成 | 月度经营会 | D1 顶部 SLA 卡片 + 报表 |
| 安全 / 合规 | 监控自身是否合规、有无越权访问 | 等保测评、审计 | 审计日志与权限矩阵 |

## 2.2 功能需求清单

> 优先级：M=必须（首版交付）、S=应该（二期）、C=可选。

| 编号 | 功能需求 | 说明 | 优先级 |
| --- | --- | --- | --- |
| FR-01 | 主机与云资源监控 | 物理机/虚机/容器 CPU、内存、磁盘、网络、进程 | M |
| FR-02 | 网络设备与链路监控 | SNMP 采集交换机/防火墙；专线/VPN 丢包时延抖动 | M |
| FR-03 | 存储监控 | 对象存储、Ceph、NAS/SAN 容量、IOPS、延迟、降级/重建 | M |
| FR-04 | 数据库监控 | PostgreSQL/MySQL 连接、慢查询、复制延迟、锁、缓存命中 | M |
| FR-05 | 中间件监控 | Nginx、Kafka/RabbitMQ、Redis、Elasticsearch、MinIO | M |
| FR-06 | JVM / 应用运行时监控 | JMX 堆内存、GC、线程池、连接池 | M |
| FR-07 | Kubernetes 监控 | 节点、Pod、Deployment 副本、重启、事件 | M |
| FR-08 | PACS 微服务健康监控 | 接口成功率、时延分位、队列积压、线程池饱和度 | M |
| FR-09 | DICOM 服务可用性拨测 | C-ECHO / C-FIND / C-STORE / WADO-RS 主动拨测 | M |
| FR-10 | 影像接收链路监控 | 接收量、失败率、重传率、Study 完整性、接收积压 | M |
| FR-11 | 归档与上云延迟监控 | 检查完成→归档完成、边缘→云端时延分位 | M |
| FR-12 | 影像调阅体验监控 | TTFI、整套加载时长、缓存命中率、流化失败率 | M |
| FR-13 | 端到端 Web 拨测 | 模拟登录 → 查询 → 打开影像的合成监控 | S |
| FR-14 | 接口集成监控 | HL7 消息量/ACK 失败、MWL 查询成功率、AI 回写成功率 | M |
| FR-15 | 影像设备（Modality）状态监控 | 设备在线、推送异常、长时间无数据 | M |
| FR-16 | 多租户资源与用量视图 | 每医院存储、带宽、检查量、SLA | M |
| FR-17 | 容量趋势预测 | 存储/带宽剩余可用天数预测 | M |
| FR-18 | 统一告警与分级 | 严重度、去重、抑制、依赖、维护窗口 | M |
| FR-19 | 多渠道通知与升级 | 企业微信/钉钉/飞书/短信/电话/邮件 + 三级升级 | M |
| FR-20 | 告警自愈 | 白名单场景自动执行修复动作并回写事件 | S |
| FR-21 | 可视化大屏 | ≥ 8 个主题大屏，支持轮播、TV 模式、下钻 | M |
| FR-22 | 业务拓扑图 | 链路拓扑与故障染色，自动生成 | S |
| FR-23 | 地理分布视图 | 医院地图分布与健康状态 | S |
| FR-24 | SLA 服务树与报表 | 按租户/服务计算 SLI/SLA，导出月报 | M |
| FR-25 | 自研门户集成 | 通过 API/嵌入方式集成到运维门户 | S |
| FR-26 | 权限与租户隔离 | 角色化权限，医院只能看本院数据 | M |
| FR-27 | 自动发现与自动纳管 | 主机自动注册、磁盘/网卡/容器/AE 自动发现 | M |
| FR-28 | 配置即代码 | 模板 YAML 版本化，CI 同步到生产 | S |
| FR-29 | 监控自监控 | Zabbix 自身队列、缓存、Proxy 延迟可视化 | M |
| FR-30 | 移动端告警与查看 | 手机接收告警并查看关键指标 | S |
| FR-31 | 历史数据分析导出 | 支持导出 CSV / 数据仓库对接做运营分析 | C |
| FR-32 | 巡检报告自动生成 | 每日/每周自动生成巡检报告并推送 | S |

## 2.3 非功能需求

| 类别 | 编号 | 需求 | 指标 |
| --- | --- | --- | --- |
| 性能 | NFR-01 | 采集处理能力 | 支撑 ≥ 5,000 主机、≥ 400,000 监控项、峰值 ≥ 8,000 NVPS |
| 性能 | NFR-02 | 告警时效 | 从指标异常到通知送达 ≤ 60 s（1 分钟粒度指标） |
| 性能 | NFR-03 | 大屏响应 | 首屏加载 ≤ 3 s，面板刷新 ≤ 2 s |
| 性能 | NFR-04 | 采集开销 | Agent 单机 CPU ≤ 3%、内存 ≤ 200 MB |
| 可用性 | NFR-05 | 监控平台可用性 | ≥ 99.9%，Server/Proxy/DB 均无单点 |
| 可用性 | NFR-06 | 断网续传 | 医院侧断网 ≥ 4 h 数据不丢，恢复后自动回传 |
| 可扩展 | NFR-07 | 水平扩展 | 新增医院 ≤ 30 min 完成纳管（模板 + 自动注册） |
| 可扩展 | NFR-08 | 指标扩展 | 新增业务指标不需改动平台代码，仅配置模板 |
| 数据 | NFR-09 | 数据保留 | 明细 ≥ 30 天，趋势 ≥ 13 个月 |
| 安全 | NFR-10 | 传输加密 | Agent/Proxy/Server 间全链路 TLS（PSK 或证书） |
| 安全 | NFR-11 | 合规 | 监控数据不含任何 PHI；满足等保 2.0 三级要求 |
| 安全 | NFR-12 | 审计 | 所有配置变更、告警确认、远程命令留痕 ≥ 180 天 |
| 易用 | NFR-13 | 可视化易用 | 值班员无需培训即可判断故障影响面 |
| 兼容 | NFR-14 | 操作系统 | 支持 CentOS 7+/Kylin/UOS/Ubuntu 20.04+/Windows Server 2016+ |

## 2.4 监控范围边界

| 范围 | 纳入本方案 | 不纳入（由其他系统承担） |
| --- | --- | --- |
| 指标监控 | ✅ Zabbix 全量指标采集与告警 | — |
| 事件与告警 | ✅ Zabbix 统一告警中枢 | — |
| 可视化 | ✅ Zabbix Dashboard + Grafana 大屏 | — |
| 日志 | 仅关键字/错误计数（`log[]`/`logrt[]`） | 全文检索、日志分析 → ELK / Loki |
| 分布式链路 | 仅接口级时延与错误率 | Span 级链路追踪 → SkyWalking / OpenTelemetry |
| 业务数据分析 | 仅运行指标 | 影像业务经营分析 → 数据仓库 / BI |
| 安全检测 | 仅可用性与暴力破解计数 | 入侵检测、漏扫 → HIDS / 态势感知 |
| 拨测覆盖 | 内部合成拨测 | 公网多地拨测 → 第三方拨测服务（可选对接） |
| 真实用户体验（RUM） | 一期不做，仅合成拨测 | **二期建设**，设计见[附录 F](appendix/F-二期RUM与AI异常检测设计.md)第一部分 |
| 异常检测 | 静态阈值 + `baselinewma` 同比基线 | **二期建设**，设计见[附录 F](appendix/F-二期RUM与AI异常检测设计.md)第二部分 |
| 用户行为分析 | 不做 | 前端行为分析/用户画像 → 产品分析平台；**监控系统永不采集** |

> **一期与二期的分界**：一期交付确定性闭环（指标 → 告警 → 大屏）。二期补两个结构性缺口 ——
> RUM 解决"看不见真实用户"，AI 异常检测解决"阈值管不住周期与个性"。
> 二期的两条铁律：RUM 默认全禁 + 显式白名单（PHI 风险最高的模块）；AI 只产出异常分数、
> 不直接发告警（保留一期全部抑制与升级机制，可一键回退）。

## 2.5 SLI / SLO 定义

SLI/SLO 是可视化与告警的顶层锚点，所有大屏第一屏必须呈现下表：

| SLI 编号 | 服务能力 | SLI 定义（计算口径） | SLO | 告警阈值 |
| --- | --- | --- | --- | --- |
| SLI-01 | 影像接收可用性 | 成功接收 Instance 数 / 总接收请求数（5 min 滑窗） | ≥ 99.9% | < 99.5% 持续 5 min → 严重 |
| SLI-02 | 影像接收时效 | 设备发送完成 → 云端落盘 P95 | ≤ 60 s | P95 > 120 s → 警告 |
| SLI-03 | 归档完成率 | 24 h 内完成归档的 Study 占比 | ≥ 99.95% | < 99.9% → 严重 |
| SLI-04 | 调阅可用性 | WADO-RS 2xx 请求数 / 总请求数 | ≥ 99.95% | < 99.9% 持续 3 min → 灾难 |
| SLI-05 | 首图打开时间 | 阅片器 TTFI P95（按租户） | ≤ 2.0 s | P95 > 3 s 持续 10 min → 警告 |
| SLI-06 | 整套加载时间 | 单 Study 全部序列可用 P95 | ≤ 8 s | P95 > 15 s → 警告 |
| SLI-07 | DICOM 服务可用性 | C-ECHO 拨测成功率（1 min 粒度） | ≥ 99.99% | 连续 2 次失败 → 灾难 |
| SLI-08 | 查询可用性 | C-FIND / QIDO-RS 成功率与 P95 时延 | ≥ 99.9% / ≤ 1.5 s | 成功率 < 99% → 严重 |
| SLI-09 | HL7 接口可用性 | ACK 成功消息数 / 总消息数 | ≥ 99.9% | < 99% 持续 10 min → 严重 |
| SLI-10 | 平台整体可用性 | 加权：SLI-01×0.3 + SLI-04×0.4 + SLI-07×0.3 | ≥ 99.9% | 月度低于 SLO → 复盘 |

> **口径统一原则**：SLI 的分子分母必须来自应用侧同一埋点，禁止用"主机存活"近似"服务可用"。所有 SLI 在 Zabbix 中以计算型监控项（`calculated`）实现，并挂载到 Services 服务树用于 SLA 报表。

---

# 3. 技术选型

## 3.1 监控平台选型对比

| 维度 | Zabbix 7.0 LTS | Prometheus + 生态 | Nagios/Icinga | 商业 APM（Dynatrace 等） |
| --- | --- | --- | --- | --- |
| 采集协议广度 | ★★★★★ Agent/SNMP/IPMI/JMX/ODBC/HTTP/Script/Browser | ★★☆ 以 Exporter + HTTP 拉取为主 | ★★★ 插件生态 | ★★★ 探针为主 |
| 传统设备（交换机/存储/UPS） | 原生 SNMP/IPMI，模板丰富 | 需额外 snmp_exporter，运维复杂 | 支持 | 弱 |
| 分布式边缘采集 | ★★★★★ Proxy（7.0 支持 Proxy Group 负载均衡与自动故障转移）+ 断网缓存 | 需 Agent/联邦/Remote Write 自行设计 | 弱 | 需部署私有节点 |
| 多租户与权限 | 原生用户组/角色/主机组权限 | 需借助 Grafana + Cortex/Mimir 租户改造 | 弱 | 强但昂贵 |
| 告警能力 | 内置触发器、依赖、升级、维护窗口、事件关联 | Alertmanager（能力较简，无原生依赖抑制树） | 中 | 强 |
| 拓扑与地图 | 原生 Map / Geomap | 无 | 无 | 强 |
| SLA 报表 | 原生 Services + SLA | 需自建 | 无 | 强 |
| 可视化 | 原生 Dashboard，且可对接 Grafana | Grafana | 弱 | 强 |
| 成本 | 开源免费（可选官方支持） | 开源免费 | 开源 | License 昂贵 |
| 团队技能匹配 | 现有团队已有 Zabbix 运维经验 | 需新建技能栈 | — | — |

**结论**：云 PACS 的监控对象横跨"医院内网传统设备 + 云上容器化微服务 + DICOM 专有协议"，且必须具备多租户视图与边缘断网续传能力。**Zabbix 作为统一采集与告警中枢**最匹配；Prometheus 生态不淘汰，作为容器与自研应用指标的**上游数据源**，由 Zabbix 通过 HTTP Agent + Prometheus 预处理统一纳管；**Grafana 作为高级可视化前端**与 Zabbix 原生 Dashboard 并存。

## 3.2 版本与组件选型

| 组件 | 选型 | 版本 | 选型理由 |
| --- | --- | --- | --- |
| 监控服务端 | Zabbix Server | 7.0 LTS | LTS 长期支持（≥ 5 年），具备原生 HA、Proxy Group、Browser 监控项 |
| 前端 | Zabbix Frontend（Nginx + PHP-FPM 8.2） | 7.0 LTS | 与 Server 版本严格对齐 |
| 分布式代理 | Zabbix Proxy（Proxy Group 模式） | 7.0 LTS | 医院侧数据汇聚、断网缓存、降低跨网连接数 |
| 主机代理 | Zabbix Agent 2 | 7.0 | Go 实现，插件化（PostgreSQL/Redis/Docker/Ceph 等内置插件），支持单连接多指标 |
| 数据库 | PostgreSQL + TimescaleDB | PG 16 + TSDB 2.x | 超表分区 + 原生压缩，历史数据成本降低 5~10 倍，Housekeeping 转为 drop chunk |
| 高级可视化 | Grafana + Zabbix 插件（`alexanderzobnin-zabbix-app`） | Grafana 11.x | 大屏表达力强、变量与下钻灵活、可混合多数据源 |
| 指标中转（可选） | Prometheus / Exporter | 现有 | 容器与自研应用已有 Exporter，避免重复埋点 |
| 通知网关 | 企业微信 / 钉钉 / 飞书 / 短信网关 | — | Zabbix Webhook（JavaScript Media Type）对接 |
| 配置管理 | Ansible + Git | — | 部署与模板 GitOps |

> **版本策略**：以最新 **LTS** 版本为基线（本方案以 7.0 LTS 编写）。实施前须复核官方当前 LTS 版本与生命周期表，若已有更高 LTS（如 8.0 LTS）则以更高 LTS 为准，本方案的架构、指标、告警、可视化设计与版本无强绑定；仅"7.0 新特性利用"一节需按实际版本核对特性可用性。

## 3.3 关键版本特性利用

| 特性 | 版本 | 在本方案中的用途 |
| --- | --- | --- |
| Server 原生 HA 集群 | 6.0+ | 双活 Server 节点，故障自动接管，免第三方 HA |
| Proxy Group（负载均衡 + 自动故障转移） | 7.0 | 云端 Proxy 池承载中小医院，主机自动在健康 Proxy 间再平衡 |
| Browser 监控项（WebDriver） | 7.0 | 端到端合成拨测：登录 → 检索 → 打开影像，采集性能与截图 |
| Script 监控项（服务端 JS） | 6.0+ | 免部署脚本即可调用 REST API（如对象存储用量、AI 平台状态） |
| SNMP walk 监控项 + walk to JSON 预处理 | 7.0 | 交换机端口批量采集，请求数下降一个数量级 |
| 灵活超时（全局/Proxy/监控项） | 7.0 | DICOM 拨测等慢检查单独设置 30 s 超时，不拖垮其他采集 |
| 事件 Cause / Symptom 归并 | 6.4+ | 一次故障只呈现一个根因事件，症状折叠 |
| Honeycomb / Gauge / Pie / Top hosts / Item value 组件 | 6.4~7.0 | 大屏关键组件：蜂窝图展示上百家医院健康度 |
| Widget 间通信（Dashboard 广播） | 7.0 | 点击某医院 → 整屏联动过滤，实现下钻 |
| Services + SLA 报表 | 6.0+ | 租户级 SLA 自动计算与导出 |
| API Token（Bearer 认证） | 5.4+ / 6.4+ | 自研门户、CI 同步、CMDB 对接的无状态鉴权 |

## 3.4 与既有可观测生态的边界

```mermaid
flowchart TB
    subgraph 采集源
        A1[主机/网络/存储设备]
        A2[中间件与数据库]
        A3[PACS 微服务埋点]
        A4[DICOM 协议拨测]
        A5[Prometheus Exporter]
    end
    subgraph 指标与告警中枢
        Z[Zabbix Server<br/>采集 · 计算 · 触发 · 事件]
    end
    subgraph 其他可观测系统
        L[ELK / Loki<br/>日志检索]
        T[SkyWalking<br/>链路追踪]
        C[CMDB<br/>资产主数据]
    end
    subgraph 展示与闭环
        G[Grafana 大屏]
        ZD[Zabbix Dashboard/Map/SLA]
        P[自研运维门户]
        N[企业微信/钉钉/短信/电话]
        I[ITSM 工单]
    end
    A1 & A2 & A3 & A4 & A5 --> Z
    C -->|资产同步 API| Z
    Z --> G & ZD & P & N & I
    Z -.告警携带日志/链路跳转链接.-> L & T
    L -.关键错误计数回写.-> Z
```

**分工原则**：**Zabbix 是"是否有问题"和"影响谁"的唯一权威**，ELK 回答"报了什么错"，SkyWalking 回答"慢在哪一跳"，三者通过统一的 `trace_id / host / tenant` 标签与告警中的跳转链接串联。

## 3.5 选型风险与规避

| 风险 | 影响 | 规避措施 |
| --- | --- | --- |
| Zabbix 单库写入瓶颈 | NVPS 增长后写入延迟 | TimescaleDB 超表 + 压缩；HistoryCache/预处理线程调优；必要时上 PG 读写分离与更高规格实例 |
| 医院侧网络不稳定 | 数据丢失、告警误报 | Proxy 主动模式 + 本地缓存 ≥ 24 h；`nodata()` 告警前置依赖链路可达性 |
| DICOM 拨测影响生产 | 干扰临床 | 使用专用测试 AE 与专用测试 Study；限速；避开高峰；可配置开关 |
| 模板膨胀不可维护 | 配置漂移 | 模板 GitOps + 命名规范 + 变更评审 |
| Grafana 与 Zabbix 双套大屏割裂 | 使用混乱 | 明确分工：Zabbix 管告警/拓扑/SLA，Grafana 管运营大屏；统一入口在门户 |

---

# 4. 总体架构设计

## 4.1 逻辑架构

```mermaid
flowchart TB
    subgraph L6[展示层]
        V1[Zabbix Dashboard / Map / SLA 报表]
        V2[Grafana 主题大屏 · NOC 值班墙]
        V3[自研运维门户 / 移动端]
        V4[租户自助视图]
    end
    subgraph L5[服务与集成层]
        S1[Zabbix API / BFF 聚合服务]
        S2[通知网关：企微 钉钉 飞书 短信 电话]
        S3[ITSM 工单 / 值班排班]
        S4[CMDB 同步 · GitOps 配置流水线]
    end
    subgraph L4[计算与告警层]
        C1[预处理引擎 JSONPath/JS/Prometheus]
        C2[触发器与基线计算]
        C3[事件关联 · 依赖抑制 · 维护窗口]
        C4[动作 · 升级 · 自愈]
        C5[Services 服务树 · SLA 计算]
    end
    subgraph L3[存储层]
        D1[(PostgreSQL 16 + TimescaleDB<br/>history / trends / 配置)]
        D2[(配置备份 · 长周期归档)]
    end
    subgraph L2[接入与传输层]
        P1[Zabbix Server HA 集群]
        P2[Proxy Group A：云端资源]
        P3[Proxy Group B：医院侧边缘]
    end
    subgraph L1[采集层]
        E1[Agent2]
        E2[SNMP / IPMI]
        E3[JMX / ODBC]
        E4[HTTP Agent / Script]
        E5[DICOM 拨测器]
        E6[Browser 合成拨测]
        E7[zabbix_sender 埋点上报]
    end
    L1 --> L2 --> L3
    L2 --> L4 --> L5 --> L6
    L3 --> L4
    L3 --> L6
```

## 4.2 物理部署架构

```mermaid
flowchart LR
    subgraph HOSP[医院侧 N 个院区]
        M1[影像设备 Modality]
        GW[院内 DICOM 网关]
        SW[交换机/防火墙]
        PX1[Zabbix Proxy<br/>院内 · 主动模式]
        M1 & GW & SW --> PX1
    end
    subgraph CLOUD[云端中心机房]
        subgraph MON[监控区]
            ZS1[Zabbix Server 主]
            ZS2[Zabbix Server 备]
            PG[(PG16 + TimescaleDB<br/>Patroni 主备)]
            FE[Frontend x2 + SLB]
            GF[Grafana x2]
            PXG[Proxy Group 云端池<br/>Proxy-C1 / C2 / C3]
        end
        subgraph BIZ[业务区]
            K8S[K8s 集群：PACS 微服务]
            OBJ[对象存储 / Ceph]
            DB[(业务库只读副本)]
            MQ[Kafka / Redis]
        end
    end
    PX1 -->|TLS 10051 主动| ZS1
    K8S & OBJ & DB & MQ --> PXG --> ZS1
    ZS1 <--> ZS2
    ZS1 --> PG
    FE --> PG
    GF -->|Zabbix API| FE
    ZS1 --> NOTIFY[通知网关/ITSM]
```

**关键部署决策**：

1. **医院侧必装 Proxy**：一家医院一个 Proxy（或双 Proxy 组成 Proxy Group），采集院内网关、设备、链路，**主动模式**外连云端，医院防火墙只需放行"出向 10051"，无需开放入向端口。
2. **云端 Proxy Group**：云内资源不直连 Server，统一由 Proxy 池采集，隔离故障域并便于水平扩容；Proxy Group 内节点故障时主机自动重分配。
3. **Server HA**：两节点 Active/Standby，共享数据库，通过数据库心跳选主，故障切换 ≤ 60 s。
4. **前端与 Grafana 无状态多实例**，SLB 前置。
5. **数据库是唯一有状态核心**，采用 Patroni + 流复制 + 定期基础备份。

## 4.3 数据流

```mermaid
sequenceDiagram
    participant SRC as 被监控对象
    participant PX as Zabbix Proxy
    participant SRV as Zabbix Server
    participant PP as 预处理管理器
    participant DB as TimescaleDB
    participant TR as 触发器引擎
    participant AC as 动作/升级
    participant UI as 大屏/通知

    SRC->>PX: 1. 采集（Agent/SNMP/HTTP/Script/Sender）
    PX->>PX: 2. 本地预处理（JSONPath/JS/限流）
    PX->>SRV: 3. 主动上报（TLS 压缩批量）
    SRV->>PP: 4. 服务端预处理与依赖项派生
    PP->>DB: 5. 写入 history（异步批量）
    PP->>TR: 6. 更新值缓存并触发表达式计算
    TR-->>SRV: 7. 生成 PROBLEM 事件（含 tag）
    SRV->>SRV: 8. 依赖抑制 / 维护窗口 / cause-symptom 归并
    SRV->>AC: 9. 匹配动作 → 分级通知与升级
    AC->>UI: 10. 企微/短信/电话 + 大屏红点
    DB-->>UI: 11. 大屏查询 history/trends（Grafana / Dashboard）
    SRV->>DB: 12. 每小时聚合 trends（min/avg/max/count）
```

## 4.4 高可用设计

| 层级 | 方案 | 故障切换时间 | 数据影响 |
| --- | --- | --- | --- |
| Zabbix Server | 原生 HA（`HANodeName` + `NodeAddress`），Active/Standby | ≤ 60 s（心跳 `FailoverDelay` 可设 10~15 s） | 切换期间采集暂停，Proxy 侧缓存，无丢失 |
| Zabbix Proxy（云端） | Proxy Group 自动负载均衡与故障转移 | ≤ 1 min（`FailoverDelay`） | 主机自动迁移到健康 Proxy |
| Zabbix Proxy（医院侧） | 单点为主；三甲/核心医院双 Proxy 组 Proxy Group | ≤ 1 min | 单点故障期间由本地缓存 + 恢复后补传 |
| 数据库 | Patroni + PostgreSQL 流复制（同步备 1 + 异步备 1） | ≤ 30 s | RPO ≈ 0（同步复制） |
| 前端 / Grafana | 多实例 + SLB 健康检查 | 秒级 | 无状态 |
| 通知通道 | 主通道企微 + 备用短信/电话，失败自动降级 | 立即 | 通道级重试 3 次 |

**HA 关键校验点**：Server 切换后 Proxy 需能连到新的 Active 节点 —— 通过 `NodeAddress` 与 Proxy 端配置多个 Server 地址（`Server=zbx-node1,zbx-node2`）实现；Grafana 数据源指向 SLB VIP 而非单节点。

## 4.5 容灾与备份

| 对象 | 方式 | 频率 | RPO | RTO | 保留 |
| --- | --- | --- | --- | --- | --- |
| 数据库全量 | `pg_basebackup` + WAL 归档 | 全量每日 1 次，WAL 连续 | ≤ 5 min | ≤ 2 h | 全量 14 天，WAL 7 天 |
| 配置数据（模板/主机/动作） | Zabbix API 导出 YAML → Git | 每日 + 每次变更 | ≤ 24 h | ≤ 30 min | 永久（Git 历史） |
| Grafana Dashboard | HTTP API 导出 JSON → Git | 每日 | ≤ 24 h | ≤ 15 min | 永久 |
| 服务器配置文件 | Ansible 仓库 | 变更即提交 | 0 | ≤ 30 min | 永久 |
| 异地容灾（可选） | 备用区域冷备 Server + 每日 DB 同步 | 每日 | ≤ 24 h | ≤ 4 h | 7 天 |

## 4.6 架构决策记录（ADR）

| 编号 | 决策 | 备选方案 | 决策理由 |
| --- | --- | --- | --- |
| ADR-01 | Agent 采用**主动模式**（Active checks） | 被动模式 | 医院侧无需入向放行；Server 连接数从 N 降到 Proxy 级；网络策略简单 |
| ADR-02 | Proxy 采用**主动模式** | 被动模式 | 同上；且断网时本地缓存自动续传 |
| ADR-03 | 历史库使用 **TimescaleDB** | 原生 PG 分区 / MySQL | 压缩比 5~10×，`drop_chunks` 替代 Housekeeping 删除，避免大表 DELETE 抖动 |
| ADR-04 | 业务指标**推拉结合** | 纯拉取 | 周期性状态类指标用 HTTP 拉取；事件型（归档完成延迟）用 `zabbix_sender` 推送，避免采样丢失 |
| ADR-05 | Prometheus 指标经 **HTTP Agent + `prometheus_pattern`** 纳管 | 双套监控并存 | 复用已有埋点，统一告警与视图，避免两套告警源 |
| ADR-06 | 大屏 **Grafana 为主 + Zabbix 原生为辅** | 全自研前端 | 交付快、可维护；自研仅做门户嵌入与聚合 |
| ADR-07 | DICOM 拨测使用**外部脚本 + Trapper 双路** | 仅 Agent 插件 | 脚本迭代快、无需重装 Agent；Agent 侧仅做轻量 TCP/端口探测 |
| ADR-08 | 监控数据**零 PHI** | 采集检查号便于定位 | 合规红线；改用哈希 ID + 数量聚合满足定位需求 |
| ADR-09 | 一家医院一个 **Proxy** + 主机组 | 全部直连 Server | 故障域隔离、带宽收敛、租户边界与权限天然对齐 |
| ADR-10 | 指标以 **Tag** 而非主机命名承载租户维度 | 依赖主机名解析 | Tag 可用于告警路由、SLA 聚合、Grafana 变量，扩展性强 |
| ADR-11（二期） | RUM **明细进 ClickHouse、聚合进 Zabbix** | 全部进 Zabbix / 全部留在 ClickHouse 并自建告警 | 前者会让监控项数量组合爆炸，后者会形成第二套告警源；折中后既控制了基数，又让体验告警继承一期闭环。详见附录 F ADR-11 |
| ADR-12（二期） | AI **只产出异常分数**，由普通触发器裁决告警 | 检测服务自行发通知 / 引入独立 AIOps 告警平台 | 告警一旦分裂为两个来源，依赖抑制、维护窗口、三级升级全部失效；写回 Zabbix 后值班界面零学习成本，且可一键退回静态阈值。详见附录 F ADR-12 |

---

# 5. 监控对象与指标体系

## 5.1 分层监控模型

```mermaid
flowchart TB
    L5["L5 用户体验层<br/>合成拨测 TTFI · 全套加载 · 登录成功率"]
    L4["L4 影像业务层<br/>接收量/失败率 · 归档时延 · 调阅性能 · 设备在线 · 租户用量"]
    L3["L3 应用服务层<br/>PACS 微服务：接口成功率 · 时延分位 · 队列积压 · 线程池"]
    L2["L2 平台中间件层<br/>Nginx · JVM · PG/MySQL · Redis · Kafka · MinIO/Ceph · K8s"]
    L1["L1 基础设施层<br/>主机 · 容器 · 存储 · 网络设备 · 专线链路"]
    L0["L0 环境层<br/>机房/机柜 · 电力 · 温湿度（可选）"]
    L5 --> L4 --> L3 --> L2 --> L1 --> L0
    style L4 fill:#fff3e0
    style L5 fill:#fff3e0
```

**告警定级原则**：**L4/L5 异常 = 业务受损 = 高优先级告警且必通知**；L1~L3 异常若未引发 L4/L5 劣化，则降级为工单/待办，避免噪声。这条原则是本方案降噪的基石。

## 5.2 监控对象清单

| 对象类别 | 典型数量级 | 采集方式 | 采集归属 | 主模板 |
| --- | --- | --- | --- | --- |
| 云主机 / 物理机 | 200~500 | Agent2 主动 | 云端 Proxy Group | `T-OS-Linux-Base` / `T-OS-Windows-Base` |
| K8s 节点与工作负载 | 30~100 节点 / 500+ Pod | HTTP Agent（kube-state-metrics、cAdvisor）+ Script | 云端 Proxy Group | `T-K8s-Cluster`、`T-K8s-Node` |
| 对象存储 / Ceph | 1~3 集群 | Agent2 Ceph 插件 + HTTP API | 云端 Proxy Group | `T-Storage-Ceph`、`T-Storage-S3` |
| 数据库 | 10~30 实例 | Agent2 PostgreSQL/MySQL 插件、ODBC | 云端 Proxy Group | `T-DB-PostgreSQL`、`T-DB-MySQL` |
| 中间件 | 30~80 实例 | Agent2 插件 / HTTP / JMX | 云端 Proxy Group | `T-MW-Nginx`、`T-MW-Kafka`、`T-MW-Redis`、`T-MW-ES` |
| PACS 微服务 | 15~25 类 × N 副本 | HTTP Agent（`/actuator/prometheus`）+ JMX + Trapper | 云端 Proxy Group | `T-APP-PACS-Service` |
| 云端 DICOM/DICOMweb 服务 | 3~10 端点 | 外部脚本拨测 + HTTP Agent | 云端 Proxy Group | `T-BIZ-DICOM-Endpoint` |
| 院内 DICOM 网关 | 100~500（每院 1~3） | Agent2 + 脚本拨测 | 医院侧 Proxy | `T-EDGE-Gateway` |
| 影像设备 Modality | 500~3000 | ICMP + 端口探测 + 业务侧推送统计（LLD 自动发现） | 医院侧 Proxy | `T-BIZ-Modality` |
| 网络设备 | 100~400 | SNMP v2c/v3（walk） | 对应 Proxy | `T-NET-Switch`、`T-NET-Firewall` |
| 专线 / VPN 链路 | 100~300 | `icmpping`/`fping`、路由器接口 | 医院侧 Proxy | `T-NET-WAN-Link` |
| 租户（逻辑对象） | 100~500 | 计算型监控项 + Trapper 聚合 | Server | `T-TENANT-Profile` |
| 业务链路（逻辑对象） | 5~10 条 | 计算型 + 依赖项 | Server | `T-BIZ-Pipeline` |
| Zabbix 自身 | Server/Proxy/DB | 内部监控项 `zabbix[*]` | Server | `T-SELF-Zabbix` |

> **逻辑对象设计**：为每个租户和每条业务链路创建一台"虚拟主机"（`Host` 且不绑定 IP，接口类型 `Agent` 但监控项全为 Trapper/Calculated），承载租户级聚合 SLI。这是实现租户 SLA 报表与多租户大屏的关键建模手法。

## 5.3 指标与命名规范

### 5.3.1 监控项 Key 命名规范

```
<域>.<子系统>.<对象>.<度量>[<参数>]
```

| 域前缀 | 含义 | 示例 |
| --- | --- | --- |
| `system.*` / `vfs.*` / `net.*` / `proc.*` | Zabbix 原生 Agent Key，保持不变 | `system.cpu.util` |
| `pacs.dicom.*` | DICOM 协议层指标 | `pacs.dicom.cecho.rtt[{$AE_TITLE}]` |
| `pacs.ingest.*` | 影像接收链路 | `pacs.ingest.instance.rate` |
| `pacs.archive.*` | 归档与分层 | `pacs.archive.delay.p95` |
| `pacs.view.*` | 调阅与阅片体验 | `pacs.view.ttfi.p95` |
| `pacs.api.*` | 微服务接口 | `pacs.api.wado.error_rate` |
| `pacs.integration.*` | HL7/MWL/AI 集成 | `pacs.integration.hl7.ack_fail_rate` |
| `pacs.tenant.*` | 租户维度聚合 | `pacs.tenant.storage.used` |
| `pacs.modality.*` | 影像设备 | `pacs.modality.last_study_age` |
| `pacs.synthetic.*` | 合成拨测 | `pacs.synthetic.viewer.ttfi` |

### 5.3.2 标签（Tag）体系

标签是告警路由、SLA 聚合、大屏过滤的统一维度，**所有主机与触发器必须打全下表标签**：

| 标签键 | 取值示例 | 层级 | 用途 |
| --- | --- | --- | --- |
| `tenant` | `hosp-0312`、`shared` | 主机 | 租户隔离、SLA 聚合、告警路由 |
| `hospital_name` | `XX市第一人民医院` | 主机 | 大屏展示（不含患者信息） |
| `region` | `east-1`、`hosp-lan` | 主机 | 地域视图、Geomap |
| `env` | `prod`、`gray`、`test` | 主机 | 环境隔离，测试环境不告警到值班 |
| `layer` | `infra`、`middleware`、`app`、`business`、`experience` | 主机/触发器 | 分层视图、告警定级 |
| `app` | `dicom-gw`、`wado-svc`、`archive-svc` | 主机/监控项 | 服务视图 |
| `service` | `影像接收`、`影像调阅`、`报告` | 触发器 | 服务树映射 |
| `sli` | `SLI-01` … `SLI-10` | 触发器 | SLA 计算与顶层大屏 |
| `impact` | `all-tenant`、`single-tenant`、`single-node` | 触发器 | 爆炸半径展示与升级策略 |
| `runbook` | `RB-DICOM-001` | 触发器 | 告警消息中给出处置手册链接 |
| `owner` | `sre-team`、`pacs-app-team` | 触发器 | 通知路由到责任小组 |
| `scope` | `edge`、`cloud` | 主机 | 区分院内/云端故障归属 |

### 5.3.3 指标属性规范

| 属性 | 规范 |
| --- | --- |
| 值类型 | 计数用 `Numeric(unsigned)`；比率/时延用 `Numeric(float)`；状态用 `Numeric(unsigned)` + Value map；文本仅用于版本、拓扑等，禁止高频文本 |
| 单位 | 时间统一 `s`（毫秒需预处理 `× 0.001`）；容量 `B`；速率 `Bps`/`!ops`；比率使用 `%` 且值域 0~100 |
| Value map | 状态类必须绑定值映射（如 `0=Down, 1=Up, 2=Degraded`） |
| 更新间隔 | 见 5.5 频率矩阵；一律用宏 `{$XXX.INTERVAL}` 便于按租户覆盖 |
| 历史/趋势 | 见第 7 章分级保留策略，模板中通过宏配置 |
| 描述 | 必填，写明业务含义与异常处置指引首句 |

## 5.4 各层核心指标

> 下表为**核心指标摘要**，完整指标字典（含 Key、类型、间隔、单位、阈值、保留期，约 260 项）见 [附录 A](appendix/A-监控指标字典.md)。

### 5.4.1 L1 基础设施

| 指标 | Key（示例） | 采集方式 | 间隔 | 关注点 |
| --- | --- | --- | --- | --- |
| CPU 使用率 / 负载 | `system.cpu.util`、`system.cpu.load[all,avg5]` | Agent2 | 1m | 影像后处理/AI 节点尤其关注 |
| CPU iowait | `system.cpu.util[,iowait]` | Agent2 | 1m | 影像大文件 IO 瓶颈的先行指标 |
| 内存可用率 | `vm.memory.utilization` | Agent2 | 1m | 阅片缓存服务易 OOM |
| Swap 使用 | `system.swap.size[,pfree]` | Agent2 | 5m | 出现 swap 即视为容量不足 |
| 磁盘空间使用率 | `vfs.fs.dependent.size[{#FSNAME},pused]` | LLD + 依赖项 | 1m | 影像落盘目录单独高优先级 |
| inode 使用率 | `vfs.fs.dependent.inode[{#FSNAME},pfree]` | LLD | 5m | 海量小文件（Instance）易耗尽 inode |
| 磁盘 IO 利用率 / await | `vfs.dev.util[{#DEVNAME}]`、`vfs.dev.read.await` | LLD | 1m | 归档写入抖动定位 |
| 网卡吞吐 / 错包 / 丢包 | `net.if.in[{#IFNAME}]`、`net.if.in.errors` | LLD | 1m | 影像上传带宽打满 |
| TCP 连接状态 | `net.tcp.listen[...]`、`proc.num[]` | Agent2 | 1m | TIME_WAIT 堆积 |
| 主机存活 / Agent 可达 | `icmpping`、`agent.ping`、`zabbix[host,agent,available]` | ICMP/Agent | 30s/1m | 存活是所有告警的依赖根 |
| NTP 时间偏差 | `system.localtime[utc]` + 计算 | Agent2 | 5m | **DICOM 时间戳错乱会导致检查排序错误，必监控** |
| 硬件健康 | IPMI 传感器、RAID 状态 | IPMI/脚本 | 5m | 电源、风扇、磁盘阵列降级 |

### 5.4.2 L1 存储（影像存储是云 PACS 的命脉）

| 指标 | 说明 | 阈值建议 |
| --- | --- | --- |
| 对象存储桶用量 / 对象数 | 按租户桶粒度采集 | 用量 > 80% 警告，> 90% 严重 |
| 存储剩余可用天数 | `timeleft()` 基于 7 天趋势预测 | < 30 天警告，< 14 天严重，< 7 天灾难 |
| 上传/下载成功率与时延 | S3 API 4xx/5xx 比例、P95 | 成功率 < 99.9% 严重 |
| Ceph 集群健康 | `HEALTH_OK/WARN/ERR`、PG 状态、OSD up/in | 非 OK 即告警 |
| Ceph OSD 满水位 | `nearfull/full` 比例 | nearfull 即严重 |
| 冷热分层迁移积压 | 待迁移对象数与最老任务年龄 | 积压 > 阈值或年龄 > 24h 告警 |
| NAS/SAN 挂载可用性 | 挂载点可读写探测（写测试文件） | 不可写立即灾难 |
| 存储 IOPS / 吞吐 / 延迟 | 读写分开统计 | 延迟 P95 > 20 ms 警告 |
| 副本/纠删码降级 | 降级对象数、重建进度 | 降级即严重 |

### 5.4.3 L1 网络与链路（医院到云端是最脆弱的一环）

| 指标 | Key | 说明 |
| --- | --- | --- |
| 链路丢包率 | `icmppingloss[{$CLOUD_ENDPOINT}]` | > 1% 警告，> 5% 严重 |
| 链路时延 / 抖动 | `icmppingsec`、时延标准差（计算项） | RTT > 50 ms 或抖动 > 20 ms 警告 |
| 链路可用性 | `icmpping` 连续失败 | 连续 3 次失败 → 灾难（该院区离线） |
| 专线带宽利用率 | SNMP 接口速率 / 带宽 | > 80% 持续 10 min 警告（影响影像上传） |
| 接口错包/丢弃/CRC | SNMP walk + LLD | 增量 > 0 且持续 → 警告（光模块/线路劣化） |
| 交换机 CPU/内存/温度 | SNMP | 阈值告警 |
| 防火墙会话数/新建速率 | SNMP | 接近上限告警 |
| VPN 隧道状态 | SNMP / 脚本 | Down 即严重 |
| DNS 解析可用性与时延 | `net.dns.record[]` | 失败即严重（常见隐性故障） |
| 证书剩余有效期 | `web.certificate.get` | < 30 天警告，< 7 天严重 |

### 5.4.4 L2 中间件与数据库

| 组件 | 核心指标 |
| --- | --- |
| Nginx / 网关 | 连接数、请求速率、4xx/5xx 率、upstream 响应时间、活动连接与 worker 状态 |
| JVM（Java 微服务） | 堆使用率、老年代占用、GC 次数与耗时（Full GC 尤其）、线程数、死锁、类加载 |
| PostgreSQL / MySQL | 连接使用率、TPS/QPS、慢查询数、锁等待、复制延迟、缓存命中率、最长事务、autovacuum/表膨胀、死锁数 |
| Redis | 内存使用率、命中率、连接数、阻塞客户端、慢日志、持久化状态、主从延迟（**影像缩略图/会话缓存**） |
| Kafka / RabbitMQ | 消费组 Lag（**影像处理任务积压核心指标**）、分区离线、ISR 收缩、生产/消费速率、队列深度、未确认消息 |
| Elasticsearch | 集群状态（green/yellow/red）、未分配分片、JVM 堆、索引/查询速率与延迟、磁盘水位 |
| MinIO | 在线节点/磁盘数、API 请求速率与错误率、桶用量 |
| K8s | 节点 Ready、Pod Pending/CrashLoopBackOff、副本可用比、重启次数、HPA 触顶、PVC 使用率、Evicted 事件 |

### 5.4.5 L3 PACS 应用服务

| 指标 | 说明 | 建议阈值 |
| --- | --- | --- |
| 服务进程/端口存活 | 每个微服务实例 | 挂即严重 |
| 健康检查接口 | `/healthz` 返回码与耗时 | 非 200 或 > 2 s |
| 接口 QPS / 错误率 | 按接口分组（WADO、QIDO、STOW、检索、报告） | 5xx 率 > 1% 严重 |
| 接口时延分位 | P50/P95/P99 | 见 SLI 表 |
| 线程池饱和度 | 活跃线程/最大线程、队列长度、拒绝数 | > 85% 警告，拒绝 > 0 严重 |
| 数据库连接池 | 活跃/最大、等待获取连接数与耗时 | > 90% 警告 |
| 内部任务队列积压 | 接收队列、转码队列、AI 任务队列 | 积压 > N 且持续增长 → 严重 |
| 任务处理速率与失败数 | 归档/压缩/去标识任务 | 失败增量 > 0 告警 |
| 应用错误日志速率 | `logrt[]` 关键字（ERROR/Exception/OOM，**脱敏后**） | 突增 3× 基线 → 警告 |
| 服务版本与实例数 | 用于发版关联分析 | 副本数 < 期望 → 严重 |
| 分布式锁/选主状态 | 归档调度器等单例服务 | 无主 > 1 min → 严重 |

### 5.4.6 L4 影像业务层（本方案差异化核心）

#### （1）影像接收（Ingest）

| 指标 | 计算口径 | 采集方式 | 告警 |
| --- | --- | --- | --- |
| Instance 接收速率 | 每分钟成功落盘 Instance 数 | Trapper / DB 聚合 | 工作日 8:00-18:00 速率为 0 持续 10 min → 严重（**"静默故障"最有效的探针**） |
| Study 接收数 | 每 5 min 新增 Study 数 | DB 聚合 | 同比下降 > 60% → 警告 |
| 接收成功率 | 成功 / (成功 + 失败) | 应用埋点 | < 99.5% → 严重（SLI-01） |
| 接收失败分类计数 | 关联失败、超时、存储错误、去标识失败、格式非法 | 应用埋点 | 单类突增 → 警告并在大屏分类展示 |
| C-STORE 关联拒绝数 | DICOM 关联被拒次数 | 网关埋点 | > 0 持续 → 警告（常见：AE 未配置） |
| 接收队列积压 | 待处理文件数 / 最老文件年龄 | 网关埋点 | 年龄 > 10 min → 严重 |
| 边缘→云端传输积压 | 待上传字节数、待上传 Study 数 | 网关埋点 | 积压 > 阈值或持续增长 30 min → 严重 |
| 传输重试率 | 重试次数 / 传输次数 | 网关埋点 | > 5% → 警告（链路劣化先兆） |
| Study 完整性 | 实际 Instance 数 vs 期望（MWL/设备上报） | 应用校验任务 | 缺图 Study 数 > 0 → 严重（**临床风险最高**） |
| 重复/冲突 UID | 相同 SOP Instance UID 重复接收数 | 应用埋点 | > 0 → 警告 |
| 单检查平均大小 | 按 Modality 分组 | 应用埋点 | 显著偏离基线 → 警告（设备参数异常） |

#### （2）归档与分层

| 指标 | 口径 | 告警 |
| --- | --- | --- |
| 归档延迟 P50/P95/P99 | 检查完成时间 → 归档完成时间 | P95 > 5 min → 警告，> 15 min → 严重（SLI-02/03） |
| 24h 归档完成率 | 已归档 Study / 应归档 Study | < 99.9% → 严重 |
| 归档任务失败数 | 按失败原因分组 | 增量 > 0 → 警告 |
| 待归档积压 | 队列长度与最老任务年龄 | 年龄 > 30 min → 严重 |
| 分层迁移速率与积压 | 热→温→冷 | 积压持续增长 → 警告 |
| 压缩/转码耗时与失败率 | JPEG2000/JPEG-LS | 失败率 > 1% → 警告 |
| 去标识化任务成功率 | 上云前脱敏 | **失败即严重（合规风险）** |
| 校验（一致性巡检）结果 | 每日抽样比对源与云端对象 | 不一致 > 0 → 灾难 |

#### （3）调阅与阅片

| 指标 | 口径 | 告警 |
| --- | --- | --- |
| WADO-RS/URI 请求速率与错误率 | 按租户分组 | 错误率 > 0.1% → 严重（SLI-04） |
| 首图时间 TTFI P95 | 阅片器请求首帧到可显示 | > 3 s 持续 10 min → 警告（SLI-05） |
| 整套加载时间 P95 | 全序列可用 | > 15 s → 警告（SLI-06） |
| 影像流化/解码失败率 | 流化服务错误 | > 0.5% → 严重 |
| 缓存命中率 | 预取缓存 / 边缘缓存 | < 60% → 警告（体验劣化先兆） |
| 预取任务成功率与提前量 | 预取是否赶在医生阅片前完成 | 成功率 < 95% → 警告 |
| 并发阅片会话数 | 在线阅片用户数 | 超过容量基线 → 警告（扩容依据） |
| 大 Study 调阅耗时 | > 2000 帧 Study 专项统计 | 单独基线 |
| 移动端调阅成功率 | 按端类型分组 | < 99% → 警告 |

#### （4）DICOM 协议服务与设备

| 指标 | 口径 | 告警 |
| --- | --- | --- |
| C-ECHO 成功率与 RTT | 每分钟对每个 AE 拨测 | 连续 2 次失败 → 灾难（SLI-07） |
| C-FIND 成功率与耗时 | 固定条件查询测试 Study | 失败或 > 3 s → 严重（SLI-08） |
| C-MOVE/C-GET 成功率与耗时 | 拉取测试 Study | 失败 → 严重 |
| C-STORE 拨测 | 推送一张测试影像并校验落盘 | 失败 → 严重 |
| DICOMweb（QIDO/WADO/STOW）拨测 | HTTP Agent | 非 2xx → 严重 |
| DICOM 关联数与并发 | 当前 Association 数 | 接近上限 → 警告 |
| DICOM 错误状态码分布 | A7xx/A8xx/C000 等 | 突增 → 警告 |
| 设备在线状态 | ICMP + DICOM 端口 | 离线 > 10 min → 警告 |
| 设备最近推送时长 | `now - 最近一次接收时间` | 工作时段 > 2 h 无推送 → 警告（**排除节假日/停机维护**） |
| 设备推送失败率 | 按设备分组 | > 1% → 警告 |
| MWL 查询成功率与耗时 | 设备取工作列表 | 失败 → 严重（**直接影响检查开单**） |

#### （5）集成接口

| 指标 | 口径 | 告警 |
| --- | --- | --- |
| HL7 消息接收/发送速率 | 按消息类型 ADT/ORM/ORU | 工作时段为 0 → 严重 |
| HL7 ACK 失败率 | AE/AR 应答比例 | > 1% → 严重（SLI-09） |
| HL7 队列积压与最老消息年龄 | MLLP 队列 | 年龄 > 5 min → 严重 |
| 报告回写成功率 | RIS → PACS 报告同步 | < 99% → 严重 |
| AI 平台任务成功率与耗时 | 推理任务 | 失败率 > 5% → 警告 |
| 第三方接口（区域平台/影像云胶片）可用性 | HTTP 拨测 | 非 2xx → 警告 |

#### （6）租户维度

| 指标 | 用途 |
| --- | --- |
| 每租户存储用量与增长率 | 容量规划、计费核对、大屏排行 |
| 每租户日检查量 / Instance 量 | 业务量视图、异常下跌检测 |
| 每租户带宽用量峰值 | 专线扩容依据 |
| 每租户 SLI（接收/调阅/查询） | 租户 SLA 报表 |
| 每租户告警数与故障时长 | 服务质量复盘 |
| 每租户在线用户数 | 运营分析 |

### 5.4.7 L5 用户体验层

| 指标 | 实现 | 说明 |
| --- | --- | --- |
| 门户登录成功率与耗时 | Browser 监控项（WebDriver） | 覆盖 SSO、验证码等真实路径 |
| 检索响应时间 | Browser 监控项 | 模拟医生按患者/时间检索 |
| 阅片器首图时间（合成） | Browser 监控项 + Performance Timing | 与真实 RUM 互为印证 |
| 页面资源加载错误 | Browser 监控项返回的错误数 | JS 报错、静态资源 404 |
| 拨测截图 | Browser 监控项截图（Base64） | 故障留证（**需脱敏：仅测试数据**） |
| 真实用户体验 RUM | **二期建设**：前端 SDK → 采集网关 → 聚合后 Trapper 上报 | 真实分布与长尾，按医院/科室/终端/浏览器/检查规模分组；设计见[附录 F](appendix/F-二期RUM与AI异常检测设计.md) |

## 5.5 采集频率矩阵

| 指标类型 | 频率 | 理由 |
| --- | --- | --- |
| 存活探测（ICMP、端口、agent.ping） | 30 s | 快速发现宕机 |
| DICOM C-ECHO 拨测 | 60 s | 平衡时效与被测系统开销 |
| 关键业务 SLI（接收速率、错误率、TTFI） | 60 s | 与告警时效目标 ≤ 60 s 对齐 |
| 一般性能指标（CPU/内存/网络/JVM） | 60 s | 通用 |
| 队列积压 / Lag | 60 s | 增长趋势需及时捕获 |
| 磁盘容量 / inode | 60 s（依赖项，主项 1 次采集全部文件系统） | 依赖项模式避免重复采集 |
| C-FIND / C-MOVE / STOW 拨测 | 300 s | 开销较大 |
| 数据库聚合类业务统计 | 300 s | 避免压垮只读库 |
| Web 端到端合成拨测 | 300 s（核心租户 60 s） | WebDriver 开销大 |
| 容量与用量（租户存储、桶大小） | 3600 s | 变化缓慢 |
| 配置类（版本、证书、硬件型号） | 86400 s | 静态信息 |
| LLD 发现规则 | 3600 s（设备发现 600 s） | 平衡及时性与开销 |

## 5.6 SLI 计算实现

以 SLI-01（影像接收可用性）为例，在 Zabbix 中的三段式实现：

| 步骤 | 监控项类型 | Key | 说明 |
| --- | --- | --- | --- |
| 1. 原始计数 | Trapper | `pacs.ingest.instance.success`、`pacs.ingest.instance.failed` | 应用侧每分钟通过 `zabbix_sender` 推送增量 |
| 2. 比率计算 | Calculated | `pacs.ingest.success_rate` | 公式：`100*sum(/HOST/pacs.ingest.instance.success,5m)/(sum(/HOST/pacs.ingest.instance.success,5m)+sum(/HOST/pacs.ingest.instance.failed,5m)+0.0001)` |
| 3. 租户聚合 | Calculated（租户虚拟主机） | `pacs.tenant.ingest.success_rate` | 公式：`avg(last_foreach(/*/pacs.ingest.success_rate?[tag="tenant:{$TENANT}"]))` |

> 分母 `+0.0001` 用于规避零除；`last_foreach` + tag 过滤是 Zabbix 6.0+ 聚合多主机的标准做法，新增主机自动纳入聚合，无需改公式 —— 这是"新增医院 30 分钟上线"的关键设计。

---

# 6. 数据采集方案

## 6.1 采集方式选型矩阵

| 采集方式 | Zabbix 监控项类型 | 适用对象 | 优点 | 限制 | 本方案用途 |
| --- | --- | --- | --- | --- | --- |
| Agent2 主动 | Zabbix agent (active) | Linux/Windows 主机、网关服务器 | 开销低、穿透 NAT、支持插件 | 需安装 | 主机、进程、日志、DB/Redis/Docker 插件 |
| Agent2 插件 | Zabbix agent (active) | PostgreSQL/MySQL/Redis/Ceph/Docker/Memcached | 免写脚本 | 插件覆盖有限 | 中间件与数据库 |
| SNMP | SNMP agent / SNMP walk | 交换机、防火墙、存储阵列、UPS | 免装 Agent | v2c 不安全、批量需 walk | 网络与硬件设备 |
| IPMI | IPMI agent | 物理服务器带外 | 采集电源/温度/风扇 | 需 BMC 网络 | 硬件健康 |
| JMX | JMX agent（Java Gateway） | Java 微服务 | 标准 MBean | 需开放 JMX 端口 | JVM/GC/线程池 |
| ODBC | Database monitor | PG/MySQL 业务库只读副本 | SQL 直取业务指标 | 慢 SQL 风险 | 业务量统计、完整性校验 |
| HTTP Agent | HTTP agent | REST/Prometheus 端点、DICOMweb | 免装、可预处理 | 需可达与鉴权 | 微服务指标、S3/K8s API、DICOMweb 拨测 |
| Script（服务端 JS） | Script | 外部 SaaS/云 API | 免脚本部署，可写复杂逻辑 | 占用 Server/Proxy 资源 | 云厂商 API、AI 平台 |
| External check | External check | DICOM 拨测等专有协议 | 语言不限 | 需部署脚本、开销大 | `dicom_probe.py` |
| Trapper | Zabbix trapper | 应用事件型埋点 | 不丢采样、实时 | 需应用改造 | 归档延迟、接收成败计数 |
| Browser | Browser（7.0） | Web 阅片器 | 真实浏览器路径 | 资源开销大 | 端到端合成拨测 |
| Calculated | Calculated | 派生指标 | 无采集开销 | 依赖源项 | SLI、比率、聚合 |
| Dependent | Dependent item | 拆分 JSON/文本 | 一次采集派生 N 项 | 依赖主项 | 主项 JSON → 几十个子指标 |
| Log | Zabbix agent (active) `logrt[]` | 应用日志 | 关键字与计数 | 注意脱敏 | 错误日志速率 |
| ICMP | Simple check | 所有 IP 设备 | 无需权限 | 仅可达性 | 链路质量与设备存活 |
| Internal | Internal | Zabbix 自身 | 免配置 | — | 队列、缓存、性能自监控 |

**采集方式优先级原则**：`Dependent（派生）> Agent 插件 > HTTP Agent > Script > External check`。**能一次请求拿到的数据绝不发起多次请求** —— 这是控制 NVPS 与被测系统开销的第一原则。

## 6.2 Agent 部署与配置规范

`zabbix_agent2.conf` 关键配置（云端与院内统一）：

```ini
Server=10.20.0.11,10.20.0.12            # 允许的主动/被动来源（HA 双节点）
ServerActive=10.20.0.11;10.20.0.12      # 主动模式，分号表示 HA 集群
Hostname=                                # 留空，改用 HostnameItem 保证与 CMDB 一致
HostnameItem=system.hostname
HostMetadataItem=system.uname            # 供自动注册动作匹配
HostInterface=                           # 自动注册时上报的 IP
RefreshActiveChecks=120
BufferSend=5
BufferSize=1000
Timeout=10                               # 7.0 起 Server 可覆盖，此处为 Agent 兜底
Include=/etc/zabbix/zabbix_agent2.d/*.conf

# 传输加密（强制）
TLSConnect=psk
TLSAccept=psk
TLSPSKIdentity=PSK-PACS-EDGE-001
TLSPSKFile=/etc/zabbix/zabbix_agentd.psk

# 插件示例
Plugins.PostgreSQL.Sessions.Default.Uri=tcp://127.0.0.1:5432
Plugins.Docker.Endpoint=unix:///var/run/docker.sock
```

**部署规范**：
- 由 Ansible 统一分发，PSK 每租户一套、每季度轮换；
- Agent 以非 root 的 `zabbix` 用户运行，需要特权的采集通过 `sudoers` 精确白名单授权（禁止 `NOPASSWD: ALL`）；
- 医院侧 Agent 的 `ServerActive` 指向**院内 Proxy**，不直连云端；
- 所有 UserParameter 脚本放置于只读目录 `/etc/zabbix/scripts`，权限 `0755`，禁止接受未过滤的参数拼接执行（防命令注入）。

## 6.3 无代理采集要点

| 方式 | 关键配置 |
| --- | --- |
| SNMP | 优先 v3（authPriv）；批量场景使用 `walk[oid_list]` 主项 + `snmp_walk_to_json` 预处理 + 依赖项拆分，接口 LLD 使用 `discovery[{#IFNAME},1.3.6.1.2.1.31.1.1.1.1]` |
| ODBC | 只连**只读副本**，DSN 中设置 `statement_timeout=3000`；SQL 必须走索引并 `LIMIT`；结果以 JSON 返回后由依赖项拆分 |
| HTTP Agent | 使用 `{$API.TOKEN}` 宏（标记为 Secret text 或 Vault 宏）；`Required status codes: 200`，超时 5~15 s；对 Prometheus 端点使用 `prometheus_pattern` / `prometheus_to_json` 预处理 |
| Script 监控项 | JS 代码 ≤ 200 行，必须 `try/catch` 并返回结构化 JSON；超时 ≤ 30 s |
| Browser 监控项 | 依赖 Selenium WebDriver 服务（独立部署 2 节点），脚本中显式设置隐式等待与断言 |

## 6.4 业务指标采集设计（核心）

### 6.4.1 应用侧埋点契约

PACS 各微服务需暴露统一的监控端点，这是**研发侧唯一强约束**：

| 端点 | 协议 | 内容 | 鉴权 |
| --- | --- | --- | --- |
| `GET /actuator/prometheus` | HTTP | Micrometer 标准指标（JVM、HTTP、线程池、自定义业务计数） | 内网 IP 白名单 + Token |
| `GET /monitor/biz-metrics` | HTTP JSON | 业务聚合快照（见下方 Schema） | 同上 |
| `GET /healthz` | HTTP | 存活与依赖检查（DB/对象存储/MQ） | 无（仅内网） |
| `zabbix_sender` | TCP 10051 | 事件型指标（归档延迟等） | PSK 加密 |

`/monitor/biz-metrics` 响应 Schema（示例）：

```json
{
  "ts": 1756540800,
  "service": "dicom-gateway",
  "instance": "gw-prod-03",
  "tenant": "hosp-0312",
  "ingest": {
    "instance_success_1m": 4821,
    "instance_failed_1m": 3,
    "study_started_1m": 12,
    "study_completed_1m": 11,
    "failed_reason": {"assoc_reject": 0, "timeout": 2, "storage_error": 1, "deid_error": 0, "invalid_dicom": 0},
    "queue_depth": 37,
    "queue_oldest_age_sec": 42,
    "upload_backlog_bytes": 1073741824,
    "retry_rate_pct": 0.8
  },
  "archive": {
    "delay_p50_sec": 38, "delay_p95_sec": 96, "delay_p99_sec": 210,
    "pending": 12, "pending_oldest_age_sec": 305,
    "failed_1m": 0, "deid_failed_1m": 0
  },
  "view": {
    "ttfi_p50_ms": 640, "ttfi_p95_ms": 1820, "ttfi_p99_ms": 3100,
    "study_load_p95_ms": 6900,
    "wado_req_1m": 15230, "wado_err_1m": 4,
    "cache_hit_pct": 82.4, "prefetch_success_pct": 97.1,
    "active_sessions": 233
  },
  "integration": {
    "hl7_in_1m": 88, "hl7_ack_fail_1m": 0, "mwl_query_1m": 140, "mwl_fail_1m": 0,
    "report_writeback_success_pct": 99.9, "ai_task_success_pct": 98.2
  },
  "modality": [
    {"aet": "CT_01", "last_recv_age_sec": 120, "failed_1m": 0, "instance_1m": 900},
    {"aet": "MR_02", "last_recv_age_sec": 5400, "failed_1m": 0, "instance_1m": 0}
  ]
}
```

> **埋点合规约束**：Schema 中**不得出现**患者姓名、患者 ID、检查号、身份证号、Accession Number、Study Instance UID 等可回溯到个人的字段。设备维度只允许使用 AE Title（设备标识，非患者信息）。

### 6.4.2 主项 + 依赖项 + 预处理模式

一次 HTTP 请求 → 派生数十个监控项，NVPS 与被测系统压力最优：

| 监控项 | 类型 | Key | 预处理 |
| --- | --- | --- | --- |
| 业务指标快照（主项） | HTTP agent | `pacs.biz.raw` | `Check for not supported value` → `JavaScript`（校验 ts 新鲜度） |
| 接收成功数 | Dependent | `pacs.ingest.instance.success` | `JSONPath: $.ingest.instance_success_1m` |
| 接收失败数 | Dependent | `pacs.ingest.instance.failed` | `JSONPath: $.ingest.instance_failed_1m` |
| 归档延迟 P95 | Dependent | `pacs.archive.delay.p95` | `JSONPath: $.archive.delay_p95_sec` |
| TTFI P95 | Dependent | `pacs.view.ttfi.p95` | `JSONPath: $.view.ttfi_p95_ms` → `Custom multiplier: 0.001`（转为秒） |
| 缓存命中率 | Dependent | `pacs.view.cache_hit` | `JSONPath: $.view.cache_hit_pct` → `In range: 0-100` |
| 失败原因分类 | Dependent × 5 | `pacs.ingest.failed[assoc_reject]` … | `JSONPath: $.ingest.failed_reason.assoc_reject` |
| 设备列表（LLD） | Dependent LLD | `pacs.modality.discovery` | `JSONPath: $.modality` → LLD 宏 `{#AET}` |

**主项防呆**：主项加一段 JavaScript 预处理，若 `ts` 落后当前时间 > 180 s 则 `throw`，使监控项进入 `Unsupported` 并触发"埋点数据陈旧"告警 —— 防止服务假死时指标"冻结在正常值"造成的**最危险的监控盲区**。

```javascript
// 主项预处理：数据新鲜度校验
var d = JSON.parse(value);
var age = Math.floor(Date.now()/1000) - d.ts;
if (age > 180) { throw 'biz-metrics stale: ' + age + 's'; }
return value;
```

### 6.4.3 事件型指标推送（zabbix_sender）

对于"每次发生才有值"的指标（单次归档延迟、单次传输耗时），拉取采样会丢失极值，采用推送：

```bash
# 应用在归档完成回调中执行（或使用语言 SDK 直接发送）
zabbix_sender -z zbx-proxy.hosp0312.local -p 10051 \
  -s "pacs-archive-svc-01" -k pacs.archive.delay -o 96 \
  --tls-connect psk --tls-psk-identity PSK-PACS-APP-001 \
  --tls-psk-file /etc/zabbix/app.psk
```

**规范**：
- 推送**必须批量**（`-i` 文件模式，每分钟一批），禁止每条影像推送一次；
- 服务端对应监控项类型为 `Zabbix trapper`，并配置 **Allowed hosts** 白名单；
- 必须为 Trapper 项配置 `nodata(10m)` 触发器，防止应用停止推送而无人察觉；
- 高频分位数在应用侧本地计算（HdrHistogram），只上报分位值，避免把原始样本打进监控库。

### 6.4.4 数据库聚合采集

用于"应用未埋点但数据在库中"的指标（Study 完整性、租户用量）：

```sql
-- 最近 5 分钟接收但 Instance 数异常的 Study（完整性巡检，只读副本执行）
-- 注意：仅返回计数，不返回任何患者标识
SELECT count(*) AS incomplete_study_cnt
FROM study s
WHERE s.completed_at >= now() - interval '5 min'
  AND s.expected_instances > 0
  AND s.received_instances < s.expected_instances;
```

**约束**：
1. 一律连接**只读副本**，账号仅授予相关表 `SELECT`；
2. `statement_timeout = 3000ms`，并在 SQL 前加 `/* zabbix-monitor */` 注释便于 DBA 溯源；
3. 采集间隔 ≥ 300 s，同一实例的多条 SQL 汇总为一条返回 JSON，再由依赖项拆分；
4. 复杂统计改为**业务侧定时任务写入汇总表**，监控只读汇总表，避免实时大查询。

## 6.5 DICOM 主动拨测设计

```mermaid
flowchart LR
    subgraph Probe[拨测执行器]
        S1[dicom_probe.py<br/>pynetdicom]
    end
    PX[Zabbix Proxy] -->|External check<br/>每 60s| S1
    S1 -->|C-ECHO| T1[云端 DICOM SCP]
    S1 -->|C-FIND 测试条件| T1
    S1 -->|C-STORE 测试影像| T1
    S1 -->|C-MOVE 测试 Study| T1
    S1 -->|JSON 结果| PX
    PX -->|主项 + 依赖项拆分| Z[Zabbix Server]
```

| 设计项 | 方案 |
| --- | --- |
| 执行位置 | 云端 Proxy（拨测云端 SCP）+ 医院侧 Proxy（拨测院内网关，验证院内链路） |
| 拨测 AE | 专用 `ZBX_PROBE` AE Title，在被测 SCP 中单独白名单配置，便于审计与限流 |
| 测试数据 | **合成 DICOM 文件**（由 `pydicom` 生成的纯色图像，PatientName=`ZBXPROBE^TEST`，无真实患者信息），Study 归属于专用测试租户 |
| 结果清理 | C-STORE 拨测写入独立测试租户库，由定时任务每日清理，不进入正式归档与计费 |
| 频率 | C-ECHO 60 s；C-FIND 300 s；C-STORE/C-MOVE 300 s（可按租户开关） |
| 超时 | 单次 ≤ 10 s，监控项超时 30 s（利用 7.0 的按项超时设置） |
| 输出 | 单次执行返回一个 JSON，包含各操作的 `success/rtt_ms/status_code/error`，由依赖项拆分为 12+ 监控项 |
| 失败判定 | DIMSE 状态码非 `0x0000` 视为失败；网络超时单独计数以区分"服务异常"与"链路异常" |
| 降级保护 | 连续 3 次超时后自动降频至 5 min，恢复后自动升频，避免拨测雪上加霜 |

脚本实现见 [`examples/zabbix/scripts/dicom_probe.py`](../examples/zabbix/scripts/dicom_probe.py)。

## 6.6 Web 端到端合成拨测

使用 Zabbix 7.0 `Browser` 监控项，脚本运行于 Server/Proxy 侧并驱动 WebDriver：

| 拨测场景 | 步骤 | 采集指标 |
| --- | --- | --- |
| 登录可用性 | 打开门户 → 输入测试账号 → 断言进入工作台 | 登录耗时、成功率 |
| 检索可用性 | 按日期范围检索测试租户检查列表 | 检索耗时、结果数 |
| 阅片可用性 | 打开测试 Study → 等待首图渲染完成断言 | TTFI、整套加载时长、JS 错误数 |

**规范**：使用**专用测试账号与专用测试影像**（合成数据），账号权限仅限测试租户；拨测失败自动截图存证（截图不含任何真实患者数据）；WebDriver 节点独立部署，避免拖慢常规采集。

脚本示例见 [`examples/zabbix/scripts/browser_viewer_probe.js`](../examples/zabbix/scripts/browser_viewer_probe.js)。

## 6.7 日志监控

| 场景 | 实现 | 脱敏要求 |
| --- | --- | --- |
| 应用 ERROR 速率 | `logrt[/var/log/pacs/app-*.log,"(ERROR\|FATAL)",,,skip]` + `Change per second` | **正则仅提取错误类型关键字，不入库原始行**；确需入库时，预处理 JavaScript 做正则脱敏 |
| OOM / GC 长暂停 | `logrt[...,"OutOfMemoryError\|Full GC \(.*\) .* secs"]` | 同上 |
| DICOM 关联拒绝 | 网关日志关键字 `Association Rejected` 计数 | 不提取 AE 以外的字段 |
| 安全事件 | `/var/log/secure` 中 `Failed password` 计数 | 不记录用户名 |

**日志脱敏预处理示例**：

```javascript
// 去除可能的患者标识后再入库（兜底防线）
return value
  .replace(/PatientName=[^,;\s]+/gi, 'PatientName=***')
  .replace(/PatientID=[^,;\s]+/gi, 'PatientID=***')
  .replace(/(\d{17}[\dXx])/g, '***')          // 身份证
  .replace(/1[3-9]\d{9}/g, '***');            // 手机号
```

## 6.8 自动发现与自动纳管

### 6.8.1 自动注册（Active agent autoregistration）

| 匹配条件（HostMetadata） | 自动动作 |
| --- | --- |
| 含 `PACS-EDGE-GW` | 加入主机组 `边缘/DICOM网关`，链接 `T-EDGE-Gateway`，设置宏 `{$TENANT}`，绑定对应院内 Proxy |
| 含 `PACS-APP` + `env=prod` | 加入 `云端/应用`，链接 `T-APP-PACS-Service` + `T-OS-Linux-Base` |
| 含 `Linux` 且无其他标识 | 加入 `待分类`，仅链接基础模板并通知运维补充标签 |

### 6.8.2 低级别发现（LLD）规则

| LLD 规则 | 数据源 | 生成对象 | 过滤器 | 更新间隔 |
| --- | --- | --- | --- | --- |
| 文件系统发现 | `vfs.fs.get` | 每挂载点容量/inode 依赖项 | 排除 `/proc\|/sys\|overlay\|tmpfs`；`/data/dicom` 打标 `critical` | 1 h |
| 网卡发现 | `net.if.discovery` | 流量/错包 | 排除 `lo`、`veth.*`、`docker0` | 1 h |
| 磁盘设备发现 | `vfs.dev.discovery` | IO 指标 | 排除 `loop.*`、`ram.*` | 1 h |
| 进程发现 | 自定义脚本 | 关键进程存活与资源 | 白名单进程清单 | 1 h |
| 交换机端口发现 | SNMP `discovery[{#IFNAME},...]` | 端口流量/错包 | 仅 `up` 且非管理口；上联口打标 `uplink` | 1 h |
| 容器发现 | Agent2 Docker 插件 / K8s API | 容器资源与重启 | 排除 `pause` 容器 | 10 min |
| K8s 工作负载发现 | HTTP Agent + kube-state-metrics | Deployment 副本可用性 | 仅 `pacs-*` 命名空间 | 10 min |
| **DICOM AE 发现** | 依赖项（`/monitor/biz-metrics` 的 `modality[]`） | 每设备在线/推送指标与触发器 | 排除测试 AE `ZBX_*` | 10 min |
| **租户发现** | 管理服务 API `/api/tenants` | 每租户虚拟主机与 SLI 项 | 仅 `status=active` | 1 h |
| 对象存储桶发现 | S3 ListBuckets（Script 项） | 每桶用量 | 仅 `pacs-*` 前缀 | 1 h |
| 数据库实例/库发现 | Agent2 PG 插件 | 每库大小、连接、复制 | 排除模板库 | 1 h |
| 证书发现 | 域名清单文件 | 每域名证书有效期 | — | 12 h |

**LLD Overrides 用法**：对 `{#FSNAME}` 匹配 `/data/dicom.*` 的文件系统，覆盖触发器严重级别为"灾难"、阈值改为 85%（影像盘写满即业务全停），其余分区维持 90% 警告 —— 用一条规则表达"同类对象不同重要度"。

### 6.8.3 CMDB 与 Zabbix 双向同步

```mermaid
sequenceDiagram
    participant CMDB
    participant SYNC as 同步服务(定时 10min)
    participant ZBX as Zabbix API
    CMDB->>SYNC: 拉取资产（主机/租户/服务/责任人）
    SYNC->>ZBX: host.get 对比差异
    alt 新增资产
        SYNC->>ZBX: host.create（含 group/template/tag/macro/proxy）
    else 属性变更
        SYNC->>ZBX: host.update（标签、责任人、租户）
    else 已下线
        SYNC->>ZBX: host.update（status=disabled，保留历史 30 天后删除）
    end
    ZBX-->>SYNC: 返回结果
    SYNC->>CMDB: 回写监控状态与 hostid
```

**同步规则**：CMDB 是**资产主数据的唯一真源**，Zabbix 中禁止手工新增生产主机；模板与触发器则以 Git 为真源（见 11.7 配置即代码）。

## 6.9 模板体系设计

```mermaid
flowchart TB
    B1[T-BASE-Common<br/>标签规范·宏默认值·可用性]
    O1[T-OS-Linux-Base] --> B1
    O2[T-OS-Windows-Base] --> B1
    M1[T-MW-Nginx] --> B1
    M2[T-MW-Kafka] --> B1
    M3[T-DB-PostgreSQL] --> B1
    A1[T-APP-PACS-Service<br/>通用微服务指标] --> B1
    A2[T-APP-JVM] --> B1
    E1[T-EDGE-Gateway] --> O1
    E1 --> A1
    BZ1[T-BIZ-DICOM-Endpoint] --> B1
    BZ2[T-BIZ-Ingest-Pipeline] --> B1
    BZ3[T-BIZ-View-Pipeline] --> B1
    BZ4[T-BIZ-Modality] --> B1
    T1[T-TENANT-Profile<br/>租户 SLI 聚合] --> B1
    S1[T-SELF-Zabbix] --> B1
```

| 模板 | 主要内容 | 挂载对象 |
| --- | --- | --- |
| `T-BASE-Common` | 全局宏默认值、标签、Zabbix agent 可用性、NTP 偏差 | 所有主机 |
| `T-OS-Linux-Base` | CPU/内存/磁盘/网络/进程/LLD | Linux 主机 |
| `T-APP-PACS-Service` | `/monitor/biz-metrics` 主项 + 通用依赖项 + 健康检查 + 线程池 | 所有 PACS 微服务 |
| `T-EDGE-Gateway` | 院内网关：接收队列、上传积压、DICOM 关联、本地磁盘缓存 | 院内网关 |
| `T-BIZ-DICOM-Endpoint` | C-ECHO/C-FIND/C-STORE/C-MOVE 拨测 + DICOMweb 拨测 | 云端/院内 DICOM 端点 |
| `T-BIZ-Ingest-Pipeline` | 接收链路 SLI、完整性、失败分类 | 链路虚拟主机 |
| `T-BIZ-View-Pipeline` | 调阅 SLI、TTFI、缓存 | 链路虚拟主机 |
| `T-BIZ-Modality` | 设备 LLD、在线、推送时长 | 院内网关（承载设备原型） |
| `T-TENANT-Profile` | 租户聚合 SLI、用量、SLA | 租户虚拟主机 |
| `T-SELF-Zabbix` | Server/Proxy 队列、缓存、NVPS、DB 大小 | 监控自身 |

**宏规范**（模板宏 → 主机宏覆盖，实现"一套模板，千院千面"）：

| 宏 | 默认值 | 说明 |
| --- | --- | --- |
| `{$TENANT}` | `shared` | 租户编码 |
| `{$PACS.INGEST.RATE.MIN}` | `1` | 工作时段最低接收速率（instances/min），小医院可下调 |
| `{$PACS.WORKHOURS}` | `1-5,08:00-18:00` | 工作时段，用于时段化告警 |
| `{$PACS.TTFI.WARN}` | `3` | TTFI 警告阈值（秒） |
| `{$PACS.ARCHIVE.DELAY.WARN}` | `300` | 归档延迟警告阈值（秒） |
| `{$DISK.CRITICAL.PUSED}` | `85` | 影像盘使用率阈值 |
| `{$DICOM.AE.TARGET}` | — | 被测 AE Title |
| `{$DICOM.PROBE.ENABLED}` | `1` | 拨测开关（应急可关闭） |
| `{$LINK.LOSS.WARN}` | `1` | 链路丢包告警阈值（%） |
| `{$MODALITY.IDLE.WARN}` | `7200` | 设备无推送告警时长（秒） |

## 6.10 采集规模与 NVPS 估算

**估算公式**：

```
NVPS = Σ ( 监控项数量_i / 采集间隔秒_i )
日新值数 = NVPS × 86400
```

**规模算例**（中等规模：100 家医院 + 云端）：

| 对象 | 主机数 | 平均监控项/主机 | 平均间隔 | 小计监控项 | NVPS |
| --- | --- | --- | --- | --- | --- |
| 云端主机 | 300 | 180 | 60 s | 54,000 | 900 |
| K8s 工作负载 | 500（Pod 逻辑） | 25 | 60 s | 12,500 | 208 |
| 中间件与数据库 | 60 | 220 | 60 s | 13,200 | 220 |
| PACS 微服务实例 | 120 | 90 | 60 s | 10,800 | 180 |
| 院内网关 | 200 | 260 | 60 s | 52,000 | 867 |
| 影像设备 | 1,500 | 8 | 120 s | 12,000 | 100 |
| 网络设备 | 300 | 150 | 60 s | 45,000 | 750 |
| 链路探测 | 300 | 6 | 30 s | 1,800 | 60 |
| DICOM 拨测 | 220 | 14 | 60~300 s | 3,080 | 30 |
| 租户/链路虚拟主机 | 110 | 60 | 60 s | 6,600 | 110 |
| Zabbix 自监控 | 25 | 120 | 60 s | 3,000 | 50 |
| **合计** | **≈ 3,635** | — | — | **≈ 214,000** | **≈ 3,475** |

峰值按均值 1.6 倍估算 ≈ **5,560 NVPS**，日新值数约 **3.0 亿条**。据此进行第 7、11 章的存储与硬件规划，并预留 1 倍增长空间（设计上限 **8,000 NVPS**）。

---

# 7. 数据存储与生命周期管理

## 7.1 数据库设计

| 项目 | 方案 |
| --- | --- |
| 数据库 | PostgreSQL 16 + TimescaleDB（社区版，支持压缩） |
| 超表 | `history`、`history_uint`、`history_str`、`history_text`、`history_log`、`trends`、`trends_uint` 转为 hypertable |
| Chunk 间隔 | history 类：**1 天**；trends 类：**7 天**（保证单 chunk 在 25% 内存以内） |
| 压缩策略 | history 超过 **2 天**的 chunk 自动压缩；trends 超过 **14 天**自动压缩 |
| 压缩分段键 | `segmentby = itemid`，`orderby = clock DESC`（Zabbix 官方推荐，压缩比 5~15×） |
| 清理方式 | Zabbix 前端开启 "Override item history/trend period"，由 TimescaleDB `drop_chunks` 删除，**禁用逐行 Housekeeping DELETE** |
| 表空间 | history/trends 独立表空间挂载高性能 SSD；配置表可与之分离 |
| 连接 | Server 使用连接池（PgBouncer，transaction 模式，仅前端与 API 走池，Server 直连） |

**关键参数**（详见附录 D）：`shared_buffers = 25% RAM`、`effective_cache_size = 70% RAM`、`work_mem = 32MB`、`maintenance_work_mem = 2GB`、`max_wal_size = 32GB`、`checkpoint_timeout = 15min`、`synchronous_commit = on`（同步备）、`autovacuum_vacuum_cost_limit = 2000`。

## 7.2 数据保留策略（分级）

| 数据类别 | 示例 | history（明细） | trends（小时聚合） | 理由 |
| --- | --- | --- | --- | --- |
| 一级：业务 SLI | 接收成功率、TTFI、归档延迟、拨测结果 | **90 天** | **25 个月** | 需支撑季度/年度 SLA 复盘与合同举证 |
| 二级：核心资源 | CPU、内存、磁盘、网络、DB、队列 | 30 天 | 13 个月 | 容量规划需同比 |
| 三级：一般指标 | 进程数、连接数、次要中间件 | 14 天 | 13 个月 | 降低存储成本 |
| 四级：高频探测 | ICMP 30 s 探测 | 7 天 | 13 个月 | 数据量大、明细价值低 |
| 五级：状态/配置 | 版本号、型号、证书信息（文本） | 30 天 | 不适用（文本无 trends） | 文本不参与趋势 |
| 六级：日志类 | `log[]`/`logrt[]` | **7 天** | 不适用 | 明细在 ELK，Zabbix 只留计数 |

> 保留期在模板中通过宏 `{$HIST.TIER1}`、`{$TREND.TIER1}` 等统一配置，禁止逐项手工设置。

## 7.3 容量估算

**公式**：

```
history 日增字节 ≈ NVPS × 86400 × 单行字节数(≈100B) ÷ 压缩比
trends 日增字节 ≈ 监控项数 × 24 × 单行字节数(≈60B) ÷ 压缩比
总容量 ≈ Σ(各级保留天数 × 对应日增) × 1.3（索引与冗余） + 配置库
```

**三档规模测算**（压缩比按 8× 保守估计）：

| 规模 | 医院数 | 主机数 | 监控项 | 峰值 NVPS | history 日增（压缩后） | trends 年增 | 建议磁盘 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 小型（试点） | ≤ 20 | ~800 | ~50,000 | ~1,300 | ~1.4 GB | ~13 GB | 500 GB SSD |
| **中型（本方案基线）** | 100 | ~3,600 | ~214,000 | ~5,600 | ~3.8 GB | ~55 GB | **2 TB NVMe** |
| 大型 | 300 | ~10,000 | ~600,000 | ~15,000 | ~10.5 GB | ~155 GB | 6 TB NVMe + 读写分离 |

中型规模明细：history 保留混合（按分级加权约 25 天）≈ 95 GB；trends 25 个月 ≈ 115 GB；配置库与事件表 ≈ 40 GB；索引与冗余 ×1.3 ≈ 325 GB；WAL 与备份空间 ≈ 200 GB。**总计约 550 GB，规划 2 TB 留足 2~3 年增长余量。**

## 7.4 事件与告警数据

| 表 | 保留策略 |
| --- | --- |
| `events` / `problem` | Housekeeping 保留 **365 天**（合规审计要求 ≥ 180 天） |
| `alerts`（通知记录） | 365 天 |
| `auditlog` | **730 天**（等保要求，且需定期归档到独立存储） |
| `service_alarms`（SLA） | 730 天 |

## 7.5 备份与恢复

| 场景 | 恢复动作 | 目标 RTO |
| --- | --- | --- |
| 误删主机/模板 | 从 Git 拉取 YAML，`configuration.import` 回滚 | ≤ 15 min |
| 数据库损坏 | 基础备份 + WAL 恢复到时间点（PITR） | ≤ 2 h |
| Server 节点故障 | HA 自动切换，无需人工 | ≤ 1 min |
| 整机房故障 | 异地冷备拉起 + 最近备份恢复 | ≤ 4 h |
| Grafana 配置丢失 | Git 中 Dashboard JSON 批量导入 | ≤ 15 min |

**每月执行一次恢复演练**并记录结果，未演练的备份视为无效备份。

## 7.6 长周期数据外置（可选）

对于运营分析类需求（年度检查量趋势、租户增长模型），从 `trends` 表按日增量同步至数据仓库（ClickHouse / Doris），Zabbix 侧只保留 25 个月，避免监控库承担 OLAP 负载。同步任务通过 Zabbix API `trend.get` 或直接读取只读副本实现。

---

# 8. 告警与事件管理

## 8.1 告警设计三原则

1. **有效**：每条告警都对应真实的业务风险 —— 不产生"资源抖动但业务无损"的告警（降级为待办）。
2. **可执行**：每条告警必须携带 `runbook` 标签与处置首步建议，值班员看到即知怎么做。
3. **有主人**：每条告警必须有 `owner` 标签，无主人的告警不允许上线。

## 8.2 严重级别定义

| Zabbix 级别 | 内部等级 | 定义 | 响应时效 | 通知方式 | 典型场景 |
| --- | --- | --- | --- | --- | --- |
| Disaster（5） | **P1** | 多租户业务中断或数据完整性受损 | 5 min 响应，30 min 恢复 | 电话 + 短信 + 企微 + 值班群 @所有人 | 云端 DICOM 服务不可用、存储集群 ERR、去标识失败、影像丢失 |
| High（4） | **P2** | 单租户业务中断，或核心 SLI 跌破 SLO | 10 min 响应，1 h 恢复 | 短信 + 企微 | 某院区离线、接收成功率 < 99.5%、归档积压 |
| Average（3） | **P3** | 业务降级但可用 | 30 min 响应，4 h 恢复 | 企微 | TTFI 劣化、缓存命中率下降、队列缓慢增长 |
| Warning（2） | **P4** | 资源风险，尚未影响业务 | 工作时间处理 | 企微群（不 @） | 磁盘 80%、链路丢包 1%、GC 频繁 |
| Information（1） | **P5** | 事件记录 | 无需响应 | 仅记录，进大屏计数 | 服务重启、配置变更、发版 |

**级别与 `impact` 标签联动**：同一触发器可通过表达式判断影响面动态选择模板；实践中更简洁的做法是"**共享组件的触发器一律 ≥ High，单租户组件的触发器 ≤ Average**"，由主机所属组决定。

## 8.3 触发器表达式模式库

| 模式 | 适用 | 表达式示例 |
| --- | --- | --- |
| 静态阈值 + 持续时间 | 资源类 | `min(/HOST/system.cpu.util,10m)>90` |
| 多次采样确认（去抖） | 拨测类 | `count(/HOST/pacs.dicom.cecho.status,#3,"eq","0")>=2` |
| 比率跌破 | SLI | `avg(/HOST/pacs.ingest.success_rate,5m)<99.5` |
| 分位数超限 | 体验类 | `avg(/HOST/pacs.view.ttfi.p95,10m)>{$PACS.TTFI.WARN}` |
| 无数据（静默故障） | 埋点/推送 | `nodata(/HOST/pacs.archive.delay,10m)=1` |
| 时段化（工作时段才告警） | 业务量类 | `avg(/HOST/pacs.ingest.instance.rate,10m)<{$PACS.INGEST.RATE.MIN} and dayofweek()<6 and time()>080000 and time()<180000` |
| 同比基线（抗周末/夜间波动） | 业务量类 | `avg(/HOST/pacs.ingest.study.rate,1h)<0.4*baselinewma(/HOST/pacs.ingest.study.rate,1h:now/h,"d",7)` |
| 环比突变 | 错误类 | `avg(/HOST/pacs.api.error_rate,5m)>3*trendavg(/HOST/pacs.api.error_rate,1h:now/h-1h)+0.5` |
| 容量预测 | 存储/带宽 | `timeleft(/HOST/vfs.fs.dependent.size[/data,used],1h,{$DISK.LIMIT})<14d` |
| 增长趋势 | 积压类 | `min(/HOST/pacs.ingest.queue.depth,15m)>100 and (last(/HOST/pacs.ingest.queue.depth)-min(/HOST/pacs.ingest.queue.depth,30m))>50` |
| 年龄型（最老任务） | 队列 | `last(/HOST/pacs.archive.pending.oldest_age)>1800` |
| 状态变化 | 集群健康 | `last(/HOST/ceph.health)<>0` |
| 计数增量 | 失败数 | `sum(/HOST/pacs.ingest.instance.failed,5m)>10` |
| 复合条件（业务 + 资源） | 根因收敛 | `avg(/HOST/pacs.view.ttfi.p95,10m)>3 and avg(/HOST/pacs.view.cache_hit,10m)<50` |
| 监控项不可用 | 采集自身 | `nodata(/HOST/pacs.biz.raw,5m)=1 or last(/HOST/zabbix[host,agent,available])=0` |

**恢复表达式（Recovery expression）规范**：所有比率/时延类触发器必须设置独立恢复表达式，形成"迟滞区间"防抖，例如告警 `>3s`、恢复 `<2.5s`，恢复条件持续 10 min。

## 8.4 告警降噪与收敛

```mermaid
flowchart TB
    A[触发器命中] --> B{是否在维护窗口?}
    B -- 是 --> S1[抑制并记录]
    B -- 否 --> C{依赖的上游触发器<br/>是否已 PROBLEM?}
    C -- 是 --> S2[抑制：只报根因]
    C -- 否 --> D{事件关联规则<br/>可归并为 Symptom?}
    D -- 是 --> S3[挂到 Cause 事件下折叠展示]
    D -- 否 --> E{同标签事件<br/>5 分钟内已通知?}
    E -- 是 --> S4[合并计数，不重复通知]
    E -- 否 --> F[生成告警并进入动作流]
```

| 手段 | 配置要点 | 收敛效果 |
| --- | --- | --- |
| 触发器依赖 | "服务不可用"依赖"主机不可达"依赖"链路中断"；院内所有告警依赖"该院区链路中断" | 一次断网从 200+ 条降为 1 条 |
| 维护窗口 | 变更前通过 API 自动创建 maintenance（与发布流水线打通），支持"数据仍采集但不告警" | 发布期零噪声 |
| Cause / Symptom | 通过事件关联规则把同一主机组、同一 `app` 标签的次生事件标记为 symptom | 问题列表只显示根因 |
| 时间迟滞 | 使用 `min()/avg()/count()` 而非 `last()`；恢复表达式设迟滞 | 抖动类告警减少 80% |
| 时段化 | 业务量类告警仅在工作时段生效；夜间只保留 P1/P2 | 夜间通知量下降 70% |
| 分级通知 | P4 只进群不打扰，P1/P2 才电话 | 值班疲劳显著缓解 |
| 手动关闭 + 自动关闭 | 允许手动关闭的触发器需明确标记；一次性事件配置"OK 事件生成：无" | 避免僵尸告警 |

## 8.5 动作与升级流程

```mermaid
flowchart LR
    P[PROBLEM 事件] --> A1{severity?}
    A1 -- P1/P2 --> E0["立即：值班群 @ + 短信"]
    A1 -- P3 --> E0b[值班群消息]
    A1 -- P4 --> E0c[仅企微群/工单]
    E0 --> W1[5 min 未确认?]
    W1 -- 是 --> E1[电话值班工程师 + 抄送主管]
    E1 --> W2[15 min 未确认?]
    W2 -- 是 --> E2[电话运维经理 + 拉起应急群]
    E2 --> W3[30 min 未恢复?]
    W3 -- 是 --> E3[通知产品负责人 + 启动客户沟通预案]
    P --> AR{命中自愈白名单?}
    AR -- 是 --> RC[执行自愈脚本 → 结果回写事件]
```

| 升级级别 | 触发条件 | 通知对象 | 通道 |
| --- | --- | --- | --- |
| L0 | 事件产生 | 值班群 | 企微/钉钉 |
| L1 | 5 min 未 ACK（P1/P2） | 值班工程师 | 短信 + 电话 |
| L2 | 15 min 未 ACK | 运维主管 | 电话 |
| L3 | 30 min 未恢复 | 运维经理 + 产品负责人 | 电话 + 应急群 |
| L4 | 60 min 未恢复且影响 > 5 家医院 | 部门总监 + 启动重大故障流程 | 电话 + 邮件通报 |

**升级抑制**：事件被 ACK 或进入"已处理"状态后停止升级；恢复后自动发送恢复通知并附带故障持续时长。

## 8.6 通知消息模板

企业微信/钉钉消息模板（Zabbix Action 中配置）：

```
【{EVENT.SEVERITY}】{HOST.NAME} — {EVENT.NAME}

医院/租户：{EVENT.TAGS.tenant}（{EVENT.TAGS.hospital_name}）
影响范围：{EVENT.TAGS.impact}     业务域：{EVENT.TAGS.service}
发生时间：{EVENT.DATE} {EVENT.TIME}（已持续 {EVENT.AGE}）
当前取值：{ITEM.NAME} = {ITEM.LASTVALUE1}
触发条件：{TRIGGER.EXPRESSION}

处置手册：https://ops.example.com/runbook/{EVENT.TAGS.runbook}
监控大屏：https://grafana.example.com/d/pacs-overview?var_tenant={EVENT.TAGS.tenant}
事件详情：{$ZABBIX.URL}/tr_events.php?triggerid={TRIGGER.ID}&eventid={EVENT.ID}
责任小组：{EVENT.TAGS.owner}     事件编号：{EVENT.ID}
```

**规范**：
- 消息中**严禁**出现患者相关字段；触发器名称与监控项名称评审时须检查；
- 恢复通知使用独立模板，突出"恢复用时"与"是否自愈"；
- 更新通知（ACK/评论）单独模板，避免与新告警混淆。

## 8.7 告警自愈

| 场景 | 自愈动作 | 安全约束 |
| --- | --- | --- |
| 临时目录写满（非影像盘） | 清理 7 天前临时文件 | 目录白名单，只删匹配模式的文件 |
| 无状态微服务假死（健康检查失败 + 端口在） | 重启容器/Pod | 单实例每小时最多 1 次；重启前先 dump 线程栈 |
| 单个消费者 Lag 堆积且实例存活 | 触发消费者重平衡 | 每天最多 3 次，超过则升级人工 |
| Agent 掉线 | 远程拉起 Agent 服务 | 仅限 Agent 进程 |
| 拨测超时导致误报 | 自动降频重测确认 | 内置于拨测脚本 |
| **影像数据相关（归档/去标识/存储）** | **禁止自愈** | 涉及数据一致性与合规，必须人工介入 |

**实现**：Zabbix Action → Remote command（Script 类型，`Execute on: Zabbix agent/server (proxy)`）或 Webhook 调用运维平台作业接口；**所有自愈动作必须幂等、有次数上限、执行结果回写事件评论**，并纳入审计日志。

## 8.8 与 ITSM / 值班平台集成

| 集成点 | 方向 | 实现 |
| --- | --- | --- |
| 自动建单 | Zabbix → ITSM | P1/P2 事件触发 Webhook 创建工单，工单号回写为事件 tag `ticket` |
| 状态同步 | ITSM → Zabbix | 工单处理进展通过 API `event.acknowledge` 写入事件评论 |
| 自动关单 | Zabbix → ITSM | 事件恢复后 Webhook 关闭工单并写入恢复时长 |
| 值班排班 | 排班系统 → Zabbix | 定时同步当前值班人到 Zabbix 用户组，通知精准送达 |
| 故障复盘 | Zabbix → 知识库 | P1 故障自动生成复盘模板（时间线由事件与 ACK 记录生成） |

## 8.9 告警质量度量与治理

| 度量指标 | 计算方式 | 目标 | 复盘周期 |
| --- | --- | --- | --- |
| 告警总量 | 月度 PROBLEM 事件数 | 环比不增长 | 月 |
| 误报率 | 标记为"误报"的事件 / 总事件 | ≤ 5% | 月 |
| 漏报数 | 用户投诉但无告警的故障数 | 0 | 月 |
| 告警收敛比 | 事件数 / 故障数 | ≤ 5:1 | 月 |
| Top10 噪声触发器 | 按触发次数排序 | 每月至少治理 3 条 | 月 |
| 自动恢复率 | 自动恢复事件 / 总事件 | ≥ 60% | 月 |
| 无人 ACK 率 | 未 ACK 的 P1/P2 / P1/P2 总数 | ≤ 2% | 周 |
| Runbook 覆盖率 | 带 runbook 标签的触发器占比 | 100%（P1/P2） | 季 |

**治理机制**：设立"告警看板"（大屏 D7），每月运维例会输出《告警治理清单》，对 Top 噪声触发器执行"改阈值 / 加依赖 / 降级 / 下线"四选一，并记录决策。

---

# 9. 可视化设计

> 本章是"可视化监控功能模块"的核心。完整的面板级设计规格（每个面板的数据源、查询、阈值、交互）见 [附录 C](appendix/C-可视化大屏设计规格.md)。

## 9.1 可视化设计原则

| 原则 | 具体要求 |
| --- | --- |
| **5 秒原则** | 值班员站在大屏前 5 秒内必须能回答三个问题：现在有没有事？影响哪些医院？该找谁？ |
| **三次点击下钻** | 从总览到根因监控项不超过 3 次点击，链路预先配置（Dashboard 广播 / Grafana Data link） |
| **业务在上、资源在下** | 屏幕上半部分永远是业务 SLI 与影响面，资源指标居下 |
| **异常优先** | 正常状态低饱和度呈现，异常用高对比色 + 面积/位置强调；避免"满屏花花绿绿" |
| **少即是多** | 单屏面板 ≤ 12 个；一个面板只回答一个问题；禁止把 50 条曲线堆在一张图 |
| **颜色语义统一** | 绿=正常，黄=警告(P4)，橙=严重(P3/P2)，红=灾难(P1)，灰=无数据/维护中；**红绿色盲友好**：颜色必须与图标/文字状态双编码 |
| **数字有基线** | 关键数字必须带同比/环比或阈值参考线，孤立数字无意义 |
| **时区与刷新明确** | 每屏右上角显示数据时间与刷新间隔，避免看到"冻结的旧数据"而不自知 |
| **无数据显性化** | 采集中断必须显示为灰色"无数据"，**绝不显示为 0 或绿色** |

## 9.2 可视化视图分层

```mermaid
flowchart TB
    V1["L1 全局运营总览 D1<br/>SLA · 影响面 · 告警 · 吞吐"]
    V2["L2 主题专题屏 D2~D8<br/>接收链路 · 调阅体验 · 存储容量 · 设备 · 应用 · 基础设施 · 告警治理"]
    V3["L3 对象视图<br/>租户视图 / 主机视图 / 服务视图"]
    V4["L4 明细视图<br/>监控项历史图 · 事件详情 · 日志/链路跳转"]
    V1 -->|点击 SLI/医院/告警| V2
    V2 -->|点击对象| V3
    V3 -->|点击指标| V4
    V4 -.->|外链| EXT["ELK 日志 · SkyWalking 链路 · ITSM 工单"]
```

## 9.3 角色—视图矩阵

| 视图 | NOC 值班 | SRE | 研发 | 交付 | 医院 IT | 运营 | 管理层 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| D1 全局运营总览 | ●主用 | ● | ○ | ○ | — | ● | ●主用 |
| D2 影像接收链路 | ● | ●主用 | ● | ● | — | ○ | — |
| D3 影像调阅体验 | ● | ●主用 | ●主用 | ● | ○ | ○ | — |
| D4 存储容量与预测 | ○ | ● | — | ○ | — | ●主用 | ○ |
| D5 租户（医院）视图 | ● | ● | ○ | ●主用 | ●受限主用 | ● | ○ |
| D6 应用与中间件健康 | ○ | ●主用 | ●主用 | — | — | — | — |
| D7 告警与值班看板 | ●主用 | ● | ○ | ○ | — | ○ | ○ |
| D8 影像设备与院内链路 | ● | ● | — | ●主用 | ● | — | — |
| D9 基础设施资源 | ○ | ●主用 | ○ | — | — | ○ | — |
| D10 监控自监控 | ○ | ●主用 | — | — | — | — | — |

（● 常用 / ○ 偶尔 / — 无权限或不适用）

## 9.4 Zabbix 原生 Dashboard 与 Grafana 的分工

| 能力 | Zabbix 原生 | Grafana | 本方案选择 |
| --- | --- | --- | --- |
| 问题列表 / 告警确认 | ✅ 原生，可 ACK | 只读 | **Zabbix** |
| 拓扑图（Map）与故障染色 | ✅ | 需插件且弱 | **Zabbix** |
| SLA 报表 | ✅ Services/SLA 报表 | 需自建 | **Zabbix** |
| 蜂窝图 / 仪表盘 / TopN | ✅ Honeycomb/Gauge/Top hosts | ✅ 更丰富 | 两者按屏选择 |
| 多数据源混合（Zabbix + PG + Loki） | ❌ | ✅ | **Grafana** |
| 复杂变量与联动过滤 | 有限（Dashboard 广播） | ✅ 强 | **Grafana** |
| 大屏美观度与 TV 模式 | 中（Kiosk） | ✅ 强 | **Grafana** |
| 权限与租户隔离 | ✅ 与监控权限一致 | 需 Org/Team 映射 | 租户自助 → **Zabbix 受限视图** 或 Grafana Org |

**结论**：**D1、D2、D3、D4、D5、D8** 采用 Grafana（对外/对上、强调美观与联动）；**D6、D7、D9、D10 与拓扑、SLA 报表**采用 Zabbix 原生（贴近排障与告警闭环）。统一从运维门户单点进入，用户无感知切换。

## 9.5 大屏详细设计

### D1 · 全局运营总览（NOC 主屏，1920×1080 / 4K 值班墙）

```
┌──────────────────────────────────────────────────────────────────────────────┐
│ 云PACS 运行总览            数据时间 2026-08-30 14:22:05   刷新 30s   [轮播 ▶] │
├───────────────┬───────────────┬───────────────┬───────────────┬──────────────┤
│ 平台可用性     │ 影像接收成功率 │ 调阅可用性     │ 归档完成率     │ 在线医院      │
│  99.97% ▲     │  99.94% ▼     │  99.99% ●     │  99.98% ●     │  98 / 100    │
│ (SLO 99.9)    │ (SLO 99.9)    │ (SLO 99.95)   │ (SLO 99.95)   │  2 家离线 ⚠  │
├───────────────┴───────────────┴───────┬───────┴───────────────┴──────────────┤
│ 医院健康度蜂窝图（100 家，色=最高告警级别）│ 当前告警（按级别，可 ACK 跳转）      │
│ ▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨                  │ P1 1 条  P2 3 条  P3 12 条  P4 47 条 │
│ ▨▨▨▨▩▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨   点击→D5 租户视图 │ ─────────────────────────────────── │
│ ▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▤▨▨▨▨                  │ 🔴 云端WADO错误率3.2% 影响全部租户 8m│
│ ▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨                  │ 🟠 XX医院链路中断 15m               │
│ ▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨▨                  │ 🟠 归档队列积压 1200 12m            │
├──────────────────────────────┬─────────┴───────────────────────────────────┬─┤
│ 影像吞吐（Instance/min，24h） │ 关键链路时延分位（P50/P95）                  │ │
│  ╭─╮   ╭──╮                  │ 接收 38s/96s  归档 42s/180s  首图 0.6s/1.8s │ │
│  ╯ ╰───╯  ╰──╮   ╭─          │ ────────────────────────────────────────── │ │
│              ╰───╯           │ 各阶段瀑布条形图（超阈值段标红）             │ │
├──────────────────────────────┴─────────────────────────────────────────────┴─┤
│ 医院地理分布（Geomap，点大小=检查量，色=健康度）│ 检查量 TOP10 医院 / 告警 TOP5 │
└──────────────────────────────────────────────────────────────────────────────┘
```

| 面板 | 类型 | 数据来源 | 交互 |
| --- | --- | --- | --- |
| 5 张 SLI 卡片 | Stat + 阈值着色 + Sparkline | 计算型 SLI 监控项（租户虚拟主机聚合） | 点击 → D2/D3/D4 对应专题 |
| 医院健康度蜂窝图 | Honeycomb / Grafana Statuspanel | 每租户虚拟主机 `pacs.tenant.health`（0~3 分级） | 点击 → D5（携带 `tenant` 变量） |
| 当前告警列表 | Zabbix Problems 面板 | `problem.get`，按 severity 排序 | 点击 → Zabbix 事件详情，可直接 ACK |
| 影像吞吐曲线 | Time series（24h，叠加上周同期虚线） | `pacs.ingest.instance.rate` 全局求和 | 框选时间 → 全屏联动 |
| 链路时延瀑布 | Bar gauge | 接收/归档/首图各分位 | 点击 → D2/D3 |
| 医院地理分布 | Geomap | 租户经纬度（主机 inventory）+ 健康度 | 点击点 → D5 |
| TOP 排行 | Table / Top hosts | 检查量、告警数排行 | 点击 → D5 |

### D2 · 影像接收与归档链路（漏斗 + 时延）

```
┌──────────────────────────────────────────────────────────────────────────────┐
│ 影像接收链路   租户:[全部▼] 院区:[全部▼] Modality:[全部▼]      近1小时 ▼ 30s │
├──────────────────────────────────────────────────────────────────────────────┤
│ 链路漏斗（近1h）                                                              │
│ 设备发送 128,430 → 网关接收 128,401(-29) → 上传云端 128,395(-6)              │
│   → 落盘 128,392(-3) → 去标识 128,392 → 归档 127,980(-412 处理中)            │
│   [各段流失点标红并可点击下钻到失败原因分布]                                  │
├───────────────────────────────┬──────────────────────────────────────────────┤
│ 接收速率与失败率（多租户堆叠）  │ 失败原因分布（饼图 + 表格）                   │
│                               │ 关联拒绝 42% / 超时 31% / 存储错误 18% ...    │
├───────────────────────────────┼──────────────────────────────────────────────┤
│ 归档延迟分位曲线 P50/P95/P99   │ 待归档积压与最老任务年龄（双轴）              │
├───────────────────────────────┼──────────────────────────────────────────────┤
│ 边缘上传积压 TOP10 医院（条形） │ Study 完整性异常清单（数量，无患者信息）      │
├───────────────────────────────┴──────────────────────────────────────────────┤
│ 各院区接收状态热力图（横轴时间 24h，纵轴医院，色=接收速率相对基线偏差）        │
└──────────────────────────────────────────────────────────────────────────────┘
```

> **热力图是发现"某医院悄悄停止推送"的最佳视觉手段** —— 一条横向变暗的行比 100 条告警更直观。

### D3 · 影像调阅体验

| 面板 | 说明 |
| --- | --- |
| TTFI 分位曲线（P50/P95/P99） | 按租户可切换，叠加 SLO 参考线 2 s |
| TTFI 分布直方图 | 观察长尾（P99 与 P95 差距大 → 缓存或大 Study 问题） |
| 调阅 QPS 与错误率 | WADO/QIDO/STOW 分接口 |
| 缓存命中率与预取成功率 | 双轴，与 TTFI 对照 |
| 慢调阅 TOP（按租户/按 Modality） | 表格，钻取到该租户 D5 |
| 阅片并发会话数 | 与容量水位线对照 |
| 端到端合成拨测结果 | 成功率 + 各步骤耗时瀑布 + 失败截图缩略图 |
| 移动端 vs PC 端体验对比 | 分组曲线 |

### D4 · 存储容量与增长预测

| 面板 | 说明 |
| --- | --- |
| 总容量水位（已用/总量/预留） | Gauge，分热/温/冷层 |
| 剩余可用天数预测 | Stat（基于 `timeleft()`），< 30 天变黄，< 14 天变红 |
| 近 90 天增长曲线 + 未来 90 天预测 | Time series + 预测虚线 |
| 各租户存储用量 TOP20 | 条形图，可切换"用量/增长率" |
| 单检查平均大小趋势（按 Modality） | 异常增长预示设备参数变更 |
| 冷热分层分布与迁移积压 | 堆叠面积 |
| 对象存储 API 成功率与延迟 | 曲线 |
| Ceph/存储集群健康与 OSD 状态 | 状态矩阵 |

### D5 · 租户（医院）视图 ★ 云 PACS 特有

```
┌──────────────────────────────────────────────────────────────────────────────┐
│ 医院视图  租户:[XX市第一人民医院 ▼]           近24小时 ▼      刷新 1m        │
├────────────┬────────────┬────────────┬────────────┬─────────────────────────┤
│ 本院SLA    │ 今日检查数  │ 存储用量    │ 在线设备    │ 链路质量                │
│ 99.96%     │ 1,284 ▲6%  │ 12.4TB/20TB│ 12/13 ⚠    │ 丢包0.1% 时延12ms       │
├────────────┴────────────┴────────────┴────────────┴─────────────────────────┤
│ 本院影像链路状态（拓扑：设备→网关→专线→云端接收→存储→调阅，故障段染色）        │
├──────────────────────────────┬───────────────────────────────────────────────┤
│ 接收速率与失败（24h）          │ 调阅 TTFI 与调阅量（24h）                      │
├──────────────────────────────┼───────────────────────────────────────────────┤
│ 设备清单与最近推送时间（表）    │ 本院当前与近7天告警（表，可 ACK）              │
├──────────────────────────────┴───────────────────────────────────────────────┤
│ 本月 SLA 达成趋势 + 故障时长明细（用于对客交付与续约举证）                     │
└──────────────────────────────────────────────────────────────────────────────┘
```

该屏同时用于**医院 IT 自助查看**（权限受限版本：隐藏其他租户变量、隐藏云端内部主机名与 IP、只读）。

### D6 · 应用与中间件健康（Zabbix 原生）

微服务矩阵（Honeycomb：每格一个服务实例，色=健康度）+ 接口成功率/时延 Top N + JVM 堆与 GC + 线程池与连接池水位 + Kafka 消费 Lag + DB 关键指标 + 近 24h 发版事件标记（Annotation）。

### D7 · 告警与值班看板（Zabbix 原生）

当前问题列表（分级分组） + 未 ACK 告警计时 + 24h 告警趋势 + Top10 噪声触发器 + 值班人员与升级状态 + 本月告警质量指标（误报率、收敛比、MTTR）。

### D8 · 影像设备与院内链路

设备在线矩阵（按医院分组，格=设备，色=状态） + 设备最近推送时长排行 + 各院区链路丢包/时延热力图 + 网关本地缓存水位 + MWL 查询成功率 + 设备推送失败 TOP。

### D9 · 基础设施资源

主机资源 TopN（CPU/内存/磁盘/IO） + 容量水位表 + K8s 集群概览（节点/Pod/重启/Pending） + 网络设备状态 + 硬件告警。

### D10 · 监控自监控（Zabbix 原生 + 官方模板）

Server 队列长度（`zabbix[queue,10m]`）、NVPS、各类缓存使用率（Value/History/Configuration cache）、预处理队列、Proxy 最后通信时间与未同步数据量、DB 大小与增长、Housekeeper 耗时、Poller 繁忙率。

> **自监控的红线**：`zabbix[queue,10m] > 1000` 或任一缓存使用率 > 80% 即告警 —— 监控系统自身过载会导致"全局静默"，这是最危险的故障模式。

## 9.6 拓扑图与地图

| 视图 | 实现 | 数据来源 |
| --- | --- | --- |
| 业务链路拓扑 | Zabbix Map（SVG 背景 + 元素绑定触发器，故障自动染色） | 触发器状态 |
| 院区拓扑 | 按租户自动生成（脚本调用 `map.create`，元素来自主机组） | CMDB + Zabbix API |
| 全国医院分布 | Geomap（主机 inventory 的经纬度字段） | CMDB 同步经纬度 |
| K8s 服务依赖 | Grafana Node Graph（可选，数据来自服务依赖表） | 配置表 |

**拓扑自动生成**：新医院纳管后由脚本自动生成"设备 → 网关 → 链路 → 云端"的标准拓扑图，避免手工画图不可维护。

## 9.7 服务树与 SLA 报表

```
根服务：云PACS平台（SLO 99.9%）
├── 影像接收服务（权重高）
│   ├── 租户 hosp-0001 接收   ← 由 tag: sli=SLI-01 and tenant=hosp-0001 的问题驱动
│   └── ...
├── 影像调阅服务
├── 影像归档服务
├── 集成接口服务（HL7/MWL）
└── 基础设施（作为上述服务的依赖）
```

| 配置项 | 说明 |
| --- | --- |
| 服务映射方式 | 通过**问题标签**（`sli`、`tenant`、`service`）自动映射，无需逐条挂触发器 |
| 状态计算规则 | 父服务状态取子服务最严重状态；关键子服务可设"权重/最少故障子服务数" |
| SLA 定义 | 每租户一个 SLA 对象：SLO 99.9%，计算周期"月"，排除维护窗口，服务时段可设为 7×24 或 8×12 |
| 报表输出 | Zabbix `SLA report` 页面 + 通过 `sla.getsli` API 导出到运营报表系统，每月 1 日自动推送医院 |
| 排除项 | 计划内变更窗口、医院侧网络故障（责任在院方时可标注，但仍统计以便沟通） |

## 9.8 自研运维门户集成

### 9.8.1 集成方式选型

| 方式 | 适用 | 优缺点 |
| --- | --- | --- |
| **iframe 嵌入**（Zabbix Kiosk / Grafana `kiosk=tv`） | 快速集成整屏 | 实现快；需解决 SSO 与 `X-Frame-Options`/CSP |
| **API 聚合（BFF）** | 门户首页卡片、移动端、自定义交互 | 灵活可控；需自研缓存与限流 |
| **Grafana 面板级嵌入**（Public/Snapshot 或授权 iframe） | 单个图表嵌入业务页面 | 粒度细；注意权限泄漏风险 |

推荐组合：**门户首页用 BFF 聚合卡片 + 专题页用 iframe 嵌整屏**。

### 9.8.2 BFF 聚合服务接口设计

| 接口 | 方法 | 说明 | 后端调用 | 缓存 |
| --- | --- | --- | --- | --- |
| `/api/mon/overview` | GET | 全局 SLI 卡片、告警计数、在线医院数 | `item.get` + `problem.get` | 15 s |
| `/api/mon/tenants` | GET | 租户健康度列表（蜂窝图数据源） | `host.get` + `item.get`（tag 过滤） | 30 s |
| `/api/mon/tenant/{id}` | GET | 单租户详情（SLI、设备、告警、用量） | 多次 `item.get`/`problem.get` 合并 | 30 s |
| `/api/mon/problems` | GET | 告警列表（支持租户/级别/时间过滤） | `problem.get` | 10 s |
| `/api/mon/problems/{eventid}/ack` | POST | 确认告警（带操作人审计） | `event.acknowledge` | 不缓存 |
| `/api/mon/metrics/history` | GET | 指标历史（用于自绘图表） | `history.get` / `trend.get` | 60 s |
| `/api/mon/sla?tenant=&period=` | GET | SLA 数据 | `sla.getsli` | 300 s |
| `/api/mon/topology/{tenant}` | GET | 院区拓扑与状态 | `map.get` + `problem.get` | 60 s |

**实现要点**：
1. **鉴权**：BFF 持有一个"只读 API Token"，前端携带门户 JWT，BFF 校验后按用户租户权限**二次过滤**结果，绝不把 Zabbix Token 下发给浏览器；
2. **性能**：`history.get` 必须带 `time_from/time_till` 与 `limit`，禁止无界查询；批量场景优先 `trend.get`；
3. **限流**：单用户 QPS ≤ 10，BFF 侧统一 Redis 缓存，避免大屏刷新打垮 Zabbix API；
4. **降级**：Zabbix API 不可用时返回上一份缓存并标记"数据陈旧"，前端明确展示，禁止静默展示旧数据。

### 9.8.3 API 调用示例

```bash
# 1. 获取 Token（推荐使用前端创建的长期 API Token，而非用户名密码登录）
curl -s -X POST https://zbx.example.com/api_jsonrpc.php \
  -H 'Content-Type: application/json-rpc' \
  -H 'Authorization: Bearer <API_TOKEN>' \
  -d '{
    "jsonrpc":"2.0","method":"problem.get","id":1,
    "params":{
      "output":["eventid","name","severity","clock","r_eventid"],
      "selectTags":"extend",
      "tags":[{"tag":"tenant","value":"hosp-0312","operator":"1"}],
      "severities":[3,4,5],
      "recent":false,"sortfield":["eventid"],"sortorder":"DESC","limit":100
    }}'
```

## 9.9 大屏运行规范

| 项目 | 规范 |
| --- | --- |
| 分辨率 | 主屏按 1920×1080 设计，4K 值班墙使用浏览器缩放 150%；面板使用相对布局 |
| 刷新频率 | D1/D7 30 s；D2/D3 1 min；D4/D9 5 min；避免 < 15 s 刷新压垮后端 |
| 轮播 | 值班墙轮播 D1(60s) → D2(30s) → D3(30s) → D8(30s)；有 P1/P2 告警时**自动锁定 D1 并高亮** |
| 展示模式 | Grafana `?kiosk&refresh=30s`；Zabbix Dashboard Kiosk 模式；浏览器全屏 + 自动登录只读账号 |
| 断网兜底 | 大屏机断网时页面显示醒目"数据已中断 X 分钟"遮罩，禁止展示历史残留画面 |
| 值班墙账号 | 专用只读账号，无 ACK/配置权限，密码定期轮换，会话不超时 |
| 变更管理 | 大屏 JSON 纳入 Git，变更需评审；生产大屏禁止直接在 UI 上编辑（编辑走开发环境 → 导出 → PR） |

## 9.10 移动端与推送

| 能力 | 实现 |
| --- | --- |
| 告警推送 | 企业微信/钉钉应用消息，含关键指标与一键跳转 |
| 移动查看 | 门户 H5 响应式页面（BFF 接口），提供 D1 精简版与告警列表 |
| 一键确认 | 消息卡片按钮 → 回调 BFF → `event.acknowledge`（需二次身份校验） |
| 值班交接 | 每日 08:30/20:30 自动推送"值班交接单"（未闭环告警、抑制中的告警、变更窗口） |

---

# 10. 多租户、权限与安全合规

## 10.1 多租户建模

| 维度 | 实现 |
| --- | --- |
| 主机组命名 | `T/{租户编码}/{层级}`，如 `T/hosp-0312/边缘网关`、`T/hosp-0312/设备`；共享资源用 `SHARED/{层级}` |
| 主机命名 | `{租户编码}-{角色}-{序号}`，如 `hosp0312-gw-01`；云端 `cloud-wado-03` |
| 标签 | 每主机必带 `tenant`、`hospital_name`、`region`、`scope`、`env`（见 5.3.2） |
| Proxy 归属 | 每租户绑定其院内 Proxy；云端资源绑定云端 Proxy Group |
| 租户虚拟主机 | `tenant-{编码}`，承载该租户聚合 SLI 与 SLA |
| 计费/用量归属 | 用量指标全部带 `tenant` 标签，便于与计费系统对账 |

## 10.2 角色与权限矩阵

| 角色 | Zabbix 用户角色 | 主机组权限 | 可用 UI | 关键限制 |
| --- | --- | --- | --- | --- |
| 超级管理员 | Super admin | 全部 RW | 全部 | ≤ 3 人，双人复核变更，操作全审计 |
| 监控管理员 | Admin | 全部 RW（除系统配置） | 配置/监控/报表 | 不可改用户与认证配置 |
| SRE / 值班 | Admin（受限角色） | 全部 RO + 事件 ACK | 监控/问题/大屏/报表 | 不可改模板与动作；可执行白名单远程命令 |
| 研发 | User | 本服务主机组 RO | 监控/问题 | 无远程命令、无配置权限 |
| 交付实施 | User | 所负责租户 RW（仅主机层） | 监控/问题/配置（受限） | 只能纳管、不能改模板 |
| **医院 IT（租户）** | User（受限 UI 角色） | 仅本租户主机组 RO | 仅 Dashboard + 本租户问题 + SLA 报表 | **屏蔽云端主机与内部 IP、屏蔽 API 写权限** |
| 只读大屏账号 | User（Kiosk 角色） | 大屏所需主机组 RO | 仅 Dashboard | 无导航、无 ACK |
| API 集成账号 | 按需最小化 | 按用途最小集 | 仅 API | 单独 Token，按用途分离（同步/BFF/CI 各一个） |

**租户隔离验证用例**（必须纳入验收）：以医院 A 账号登录，尝试通过 URL 直接访问医院 B 的 hostid / 大屏 / API，均须返回无权限。

## 10.3 通信与传输安全

| 链路 | 加密 | 认证 | 端口 |
| --- | --- | --- | --- |
| Agent ↔ Proxy | TLS PSK（每租户独立 PSK，256 位） | PSK Identity | 10050/10051 |
| Proxy ↔ Server | TLS 证书（内部 CA 签发）或 PSK | 证书 CN 校验 | 10051（Proxy 主动外连） |
| Sender ↔ Proxy | TLS PSK | 独立应用 PSK | 10051 |
| 浏览器 ↔ 前端/Grafana | HTTPS（TLS 1.2+，禁用弱套件） | SSO/OIDC + MFA（管理员强制） | 443 |
| Server ↔ DB | TLS | 证书 + 强口令 | 5432 |
| Webhook 出站 | HTTPS | 签名/Token | 443 |
| SNMP | 优先 v3 authPriv | USM 用户 | 161 |

**密钥管理**：PSK 与 API Token 存放于密钥管理系统（Vault），Zabbix 中使用 **Vault 宏**（`{$X:secret}`）引用而非明文；轮换周期 90 天，轮换过程灰度执行。

## 10.4 医疗数据合规红线（本方案最高优先级约束）

云 PACS 承载患者影像数据，监控系统一旦"顺手"采集了业务数据，即构成重大合规事故。

### 10.4.1 禁采清单（Hard No）

| 类别 | 具体字段 | 说明 |
| --- | --- | --- |
| 患者标识 | 姓名、拼音、患者 ID、住院号、门诊号、身份证号、手机号、住址、生日 | 任何形式（含哈希前的原文）均禁止进入监控链路 |
| 检查标识 | Accession Number、Study/Series/SOP Instance UID | UID 可回溯至具体患者，**禁止入库**；如需定位，使用不可逆哈希前 8 位 |
| 影像内容 | 任何 DICOM 像素数据、缩略图、报告文本 | 拨测截图仅允许包含合成测试数据 |
| 诊断信息 | 报告内容、诊断结论、申请单描述 | — |
| 原始日志行 | 含上述字段的日志原文 | 只允许计数与已脱敏关键字 |

### 10.4.2 技术保障措施

| 环节 | 措施 |
| --- | --- |
| 埋点设计 | `/monitor/biz-metrics` 契约评审，**接口只返回聚合数字**；新增字段需安全评审签字 |
| 日志采集 | `logrt[]` 只做匹配计数（`skip` 模式），必要时预处理正则脱敏（6.7 示例）作为兜底 |
| 数据库采集 | 监控账号只授予聚合视图 `SELECT`，物理上无法读取患者表列 |
| 拨测数据 | 使用合成 DICOM 数据集与专用测试租户，物理隔离于生产数据 |
| 告警消息 | 消息模板固定字段，禁止使用 `{ITEM.VALUE}` 直出文本类监控项内容 |
| 大屏展示 | 展示"数量、比率、时长"，绝不展示单条检查记录 |
| 出站数据 | 企微/钉钉 Webhook 内容纳入合规审查；跨境传输一律禁止 |
| 自动化校验 | CI 检查模板 YAML 中是否存在高风险 Key（如 `patient`、`accession`、`studyuid`），命中则阻断合并 |

### 10.4.3 等保 2.0 三级相关要求映射

| 要求项 | 本方案落地 |
| --- | --- |
| 身份鉴别 | SSO + MFA（管理员），口令策略与失败锁定 |
| 访问控制 | 角色化最小权限、租户隔离、UI 元素级限制 |
| 安全审计 | Zabbix `auditlog` 保留 730 天，含配置变更、登录、远程命令、告警 ACK；日志异地备份 |
| 入侵防范 | 监控组件最小化安装、端口收敛、定期漏扫与补丁 |
| 数据完整性 | 传输全链路 TLS；影像一致性巡检指标（5.4.6） |
| 数据保密性 | 零 PHI 采集、密钥托管、传输加密 |
| 数据备份恢复 | 7.5 备份策略 + 每月恢复演练 |
| 个人信息保护 | 采集最小化原则贯彻，形成《监控数据字段清单》备查 |

---

# 11. 部署实施方案

## 11.1 服务器资源规划（中型规模：100 家医院 / 5,600 峰值 NVPS）

| 角色 | 数量 | 规格 | 磁盘 | 说明 |
| --- | --- | --- | --- | --- |
| Zabbix Server（HA 节点） | 2 | 16C / 32GB | 200 GB SSD | Active/Standby |
| PostgreSQL + TimescaleDB | 3（1 主 2 备） | 32C / 128GB | 2 TB NVMe（IOPS ≥ 50k） | Patroni 管理 |
| Zabbix Frontend | 2 | 8C / 16GB | 100 GB | Nginx + PHP-FPM，SLB 前置 |
| Zabbix Proxy（云端 Proxy Group） | 3 | 8C / 16GB | 200 GB SSD（本地 SQLite/PG 缓存） | 每节点承载 ~1,800 NVPS |
| Grafana | 2 | 4C / 8GB | 50 GB | 无状态 + 共享 DB |
| WebDriver 节点（合成拨测） | 2 | 8C / 16GB | 100 GB | Selenium/Chromium |
| 拨测执行节点（DICOM） | 与 Proxy 合并 | — | — | 脚本随 Proxy 部署 |
| 医院侧 Proxy | 每院 1（三甲 2） | 4C / 8GB | 200 GB SSD | 断网缓存 ≥ 24 h |
| Vault / 密钥（可选复用现有） | 2 | 4C / 8GB | 50 GB | PSK 与 Token 托管 |

## 11.2 端口与防火墙矩阵

| 源 | 目的 | 端口/协议 | 方向 | 说明 |
| --- | --- | --- | --- | --- |
| 院内 Agent | 院内 Proxy | 10051/TCP | 院内 | 主动模式上报 |
| 院内 Proxy | 云端 Server（VIP） | 10051/TCP | **出向** | 医院防火墙只需放行出向 |
| 云端 Agent/Sender | 云端 Proxy | 10051/TCP | 内网 | — |
| Server/Proxy | 被监控 SNMP 设备 | 161/UDP | 内网 | v3 优先 |
| Server/Proxy | IPMI BMC | 623/UDP | 管理网 | — |
| Server/Proxy | JMX（Java Gateway） | 10052/TCP、应用 JMX 端口 | 内网 | — |
| Server/Proxy | 被监控 HTTP 端点 | 80/443/自定义 | 内网 | — |
| 拨测节点 | DICOM SCP | 104 / 11112 等 | 内网/专线 | 按被测端配置 |
| Server/Proxy | PostgreSQL | 5432/TCP | 内网 | — |
| 用户浏览器 | Frontend / Grafana | 443/TCP | 办公网 | HTTPS |
| Server | 通知网关 / ITSM | 443/TCP | 出向 | Webhook |
| Server ↔ Server（HA） | DB 心跳 | 5432/TCP | 内网 | 通过 DB 选主，无独立心跳端口 |

## 11.3 医院侧 Proxy 部署规范

| 项目 | 规范 |
| --- | --- |
| 模式 | **主动模式**（`ProxyMode=0`），仅需出向 10051 |
| 本地缓存 | `ProxyLocalBuffer=24`（小时，保留副本）、`ProxyOfflineBuffer=72`（断网缓存 72 小时） |
| 本地库 | SQLite3（小院） / PostgreSQL（大院 > 500 监控项/秒） |
| 带宽占用 | 单院稳态 ≈ 20~80 kbps（压缩后），断网恢复时突发限速由 `DataSenderFrequency` 与批量大小控制 |
| 时间同步 | 必须配置 NTP，时钟偏差 > 60 s 触发告警（时间错乱会导致历史数据错位） |
| 安全 | 独立 PSK；主机加固；仅开放必要端口；纳入医院侧资产台账 |
| 交付 | Ansible 一键部署脚本 + 自动注册，实施人员无需手工配置监控项 |
| 双 Proxy | 三甲/区域中心医院部署 2 台组成 Proxy Group，实现院内采集高可用 |

## 11.4 关键调优参数

| 组件 | 参数 | 建议值（中型） | 说明 |
| --- | --- | --- | --- |
| Server | `StartPollers` | 100 | 被动检查轮询器 |
| Server | `StartPreprocessors` | 32 | 预处理线程（依赖项多时提高） |
| Server | `StartTrappers` | 30 | Trapper 与主动上报接收 |
| Server | `StartPingers` | 30 | ICMP 探测 |
| Server | `StartHistoryPollers` | 10 | 计算型/内部项 |
| Server | `CacheSize` | 2G | 配置缓存 |
| Server | `HistoryCacheSize` | 2G | 历史写入缓冲 |
| Server | `HistoryIndexCacheSize` | 512M | — |
| Server | `ValueCacheSize` | 4G | 触发器计算取值缓存（**触发器多时最关键**） |
| Server | `TrendCacheSize` | 256M | — |
| Server | `Timeout` | 10（7.0 起可按项覆盖） | — |
| Server | `HANodeName` / `NodeAddress` | 必填 | 启用原生 HA |
| Server | `HousekeepingFrequency` | 1（配合 TSDB 关闭 history 清理） | — |
| Proxy | `ProxyOfflineBuffer` | 72 | 断网缓存 |
| Proxy | `ConfigFrequency` / `ProxyConfigFrequency` | 60 | 配置同步 |
| Proxy | `DataSenderFrequency` | 1 | 数据上送频率 |
| Agent2 | `BufferSend` / `BufferSize` | 5 / 1000 | 批量上送 |
| PHP | `max_execution_time` / `memory_limit` | 600 / 512M | 大屏与报表 |
| PostgreSQL | 见 7.1 | — | — |

> 上线后以 D10 自监控数据为准持续调优：`zabbix[queue,10m]` 应长期 < 100；任一进程 busy 率 > 75% 即扩容对应线程数。

## 11.5 配置即代码（GitOps）

```mermaid
flowchart LR
    DEV[开发环境 Zabbix] -->|API 导出 YAML| GIT[(Git 仓库<br/>templates/ dashboards/ actions/)]
    GIT -->|Pull Request 评审| CI[CI 流水线]
    CI -->|校验：命名规范/PHI 关键字/语法| CHK{通过?}
    CHK -- 否 --> REJ[阻断合并]
    CHK -- 是 --> STG[预发环境导入验证]
    STG -->|人工确认| PRD[生产环境 configuration.import]
    PRD --> AUDIT[记录变更审计与回滚点]
```

| 纳管对象 | 存储形式 | 同步方式 |
| --- | --- | --- |
| 模板（items/triggers/LLD/宏） | YAML | `configuration.export/import` |
| 动作、媒介类型、升级策略 | YAML/JSON | API |
| Dashboard（Zabbix） | JSON | API |
| Dashboard（Grafana） | JSON | Grafana API / provisioning |
| 主机与租户 | **不入 Git**（来自 CMDB） | CMDB 同步服务 |
| Server/Proxy/Agent 配置 | Ansible 模板 | Ansible |

## 11.6 上线切换与回滚

| 阶段 | 动作 | 回滚方式 |
| --- | --- | --- |
| 并行运行 | 新旧监控并行 2 周，比对告警一致性 | 直接停用新告警动作 |
| 告警切流 | 先切 P4/P3 告警到新平台，观察 1 周；再切 P1/P2 | 恢复旧平台动作 |
| 大屏切换 | 值班墙先双屏并列展示 1 周 | 切回旧大屏 |
| 旧平台下线 | 数据归档后下线 | 保留只读实例 3 个月 |

---

# 12. 测试与验收

## 12.1 测试策略

| 测试类型 | 目标 | 方法 |
| --- | --- | --- |
| 功能测试 | 采集/告警/可视化/权限逐项验证 | 用例执行（附录 E） |
| 集成测试 | 与 CMDB/ITSM/通知渠道/Grafana 联通 | 端到端 |
| 性能测试 | 验证 NVPS 与大屏响应达标 | 压测工具 + 观察自监控 |
| 可靠性测试 | HA 切换、断网续传 | 故障注入 |
| 安全测试 | 权限越权、传输加密、PHI 泄漏扫描 | 渗透 + 数据抽样审计 |
| 验收测试 | 业务方按验收标准确认 | 联合评审 |

## 12.2 关键测试场景（摘要，完整用例见附录 E）

| 编号 | 场景 | 预期 |
| --- | --- | --- |
| TC-01 | 停止云端 DICOM SCP 服务 | 60 s 内产生 P1 告警；D1 大屏 SLI 变红；电话通知触达 |
| TC-02 | 拔掉某医院专线 | 90 s 内产生"院区离线"P2 告警，且该院其余 40+ 告警被依赖抑制（仅 1 条通知） |
| TC-03 | 恢复专线 | Proxy 自动回传缓存数据，历史曲线补齐无断点；告警自动恢复 |
| TC-04 | 影像盘写入至 86% | 触发影像盘专项 P1 阈值告警（Override 生效），普通盘同水位不告警 |
| TC-05 | 应用停止推送 biz-metrics | 5 min 内触发"埋点数据陈旧"告警（防静默故障） |
| TC-06 | 制造归档积压 1,000 条 | 触发积压告警，D2 漏斗显示流失段，下钻到失败原因分布 |
| TC-07 | 模拟某设备停推 3 小时（工作时段） | 触发设备无推送告警，D8 设备矩阵变色 |
| TC-08 | Zabbix Server 主节点宕机 | ≤ 60 s 备节点接管，采集恢复，无数据丢失 |
| TC-09 | 数据库主库故障 | Patroni 切换 ≤ 30 s，Server 自动重连 |
| TC-10 | 医院 A 账号访问医院 B 数据 | 全部拒绝（UI、URL、API 三种途径） |
| TC-11 | 8,000 NVPS 压力注入 | 队列 < 100，无数据丢失，大屏响应 < 3 s |
| TC-12 | PHI 泄漏抽样审计 | history/日志/告警消息中零命中患者字段 |
| TC-13 | 发布期维护窗口 | 窗口内不产生通知，窗口结束自动恢复告警 |
| TC-14 | 自愈动作执行 | 白名单场景自动修复且回写事件，超过次数上限则升级人工 |

## 12.3 验收标准

| 类别 | 验收指标 | 目标 |
| --- | --- | --- |
| 覆盖 | 核心资产纳管率 / 核心链路指标覆盖率 | 100% |
| 时效 | P1/P2 告警从故障发生到通知送达 | ≤ 60 s |
| 准确 | 误报率 / 漏报数（验收期 2 周） | ≤ 5% / 0 |
| 收敛 | 单次故障告警条数 | ≤ 5 |
| 性能 | 峰值 NVPS 承载 / 大屏首屏 | ≥ 8,000 / ≤ 3 s |
| 可用 | 监控平台可用性（验收期） | ≥ 99.9% |
| 可视化 | 交付大屏数量与角色覆盖 | ≥ 8 屏，覆盖 7 类角色 |
| 合规 | PHI 抽样审计命中 | 0 |
| 文档 | 方案、部署、Runbook、操作手册 | 齐套并通过评审 |

---

# 13. 运维与运营

## 13.1 日常运维

| 周期 | 事项 |
| --- | --- |
| 每日 | 查看 D10 自监控（队列、缓存、Proxy 延迟）；处理未闭环告警；值班交接单确认 |
| 每周 | 新增/下线资产核对；Top10 噪声触发器分析；备份成功率检查 |
| 每月 | 告警质量复盘（8.9）；SLA 报表出具与推送医院；容量趋势评审；恢复演练 |
| 每季 | 模板与阈值评审；PSK/Token 轮换；故障演练（混沌）；权限审计 |
| 每年 | 版本升级评估（跟随 LTS）；架构容量规划；等保测评配合 |

## 13.2 监控自监控要点

| 指标 | 阈值 | 含义 |
| --- | --- | --- |
| `zabbix[queue,10m]` | > 1000 严重 | 采集积压，存在采集能力不足或 Proxy 故障 |
| `zabbix[wcache,values,all]`（NVPS） | 趋势监控 | 容量规划依据 |
| `zabbix[wcache,history,pfree]` | < 25% 严重 | 历史写入缓存不足，DB 写入瓶颈 |
| `zabbix[rcache,buffer,pfree]` | < 25% 警告 | 配置缓存不足 |
| `zabbix[vcache,buffer,pfree]` | < 25% 严重 | 值缓存不足，触发器计算将读库 |
| `zabbix[preprocessing_queue]` | > 10000 严重 | 预处理线程不足 |
| `zabbix[process,<type>,avg,busy]` | > 75% 警告 | 对应进程需扩容 |
| `zabbix[proxy,<name>,lastaccess]` | > 300 s 严重 | Proxy 失联（可能是医院断网） |
| DB 大小与日增 | 超预期 30% | 保留策略或指标膨胀异常 |

## 13.3 变更与治理

| 变更类型 | 流程 |
| --- | --- |
| 新增模板/触发器 | Git PR → CI 校验 → 预发验证 → 生产导入 → 变更记录 |
| 阈值调整 | 需附最近 30 天数据分布与调整理由；P1/P2 阈值调整需主管审批 |
| 新增大屏 | 设计评审（是否重复、是否符合 9.1 原则）→ 开发 → 导出 JSON 入库 |
| 纳管新医院 | CMDB 建档 → 自动注册 → 校验清单（附录 E）→ 交付确认 |
| 下线资产 | 先禁用 30 天，确认无遗留后删除，历史数据按保留策略自然过期 |

## 13.4 持续优化闭环

```mermaid
flowchart LR
    P[Plan：季度监控目标<br/>覆盖率/降噪/新场景] --> D[Do：实施模板与大屏变更]
    D --> C[Check：月度告警质量与SLA复盘]
    C --> A[Act：治理清单闭环<br/>阈值/依赖/下线/新增]
    A --> P
```

**每次 P1 故障必须回答的三个问题**（写入复盘报告）：
1. 监控是否先于用户发现？若否，缺哪个指标？→ 形成新增监控项工单。
2. 告警是否指向了根因？若否，缺哪条依赖或关联？→ 形成降噪工单。
3. 大屏是否能在 1 分钟内呈现影响面？若否，缺哪个面板？→ 形成可视化工单。

---

# 14. 项目实施计划

## 14.1 阶段划分

```mermaid
gantt
    title 云PACS可视化监控建设计划（16 周）
    dateFormat YYYY-MM-DD
    axisFormat %m-%d
    section 一、设计与准备
    需求确认与方案评审        :a1, 2026-09-01, 10d
    环境与资源申请            :a2, after a1, 5d
    section 二、平台搭建
    Zabbix HA + DB 部署       :b1, after a2, 10d
    Grafana 与通知渠道打通    :b2, after b1, 5d
    基础模板与自动注册        :b3, after b1, 10d
    section 三、业务监控开发
    应用埋点契约与改造(研发)   :c1, after a1, 25d
    DICOM 拨测与业务模板      :c2, after b3, 15d
    LLD 与租户建模            :c3, after b3, 10d
    section 四、可视化与告警
    大屏 D1~D5 开发           :d1, after c2, 15d
    大屏 D6~D10 与拓扑/SLA    :d2, after d1, 10d
    告警规则与降噪策略        :d3, after c2, 15d
    section 五、试点与推广
    3 家医院试点              :e1, after d1, 15d
    压测与故障演练            :e2, after d2, 10d
    全量医院推广              :e3, after e1, 20d
    section 六、验收与交付
    验收测试与文档            :f1, after e3, 10d
    section 七、二期（详见附录 F）
    RUM 真实用户体验监控      :g1, after f1, 60d
    AI 异常检测与告警聚类     :g2, after f1, 90d
```

> **二期（RUM + AI 异常检测）** 总工期约 20 周、约 165 人天，两条线可并行至约 14 周，
> 完整设计、算法选型、隐私红线、上线三阶段与验收标准见
> [附录 F](appendix/F-二期RUM与AI异常检测设计.md)。二期不改动一期任何架构，
> 只在既有闭环上追加数据源与指标。

## 14.2 工作量估算

| 工作包 | 内容 | 人天 | 角色 |
| --- | --- | --- | --- |
| WBS-1 | 方案设计与评审 | 15 | 监控架构师 |
| WBS-2 | 平台部署（HA、DB、Proxy、Grafana） | 20 | SRE ×2 |
| WBS-3 | 基础与中间件模板 | 15 | SRE |
| WBS-4 | 应用埋点开发（PACS 各服务） | 40 | 后端研发 ×3 |
| WBS-5 | DICOM 拨测脚本与模板 | 15 | SRE + 影像研发 |
| WBS-6 | 业务指标建模与 LLD | 20 | 监控架构师 |
| WBS-7 | 告警规则与降噪 | 20 | SRE |
| WBS-8 | 大屏开发（10 屏） | 30 | 可视化工程师 |
| WBS-9 | BFF 与门户集成 | 20 | 前端 + 后端 |
| WBS-10 | CMDB/ITSM 集成 | 12 | SRE |
| WBS-11 | 测试、压测、演练 | 20 | 测试 + SRE |
| WBS-12 | 文档与培训 | 12 | 全员 |
| **合计** | — | **≈ 239 人天** | 峰值 6~8 人并行 |

## 14.3 RACI

| 事项 | 监控架构师 | SRE | 后端研发 | 可视化 | 产品 | 安全 |
| --- | --- | --- | --- | --- | --- | --- |
| 方案设计 | R/A | C | C | C | I | C |
| 平台部署 | A | R | I | I | I | C |
| 埋点契约 | A | C | R | I | C | C |
| 告警策略 | A | R | C | I | C | I |
| 大屏设计 | A | C | I | R | C | I |
| 合规审查 | C | C | C | I | I | R/A |
| 验收 | C | C | C | C | R/A | C |

## 14.4 交付物清单

| 交付物 | 形式 |
| --- | --- |
| 技术方案（本文） | Markdown / PDF |
| 指标字典、告警清单、大屏规格、调优参数、验收用例 | 附录 A~E |
| 二期设计（RUM 与 AI 异常检测） | 附录 F + `examples/rum/`、`examples/ai/` 参考实现 |
| Zabbix 模板包 | YAML（Git） |
| 拨测与采集脚本 | Python / JS（Git） |
| Grafana Dashboard | JSON（Git） |
| 部署手册与 Ansible 剧本 | Git |
| Runbook 处置手册 | 知识库（每个 P1/P2 触发器一篇） |
| 运维操作手册与培训材料 | 文档 + 录屏 |
| 验收报告与压测报告 | 文档 |

---

# 15. 风险管理

| 编号 | 风险 | 概率 | 影响 | 应对措施 | 责任人 |
| --- | --- | --- | --- | --- | --- |
| R1 | 研发资源紧张导致埋点延期，业务指标缺失 | 高 | 高 | 埋点契约提前 4 周冻结；一期先用 DB 聚合与日志兜底，二期切换埋点 | 产品/研发经理 |
| R2 | 医院侧网络不稳定造成误报与数据缺口 | 高 | 中 | Proxy 断网缓存 + 链路依赖抑制 + `nodata` 前置判断 | SRE |
| R3 | 拨测影响生产 DICOM 服务 | 中 | 高 | 专用 AE 与测试数据、限频、开关宏、灰度启用 | 监控架构师 |
| R4 | 监控数据触碰 PHI 引发合规事故 | 低 | **极高** | 禁采清单 + CI 关键字阻断 + 抽样审计 + 安全会签 | 安全负责人 |
| R5 | 指标膨胀导致数据库与成本失控 | 中 | 中 | 分级保留 + 压缩 + 季度指标评审下线无用项 | SRE |
| R6 | 告警噪声导致值班忽视真实告警 | 中 | 高 | 上线即执行降噪策略；月度治理机制；噪声 KPI 纳入考核 | 运维经理 |
| R7 | 大屏与实际排障脱节，沦为"面子工程" | 中 | 中 | 每屏必须绑定明确使用场景与角色；季度使用率统计，低使用率大屏下线 | 监控架构师 |
| R8 | Zabbix 单库写入瓶颈（规模翻倍时） | 中 | 高 | TimescaleDB 压缩 + 参数调优；预留读写分离与分库方案；提前容量预警 | DBA |
| R9 | 医院数量快速增长导致纳管跟不上 | 中 | 中 | 自动注册 + 模板化 + 一键交付脚本，纳管 ≤ 30 min | 交付经理 |
| R10 | 关键人员流失导致配置无人理解 | 中 | 中 | 配置即代码 + 文档化 + 双人备份机制 | 运维经理 |

---

# 16. 成本估算

| 项目 | 中型规模（100 家医院）年度估算 | 说明 |
| --- | --- | --- |
| 软件 License | **0** | Zabbix / Grafana / PostgreSQL / TimescaleDB 社区版均开源 |
| 云端计算资源 | 约 12 台虚机（合计 ~130 vCPU / 400 GB 内存） | 见 11.1 |
| 云端存储 | ~2 TB NVMe + 备份 1 TB | 见 7.3 |
| 医院侧 Proxy | 100~130 台（4C8G，可复用院内现有网关服务器） | 大部分场景可与 DICOM 网关合并部署 |
| 通知渠道 | 短信/电话按量计费（预估 3,000 条/月） | 严格分级可显著降低 |
| 人力 | 建设期 ≈ 239 人天；运营期 1.5 人 FTE | 见 14.2 |
| 可选商业支持 | Zabbix 官方支持合同（可选） | 大规模生产建议评估 |

**成本优化建议**：医院侧 Proxy 与 DICOM 网关合并部署可省 100+ 台机器；历史数据分级保留 + 压缩相比默认配置可降低约 70% 存储成本；严格的告警分级可将短信/电话费用降低 80%。

---

# 17. 参考资料

1. Zabbix 官方文档（7.0 LTS）：Server/Proxy/Agent 配置、监控项类型、预处理、触发器函数、API、Services & SLA、Dashboard 组件。
2. Zabbix 官方最佳实践：大规模部署与性能调优、HA 集群、Proxy Group。
3. TimescaleDB 官方文档：Hypertable、压缩策略、`drop_chunks`、与 Zabbix 集成指南。
4. Grafana 官方文档与 Zabbix 数据源插件（`alexanderzobnin-zabbix-app`）文档。
5. DICOM PS3.4 / PS3.7 / PS3.18（DIMSE 服务、状态码、DICOMweb RESTful 服务）。
6. IHE Radiology Technical Framework（SWF.b 调度工作流、PIR、XDS-I 等集成规范）。
7. HL7 v2.x 消息规范（ADT / ORM / ORU）与 MLLP 传输。
8. GB/T 22239-2019《信息安全技术 网络安全等级保护基本要求》（三级）。
9. 《中华人民共和国个人信息保护法》《数据安全法》及医疗健康数据相关管理办法。
10. Google SRE Book：SLI/SLO/SLA 定义方法与告警哲学（Alerting on SLOs）。
11. pynetdicom / pydicom 官方文档（拨测脚本实现依据）。

---

> **文档结束**。配套附录见 `docs/appendix/`，可运行示例见 `examples/`。
