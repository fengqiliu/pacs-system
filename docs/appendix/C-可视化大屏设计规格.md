# 附录 C · 可视化大屏设计规格

> 配套文档：[《云 PACS 可视化监控系统技术方案》](../云PACS可视化监控系统技术方案.md) 第 9 章
> 版本：V1.0

## C.1 视觉规范

### C.1.1 色彩语义

| 语义 | 色值 | 使用场景 | 双编码（色盲友好） |
| --- | --- | --- | --- |
| 正常 | `#3BA55D` | SLI 达标、状态 Up | ● 实心圆 / "正常" |
| 信息 | `#5B8FF9` | 中性数据、参考线 | ○ 空心圆 |
| 警告 P4 | `#F0B429` | 资源风险 | ▲ 三角 / "预警" |
| 严重 P3/P2 | `#E8792B` | 业务降级 | ◆ 菱形 / "严重" |
| 灾难 P1 | `#D64545` | 业务中断 | ■ 方块 + 闪烁 / "灾难" |
| 无数据 | `#9AA0A6` | 采集中断、维护中 | ▨ 斜纹 / "无数据" |
| 维护中 | `#7E57C2` | 维护窗口内 | ⛭ 图标 |
| 背景（暗色主题） | `#14161A` / 面板 `#1C1F26` | 值班墙常驻暗色 | — |
| 文本 | 主 `#E6E8EB` / 次 `#9AA0A6` | — | — |

### C.1.2 排版与栅格

| 项目 | 规范 |
| --- | --- |
| 栅格 | Grafana 24 列栅格；1 行 = 30px；面板最小宽度 4 列 |
| 标题 | 面板标题 ≤ 14 字，含单位；避免"XX 监控图"这类无信息标题 |
| 字号 | 大屏关键数字 48~72px；卡片标题 16px；表格 13px |
| 图例 | ≤ 6 条序列显示图例；> 6 条改为 TopN 表格 |
| 时间轴 | 统一右上角时间选择器；面板不单独设时间范围（除非明确标注） |
| 单位 | 时间 `s`/`ms` 自动换算；容量 `bytes(IEC)`；比率 `percent(0-100)` |
| 阈值线 | SLO 线用虚线 + 标注文字，必须可见 |
| 空值 | `null` 显示为断线并标注"无数据"，**禁止 connect nulls 或补 0** |

### C.1.3 通用变量（Grafana）

| 变量 | 类型 | 取值来源 | 说明 |
| --- | --- | --- | --- |
| `$tenant` | Query（多选 + All） | Zabbix 主机组 `T/*` 或标签 `tenant` | 租户过滤 |
| `$region` | Query | 主机标签 `region` | 地域过滤 |
| `$app` | Query | 主机标签 `app` | 服务过滤 |
| `$modality` | Custom | CT,MR,DR,US,MG,XA,CR,PT | 设备类型过滤 |
| `$env` | Custom | prod,gray | 环境 |
| `$interval` | Interval | 1m,5m,10m,1h | 聚合粒度 |
| `$slo_ttfi` | Constant | 2 | SLO 参考线 |

---

## C.2 D1 · 全局运营总览（Grafana）

**用途**：NOC 值班墙常驻首屏；管理层与运营查看整体健康。**刷新**：30s。**时间范围**：默认 6h。

| # | 面板 | 类型 | 位置(x,y,w,h) | 数据来源 | 阈值/着色 | 下钻 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 平台可用性 | Stat + Sparkline | 0,0,4,4 | `pacs.platform.availability`（租户虚拟主机聚合） | ≥99.9 绿 / ≥99.5 黄 / <99.5 红 | → D7 |
| 2 | 影像接收成功率 | Stat | 4,0,4,4 | `pacs.ingest.success_rate` 全局加权 | 同上（SLO 99.9） | → D2 |
| 3 | 调阅可用性 | Stat | 8,0,4,4 | `pacs.view.availability` | SLO 99.95 | → D3 |
| 4 | 归档完成率 | Stat | 12,0,4,4 | `pacs.archive.completion_rate` | SLO 99.95 | → D2 |
| 5 | 在线医院数 | Stat（x/y 形式） | 16,0,4,4 | `count(在线租户)` / 总租户 | 有离线即黄，>3 家离线红 | → D5 |
| 6 | 当前告警计数（分级） | Stat 组（4 格） | 20,0,4,4 | Zabbix `problem.get` 计数 | P1>0 红闪 | → D7 |
| 7 | 医院健康度蜂窝图 | Honeycomb / Statuspanel | 0,4,12,8 | 每租户 `pacs.tenant.health` | 0 绿 /1 黄 /2 橙 /3 红 / 无数据灰 | 点击 → D5（`$tenant` 传参） |
| 8 | 实时告警列表 | Zabbix Problems / Table | 12,4,12,8 | `problem.get`（severity≥3，按时间倒序，Top 15） | 行按级别着色 | 点击 → Zabbix 事件详情（可 ACK） |
| 9 | 影像吞吐（Instance/min） | Time series（含上周同期虚线） | 0,12,12,7 | `pacs.ingest.instance.rate` 全局求和 | 低于基线 40% 区域标红 | 框选 → 全屏联动 |
| 10 | 关键链路时延分位 | Bar gauge（横向） | 12,12,6,7 | 接收 P95 / 归档 P95 / 首图 P95 / 查询 P95 | 各自 SLO 着色 | → D2/D3 |
| 11 | 24h SLA 趋势 | Time series | 18,12,6,7 | 加权 SLI 逐 5 分钟 | SLO 虚线 | → SLA 报表 |
| 12 | 医院地理分布 | Geomap | 0,19,12,8 | 租户经纬度 + 健康度 + 检查量（点大小） | 健康度着色 | 点击 → D5 |
| 13 | 今日检查量 TOP10 医院 | Bar chart（横向） | 12,19,6,8 | `pacs.tenant.study.daily` | — | → D5 |
| 14 | 告警数 TOP5 医院 | Table | 18,19,6,8 | 按 `tenant` 标签聚合告警数 | 数量着色 | → D5 |

**特殊交互**：出现 P1 告警时，通过 Grafana Alert 或轮播控制脚本**锁定 D1 并全屏高亮面板 8**，同时值班墙播放提示音。

---

## C.3 D2 · 影像接收与归档链路（Grafana）

**刷新**：1m。**变量**：`$tenant`、`$modality`、`$interval`。

| # | 面板 | 类型 | 数据来源 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | 链路漏斗 | Bar chart（阶梯）/ 自定义 | 设备发送→网关接收→上传→落盘→去标识→归档 各阶段计数 | 每段显示流失数与流失率，>0.1% 标红 |
| 2 | 接收速率（按租户堆叠） | Time series（stacked） | `pacs.ingest.instance.rate` by `tenant` | Top10 + Others |
| 3 | 接收成功率 | Time series | `pacs.ingest.success_rate` | SLO 99.9 虚线 |
| 4 | 失败原因分布 | Pie + Table | `pacs.ingest.failed[*]` 各类求和 | 点击某类 → 过滤面板 5 |
| 5 | 失败明细（按医院/设备聚合计数） | Table | 失败计数 by `tenant`,`aet` | **仅计数，无患者信息** |
| 6 | 归档延迟分位 | Time series | P50/P95/P99 | 300s/900s 阈值线 |
| 7 | 待归档积压与最老年龄 | Time series（双 Y 轴） | `pacs.archive.pending`、`...oldest_age` | 年龄 1800s 阈值线 |
| 8 | 边缘上传积压 TOP10 | Bar chart | `pacs.edge.upload.backlog_bytes` by tenant | 点击 → D5 |
| 9 | 传输重试率 | Time series | `pacs.edge.upload.retry_rate` | 5% 阈值线 |
| 10 | Study 完整性异常数 | Stat + 趋势 | `pacs.ingest.incomplete_study` | >0 即红 |
| 11 | 各院区接收热力图 | Heatmap（Y=医院，X=时间） | 接收速率相对 7 日基线的比值 | 变暗=推送减少，**核心巡检视图** |
| 12 | Modality 分布 | Pie | 按 `$modality` 的 Instance 占比 | — |
| 13 | 单检查平均大小趋势 | Time series | `pacs.ingest.study.avgsize[{#MODALITY}]` | 偏离基线着色 |

---

## C.4 D3 · 影像调阅体验（Grafana）

| # | 面板 | 类型 | 数据来源 |
| --- | --- | --- | --- |
| 1 | TTFI P50/P95/P99 | Time series | `pacs.view.ttfi.*`，SLO 2s 虚线 |
| 2 | TTFI 分布直方图 | Histogram / Heatmap | TTFI 分桶（应用侧上报桶计数） |
| 3 | 调阅可用性 | Stat + Time series | `pacs.view.availability` |
| 4 | WADO QPS 与错误率 | Time series（双轴） | `pacs.view.wado.qps`、错误率 |
| 5 | 接口分解（WADO/QIDO/STOW） | Bar gauge | 各接口 P95 与错误率 |
| 6 | 缓存命中率 vs TTFI | Time series（双轴） | `pacs.view.cache_hit` + TTFI P95 |
| 7 | 预取成功率与提前量 | Time series | `pacs.view.prefetch.*` |
| 8 | 慢调阅 TOP（租户/设备类型） | Table | TTFI P95 排行 |
| 9 | 并发阅片会话 | Time series + 容量线 | `pacs.view.sessions.active` |
| 10 | 大 Study 调阅耗时 | Time series | `pacs.view.large_study.p95` |
| 11 | 端到端合成拨测 | Stat + 步骤瀑布 | `pacs.synthetic.*` 各步骤耗时 |
| 12 | 拨测失败截图 | Image panel / Table 链接 | `pacs.synthetic.screenshot`（仅测试数据） |
| 13 | 移动端 vs PC 成功率 | Time series | 分组对比 |

---

## C.5 D4 · 存储容量与增长预测（Grafana）

| # | 面板 | 类型 | 数据来源 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | 总容量水位 | Gauge | 已用/总量 | 85% 黄、90% 红 |
| 2 | 剩余可用天数 | Stat | `timeleft()` 计算项 | <30 黄、<14 红 |
| 3 | 90 天增长 + 90 天预测 | Time series + 预测线 | 历史 trends + 线性/指数拟合 | 预测区间用浅色带 |
| 4 | 分层容量分布 | Pie / Stacked area | 热/温/冷 | — |
| 5 | 租户用量 TOP20 | Bar chart（可切换用量/增长率） | `pacs.tenant.storage.used` | 点击 → D5 |
| 6 | 租户配额使用率 | Table + 进度条 | 用量/配额 | >90% 红 |
| 7 | 单检查平均大小（按 Modality） | Time series | — | 容量预测的关键输入 |
| 8 | 冷热迁移速率与积压 | Time series | — | — |
| 9 | 对象存储 API 成功率/延迟 | Time series | — | — |
| 10 | Ceph/存储集群状态 | Status grid | 健康、OSD、PG | — |
| 11 | 月度新增容量与检查量对照 | Bar chart | — | 用于成本核算 |

---

## C.6 D5 · 租户（医院）视图（Grafana，含对外受限版）

**变量**：`$tenant`（单选，必选）。**对外版本差异**：隐藏云端主机名/IP、隐藏其他租户、只读、去掉内部跳转链接。

| # | 面板 | 类型 | 数据来源 |
| --- | --- | --- | --- |
| 1 | 本院 SLA（本月） | Stat | `sla.getsli` |
| 2 | 今日检查数（含同比） | Stat | `pacs.tenant.study.daily` |
| 3 | 存储用量/配额 | Gauge | `pacs.tenant.storage.used` |
| 4 | 在线设备数 | Stat | `pacs.tenant.modality.online` |
| 5 | 链路质量（丢包/时延） | Stat 组 | ICMP 指标 |
| 6 | 本院链路拓扑 | Node graph / 嵌入 Zabbix Map | 设备→网关→专线→云端→存储→调阅，故障段染色 |
| 7 | 接收速率与失败（24h） | Time series | — |
| 8 | 调阅量与 TTFI（24h） | Time series | — |
| 9 | 设备清单与最近推送时间 | Table | `pacs.modality.last_recv_age[{#AET}]`，超时行标红 |
| 10 | 本院当前告警 | Table（可 ACK，内部版） | `problem.get` + tag 过滤 |
| 11 | 近 7 天告警趋势 | Bar chart | — |
| 12 | 本月 SLA 达成趋势与故障明细 | Time series + Table | Services/SLA 数据 |
| 13 | 本月运行报告下载 | Text panel + 链接 | 报表系统链接 |

---

## C.7 D6 · 应用与中间件健康（Zabbix 原生 Dashboard）

| # | Widget | 类型 | 配置 |
| --- | --- | --- | --- |
| 1 | 微服务实例健康矩阵 | Honeycomb | 主机组=云端/应用，指标=健康度，标签显示 `app` |
| 2 | 服务问题列表 | Problems | 主机组过滤，severity≥Average |
| 3 | 接口错误率 TOP | Top hosts | 列：主机、错误率、P95、QPS |
| 4 | 接口时延趋势 | Graph（SVG graph） | 多服务对比 |
| 5 | JVM 堆与 GC | Graph | 按服务分组 |
| 6 | 线程池与连接池水位 | Gauge 组 | 关键服务 |
| 7 | Kafka 消费 Lag | Top hosts | 按消费组排序 |
| 8 | 数据库关键指标 | Item value 组 | 连接数、复制延迟、慢查询 |
| 9 | K8s 概览 | Item value + Problems | 节点、Pod、Pending |
| 10 | 发版事件时间线 | Problems（Information 级） | `TRG-I01` 版本变更事件 |

---

## C.8 D7 · 告警与值班看板（Zabbix 原生）

| # | Widget | 配置 |
| --- | --- | --- |
| 1 | 当前问题（分级分组） | Problems，按 severity 分组，显示 tag：tenant/impact/owner |
| 2 | 未 ACK 告警计时 | Problems（过滤未确认），显示持续时长 |
| 3 | 告警级别统计 | Problems by severity（饼图/柱图） |
| 4 | 24h 告警趋势 | Graph（`zabbix[triggers]` 派生或事件统计） |
| 5 | Top10 噪声触发器 | Top triggers widget（按触发次数） |
| 6 | 当前维护窗口 | Maintenance status |
| 7 | 值班人员与升级状态 | Plain text / URL widget（对接排班系统） |
| 8 | 本月告警质量指标 | Item value 组：误报率、收敛比、MTTR |
| 9 | 系统信息 | System information（Zabbix 自身状态） |

---

## C.9 D8 · 影像设备与院内链路（Grafana）

| # | 面板 | 类型 | 说明 |
| --- | --- | --- | --- |
| 1 | 设备在线矩阵 | Status grid（按医院分组） | 每格一台设备，色=状态，悬停显示 AE/型号/最近推送 |
| 2 | 设备最近推送时长 TOP | Table（倒序） | 超过阈值标红 |
| 3 | 设备推送量趋势 | Time series | 按 `$modality` 分组 |
| 4 | 设备推送失败率 TOP | Bar chart | — |
| 5 | 各院区链路丢包热力图 | Heatmap（Y=医院，X=时间） | — |
| 6 | 各院区链路时延热力图 | Heatmap | — |
| 7 | 专线带宽利用率 TOP10 | Bar chart | 扩容依据 |
| 8 | 网关本地缓存水位 | Bar gauge | >80% 红 |
| 9 | MWL 查询成功率与耗时 | Time series | — |
| 10 | 院内 Proxy 状态 | Table | 最后通信时间、未同步数据量 |

---

## C.10 D9 · 基础设施资源（Zabbix 原生）

| # | Widget | 配置 |
| --- | --- | --- |
| 1 | 主机资源 TopN | Top hosts：CPU、内存、磁盘、IO |
| 2 | 容量水位表 | Top hosts（磁盘使用率倒序，含影像盘标记） |
| 3 | 集群资源总览 | Item value 组：总 CPU/内存/存储 使用率 |
| 4 | K8s 节点与 Pod | Honeycomb（节点）+ Problems |
| 5 | 网络设备状态 | Map（网络拓扑）+ Problems |
| 6 | 硬件告警 | Problems（tag: layer=infra, hardware） |
| 7 | 主机可用性总览 | Trigger overview |

---

## C.11 D10 · 监控自监控（Zabbix 原生）

| # | Widget | 指标 | 阈值 |
| --- | --- | --- | --- |
| 1 | 采集队列 | `zabbix[queue,10m]` | >100 黄 / >1000 红 |
| 2 | NVPS | `zabbix[wcache,values,all]` | 趋势 + 容量上限线 |
| 3 | 缓存空闲率组 | rcache/vcache/wcache | <25% 红 |
| 4 | 预处理队列 | `zabbix[preprocessing_queue]` | >10000 红 |
| 5 | 进程繁忙率 | `zabbix[process,*,avg,busy]` | >75% 黄 |
| 6 | Proxy 状态表 | `lastaccess`、未同步数据 | >300s 红 |
| 7 | 不支持监控项 | `zabbix[items_unsupported]` | >20 黄 |
| 8 | DB 大小与增长 | `pgsql.db.size` | 增长异常 |
| 9 | HA 节点状态 | HA node 列表 | 备节点异常红 |

---

## C.12 大屏轮播编排（值班墙）

| 序号 | 大屏 | 停留时长 | 触发跳过条件 |
| --- | --- | --- | --- |
| 1 | D1 全局总览 | 60 s | — |
| 2 | D2 接收链路 | 30 s | 无接收类告警时可缩短至 20 s |
| 3 | D3 调阅体验 | 30 s | — |
| 4 | D8 设备与链路 | 30 s | — |
| 5 | D7 告警看板 | 30 s | — |

**中断规则**：出现 P1 告警立即切到 D1 并锁定 5 分钟；P1 恢复后回到正常轮播。实现方式：轮播控制脚本轮询 BFF `/api/mon/overview` 的 `p1_count` 字段。

## C.13 交付清单

| 交付物 | 形式 | 存放 |
| --- | --- | --- |
| Grafana Dashboard JSON（D1~D5、D8） | JSON | `examples/grafana/`，生产由 provisioning 导入 |
| Zabbix Dashboard 导出（D6、D7、D9、D10） | YAML/JSON | Git `dashboards/zabbix/` |
| 大屏使用说明（每屏一页：看什么、异常怎么办） | 文档 | 知识库 |
| 值班墙部署手册（浏览器、账号、轮播、断网兜底） | 文档 | 知识库 |
