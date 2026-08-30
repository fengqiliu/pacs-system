#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
PACS 业务指标聚合采集器（只读库 → zabbix_sender 批量上报）

用途
    采集"应用未埋点但数据在库中"的业务指标（检查量、Study 完整性、租户用量等），
    以 zabbix_sender 批量文件形式一次性推送，避免逐条推送带来的连接风暴。

    同时支持输出租户 LLD（低级别发现）JSON，供 Zabbix 自动创建租户虚拟主机的监控项。

设计约束（见方案 10.4 合规红线）
    - 所有 SQL 只做 COUNT/SUM/分位聚合，**不 SELECT 任何患者标识列**；
    - 连接只读副本，设置 statement_timeout，SQL 带 /* zabbix-monitor */ 注释便于 DBA 溯源；
    - 输出的指标值均为数字，不含文本明细。

用法
    # 采集并推送（cron: */5 * * * *）
    ./pacs_biz_collector.py --mode metrics --send
    # 仅打印将要推送的内容（排障用）
    ./pacs_biz_collector.py --mode metrics
    # 租户 LLD（Zabbix External check 或 Script item 调用）
    ./pacs_biz_collector.py --mode discovery

环境变量
    PACS_DB_DSN         只读副本 DSN，例：postgresql://zbx_ro@pg-ro:5432/pacs
    ZBX_SERVER          Zabbix Server/Proxy 地址
    ZBX_SENDER_PSK      PSK 文件路径（可选，建议配置）
    ZBX_SENDER_IDENTITY PSK Identity（可选）
"""

import argparse
import json
import os
import subprocess
import sys
import tempfile
import time

DB_DSN = os.environ.get("PACS_DB_DSN", "postgresql://zbx_ro@127.0.0.1:5432/pacs")
ZBX_SERVER = os.environ.get("ZBX_SERVER", "127.0.0.1")
ZBX_SENDER = os.environ.get("ZBX_SENDER_BIN", "/usr/bin/zabbix_sender")
STATEMENT_TIMEOUT_MS = 3000

# ---------------------------------------------------------------------------
# SQL 定义：key -> (SQL, 结果列 -> Zabbix item key 的映射方式)
# 约定：每条 SQL 返回 (tenant_code, metric_value...) 形式，tenant_code 为 NULL 表示全局。
# ---------------------------------------------------------------------------
QUERIES = {
    # 近 5 分钟每租户新增 Study 数
    "study_rate": (
        """/* zabbix-monitor */
        SELECT tenant_code, count(*)::bigint
        FROM study
        WHERE created_at >= now() - interval '5 minutes'
        GROUP BY tenant_code""",
        "pacs.tenant.study.rate5m",
    ),
    # 完整性异常：已完成但实际 Instance 数少于预期
    "incomplete_study": (
        """/* zabbix-monitor */
        SELECT tenant_code, count(*)::bigint
        FROM study
        WHERE completed_at >= now() - interval '15 minutes'
          AND expected_instances > 0
          AND received_instances < expected_instances
        GROUP BY tenant_code""",
        "pacs.ingest.incomplete_study",
    ),
    # 租户存储用量（字节）
    "storage_used": (
        """/* zabbix-monitor */
        SELECT tenant_code, coalesce(sum(storage_bytes),0)::bigint
        FROM tenant_storage_summary
        GROUP BY tenant_code""",
        "pacs.tenant.storage.used",
    ),
    # 当日检查量
    "study_daily": (
        """/* zabbix-monitor */
        SELECT tenant_code, count(*)::bigint
        FROM study
        WHERE created_at >= date_trunc('day', now())
        GROUP BY tenant_code""",
        "pacs.tenant.study.daily",
    ),
    # 待归档积压与最老任务年龄（秒）
    "archive_pending": (
        """/* zabbix-monitor */
        SELECT tenant_code, count(*)::bigint,
               coalesce(extract(epoch FROM now() - min(created_at)),0)::bigint
        FROM archive_task
        WHERE status IN ('PENDING','RUNNING')
        GROUP BY tenant_code""",
        ("pacs.archive.pending", "pacs.archive.pending.oldest_age"),
    ),
}

TENANT_DISCOVERY_SQL = """/* zabbix-monitor */
SELECT tenant_code, tenant_name, region, coalesce(sla_level,'standard')
FROM tenant
WHERE status = 'active'
ORDER BY tenant_code"""


def connect():
    """延迟导入 psycopg，未安装时给出清晰错误（脚本仍返回可解析输出）。"""
    try:
        import psycopg  # psycopg3
    except ImportError:
        try:
            import psycopg2 as psycopg  # type: ignore
        except ImportError:
            raise RuntimeError("psycopg (v3) or psycopg2 is required")
    conn = psycopg.connect(DB_DSN, connect_timeout=5)
    with conn.cursor() as cur:
        cur.execute("SET statement_timeout = %s" % STATEMENT_TIMEOUT_MS)
    return conn


def host_for_tenant(tenant_code):
    """租户虚拟主机命名，与方案 10.1 命名规范一致。"""
    return "tenant-%s" % tenant_code if tenant_code else "pacs-global"


def collect_metrics():
    """返回 zabbix_sender 行列表：<host> <key> <timestamp> <value>"""
    rows = []
    ts = int(time.time())
    conn = connect()
    try:
        with conn.cursor() as cur:
            for name, (sql, keys) in QUERIES.items():
                try:
                    cur.execute(sql)
                    for record in cur.fetchall():
                        tenant, values = record[0], record[1:]
                        host = host_for_tenant(tenant)
                        key_list = keys if isinstance(keys, tuple) else (keys,)
                        for key, value in zip(key_list, values):
                            rows.append("%s %s %d %s" % (host, key, ts, value))
                except Exception as exc:  # noqa: BLE001 - 单条 SQL 失败不影响其他指标
                    print("WARN query %s failed: %s" % (name, exc), file=sys.stderr)
    finally:
        conn.close()
    return rows


def send(rows):
    """批量推送，一次连接完成，失败返回非零。"""
    if not rows:
        print("nothing to send", file=sys.stderr)
        return 0
    with tempfile.NamedTemporaryFile("w", suffix=".zbx", delete=False, encoding="utf-8") as fh:
        fh.write("\n".join(rows) + "\n")
        path = fh.name
    cmd = [ZBX_SENDER, "-z", ZBX_SERVER, "-T", "-i", path]
    psk_file = os.environ.get("ZBX_SENDER_PSK")
    psk_id = os.environ.get("ZBX_SENDER_IDENTITY")
    if psk_file and psk_id:
        cmd += ["--tls-connect", "psk", "--tls-psk-identity", psk_id, "--tls-psk-file", psk_file]
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=60)
        # zabbix_sender 返回 2 表示部分失败（例如个别 key 不存在），需要记录但不视为致命
        if proc.returncode not in (0, 2):
            print("zabbix_sender failed rc=%s: %s" % (proc.returncode, proc.stderr.strip()),
                  file=sys.stderr)
        else:
            print(proc.stdout.strip(), file=sys.stderr)
        return proc.returncode if proc.returncode != 2 else 0
    finally:
        os.unlink(path)


def discovery():
    """输出租户 LLD JSON。"""
    conn = connect()
    data = []
    try:
        with conn.cursor() as cur:
            cur.execute(TENANT_DISCOVERY_SQL)
            for code, name, region, sla in cur.fetchall():
                data.append({
                    "{#TENANT}": code,
                    "{#TENANT_NAME}": name,
                    "{#REGION}": region or "unknown",
                    "{#SLA_LEVEL}": sla,
                    "{#HOST}": host_for_tenant(code),
                })
    finally:
        conn.close()
    return data


def main():
    parser = argparse.ArgumentParser(description="PACS business metrics collector")
    parser.add_argument("--mode", choices=("metrics", "discovery"), default="metrics")
    parser.add_argument("--send", action="store_true", help="推送到 Zabbix（否则仅打印）")
    args = parser.parse_args()

    if args.mode == "discovery":
        print(json.dumps(discovery(), ensure_ascii=False))
        return 0

    rows = collect_metrics()
    if args.send:
        return send(rows)
    print("\n".join(rows))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:  # noqa: BLE001
        if "--mode" in sys.argv and "discovery" in sys.argv:
            print("[]")  # LLD 失败时返回空列表，避免删除已发现对象前的异常
        print("FATAL: %s" % exc, file=sys.stderr)
        sys.exit(1)
