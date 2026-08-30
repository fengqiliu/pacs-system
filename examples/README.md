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
5. 提交模板/脚本前，CI 会扫描 `patient`、`accession`、`studyuid` 等高风险关键字并阻断合并。

详见方案 10.4 节《医疗数据合规红线》。
