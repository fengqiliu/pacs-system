# 示例代码与配置

配套文档：[《云 PACS 可视化监控系统技术方案》](../docs/云PACS可视化监控系统技术方案.md)

> 以下均为**参考实现骨架**，用于说明方案中的关键机制并加速落地，投产前需按实际环境适配
> （AE Title、端点地址、表结构、鉴权方式、Zabbix 版本字段）。

## 目录

| 路径 | 说明 | 对应方案章节 |
| --- | --- | --- |
| `zabbix/scripts/dicom_probe.py` | DICOM 主动拨测（C-ECHO/C-FIND/C-STORE/C-MOVE），输出单个 JSON 供依赖项拆分；缺少 pynetdicom 时自动降级为 TCP 探测并置降级标记 | 6.5 |
| `zabbix/scripts/pacs_biz_collector.py` | 只读库业务指标聚合 → `zabbix_sender` 批量上报；同时提供租户 LLD 输出 | 6.4.3 / 6.4.4 / 6.8.2 |
| `zabbix/scripts/browser_viewer_probe.js` | Zabbix 7.0 Browser 监控项脚本：登录 → 检索 → 打开影像的端到端合成拨测 | 6.6 |
| `zabbix/templates/template_pacs_dicom_endpoint.yaml` | 模板 `T-BIZ-DICOM-Endpoint`：拨测主项 + 依赖项 + 触发器（含依赖关系与降级告警） | 6.9 / 附录 B |
| `zabbix/templates/template_pacs_app_service.yaml` | 模板 `T-APP-PACS-Service`：业务快照主项 + 18 个依赖/计算项 + 设备 LLD + 9 条触发器 | 6.4 / 6.9 |
| `zabbix/webhook/wecom_media_type.js` | 企业微信告警 Webhook 媒介类型脚本（分级图标、@人、大屏跳转） | 8.6 |
| `zabbix/deploy/docker-compose.poc.yml` | POC 环境（Zabbix 7.0 + TimescaleDB + Proxy + Grafana） | 11 / 附录 D |
| `zabbix/deploy/make_probe_dataset.py` | 生成合成 DICOM 测试影像（零真实患者数据） | 6.5 / 10.4 |
| `grafana/D1-pacs-overview.json` | D1 全局运营总览大屏 | 9.5 / 附录 C |

### 二期（RUM 与 AI 异常检测，见[附录 F](../docs/appendix/F-二期RUM与AI异常检测设计.md)）

| 路径 | 说明 | 对应章节 |
| --- | --- | --- |
| `rum/pacs-rum-sdk.js` | 阅片器 RUM 前端 SDK：TTFI/掉帧/错误埋点、会话级采样、路由模板化与脱敏、断网缓冲、远程 kill switch | F.4 / F.8 |
| `rum/rum_gateway.py` | RUM 采集网关：白名单校验 → 二次脱敏 → 1 分钟聚合（全局 + 分桶双口径）→ `zabbix_sender`；**含 41 项脱敏/聚合/SLI-12 自测** | F.5 |
| `rum/clickhouse_schema.sql` | RUM 明细表、两个聚合物化视图与 PHI 抽样审计 SQL | F.6 |
| `ai/anomaly_detector.py` | 异常检测：季节基线 + 群体离群 + 缓慢劣化，输出异常分数回写 Zabbix；**含 29 项合成数据自测** | F.12~F.17 |
| `zabbix/templates/template_rum_experience.yaml` | 模板 `T-RUM-Experience`：挂载于租户虚拟主机，20 项监控项（含 SLI-11/12）+ 6 条触发器（TRG-R01~R06） | F.7 |
| `zabbix/templates/template_rum_gateway.yaml` | 模板 `T-RUM-Gateway`：网关自监控，9 项监控项 + 3 条触发器（接收中断/拒绝率/写回阻塞） | F.5 / F.10 面板 13 |
| `zabbix/templates/template_ai_anomaly_detection.yaml` | 模板 `T-AI-Anomaly-Detection`：AI 分数写回裁决，含 Kill Switch 的全局宏优先级说明 | F.15 / ADR-12 |
| `grafana/D11-rum-experience.json` | D11 真实用户体验大屏：14 面板，Zabbix（SLI/告警联动）+ ClickHouse（会话级下钻）双数据源 | F.10 |

```bash
# 二期示例自测（无需任何外部依赖，可直接跑）
python3 rum/rum_gateway.py --selftest
python3 ai/anomaly_detector.py --selftest

# 启动参考网关 / 端到端打分
python3 rum/rum_gateway.py --serve --port 8081
python3 ai/anomaly_detector.py --score --input series.json --send
```

**部署 RUM/AI 模板的两个易错点**：
1. `T-AI-Anomaly-Detection` 里的 `{$AI.ENABLED}` 必须建为 **Zabbix 全局宏**（Administration → General → Macros），
   不能建成模板宏或主机宏——Zabbix 的宏优先级是"主机 > 模板 > 全局"，建错层级会让一键回退失效。
2. `T-RUM-Experience` 的耗时类监控项统一在 Zabbix 侧做 `×0.001` 的 ms→s 换算，因为 SDK/网关按毫秒
   透传原始值；改动网关的单位约定时务必同步检查这层预处理。

## 快速验证（POC）

```bash
cd examples/zabbix/deploy
cp .env.example .env && vi .env          # 设置数据库与 Grafana 口令
mkdir -p probe-data
python3 make_probe_dataset.py --out ./probe-data/probe.dcm   # 需 pydicom + numpy
docker compose -f docker-compose.poc.yml up -d

# 前端 http://localhost:8080 (Admin/zabbix)，导入模板：
#   数据采集 → 模板 → 导入 → 选择 examples/zabbix/templates/*.yaml
# Grafana http://localhost:3000：添加 Zabbix 数据源后导入 examples/grafana/D1-pacs-overview.json
```

## 拨测脚本本地验证

```bash
# 仅 TCP + C-ECHO（未装 pynetdicom 时自动降级，仍返回合法 JSON）
./zabbix/scripts/dicom_probe.py -H 10.0.0.10 -P 11112 -A PACS_SCP --checks tcp,cecho

# 完整拨测
pip install pynetdicom pydicom
./zabbix/scripts/dicom_probe.py -H 10.0.0.10 -P 11112 -A PACS_SCP \
    -c ZBX_PROBE --checks tcp,cecho,cfind,cstore --dataset ./probe.dcm
```

## 合规提醒（务必遵守）

1. 拨测与测试数据一律使用**合成 DICOM**（`PatientID=ZBXPROBE`），严禁使用真实患者影像；
2. `pacs_biz_collector.py` 中的 SQL 只允许 `COUNT/SUM/分位` 聚合，**不得 SELECT 任何患者标识列**；
3. 监控账号连接**只读副本**，且仅授予聚合视图的 `SELECT` 权限；
4. 告警消息模板使用固定字段，不透传文本型监控项原始值；
5. 提交模板/脚本前，CI 会扫描 `patient`、`accession`、`studyuid` 等高风险关键字并阻断合并；
6. **RUM 是 PHI 风险最高的模块**：阅片器 URL、页面标题、错误堆栈天然带患者与检查标识。
   `rum_gateway.py` 的脱敏与白名单是纯函数并自带回归用例，任何字段白名单变更都需安全会签
   并重跑 `--selftest`；服务端脱敏是最后一道闸，**不可依赖前端**。

详见方案 10.4 节《医疗数据合规红线》。
