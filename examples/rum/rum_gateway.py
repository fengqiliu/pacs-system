#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
RUM 采集网关（参考实现，仅依赖标准库）

职责（见 docs/appendix/F-二期RUM与AI异常检测设计.md F.5）
    接收 → 鉴权 → 白名单校验 → 二次脱敏 → 采样 → 1 分钟聚合 → zabbix_sender 上报
    明细写入 ClickHouse（本实现留出写入钩子，生产用批量 HTTP 接口）

为什么服务端要再脱敏一次
    前端脱敏可被绕过（改脚本、伪造请求），网关是 PHI 进入存储前的最后一道闸。
    本模块的脱敏与白名单逻辑做成纯函数，便于单元测试与 CI 回归。

运行
    ./rum_gateway.py --selftest          # 运行脱敏与聚合自测（无需任何外部依赖）
    ./rum_gateway.py --serve --port 8081 # 启动参考服务

生产建议
    用 FastAPI/Gunicorn 替换本文件的 http.server 层，保留 sanitize/aggregate 纯函数不变。
"""

import argparse
import hashlib
import json
import math
import re
import subprocess
import sys
import tempfile
import threading
import time
from collections import defaultdict
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# ── 配置 ───────────────────────────────────────────────────────────────────
ZBX_SERVER = "127.0.0.1"
ZBX_SENDER = "/usr/bin/zabbix_sender"
MAX_BODY_BYTES = 256 * 1024          # 单次上报体积上限
MAX_EVENTS_PER_BATCH = 200
AGG_WINDOW_SEC = 60

# ── 白名单：未列出的字段一律丢弃（白名单而非黑名单） ──────────────────────
CTX_ALLOWED = {
    "tenant", "campus", "deptType", "workstationId",
    "modalityType", "studySizeBucket", "prefetched", "viewerMode",
}
ENV_ALLOWED = {"ua", "gpu", "screenW", "screenH", "dpr", "netType", "downlink"}
EVENT_TYPES = {"study_open", "interaction", "vitals", "error", "resource"}
METRIC_ALLOWED = {
    "ttfi", "study_load", "decode", "series_switch", "wl_latency", "mpr", "ai_overlay",
    "lcp", "cls", "inp", "ttfb", "jank_rate", "cine_fps",
    "js", "promise", "webgl_lost", "custom", "open",
}
QUERY_ALLOWED = {"view", "layout", "tab", "lang"}
STUDY_SIZE_BUCKETS = {"<100", "100-500", "500-2000", ">2000", "unknown"}

# ── 脱敏正则（与 SDK 侧保持一致） ─────────────────────────────────────────
SCRUB_RULES = [
    (re.compile(r"(?:\d+\.){3,}\d+"), "<uid>"),          # DICOM UID
    (re.compile(r"\b\d{17}[\dXx]\b"), "<id>"),           # 身份证
    (re.compile(r"\b1[3-9]\d{9}\b"), "<phone>"),         # 手机号
    (re.compile(r"\b[A-Z]{0,3}\d{8,}\b"), "<num>"),      # 就诊号 / 检查号
    (re.compile(r"[\w.+-]+@[\w-]+\.[\w.]+"), "<email>"),
    (re.compile(r"(患者|姓名|name)\s*[:：=]\s*\S+", re.I), r"\1:<name>"),
]

UID_SEG = re.compile(r"^(?:\d+\.){2,}\d+$")
UUID_SEG = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-", re.I)


# ── 纯函数：脱敏与规范化（CI 回归的核心） ────────────────────────────────
def scrub(text, limit=200):
    """对任意自由文本执行脱敏并截断。非字符串一律返回空串。"""
    if not isinstance(text, str):
        return ""
    out = text
    for pattern, repl in SCRUB_RULES:
        out = pattern.sub(repl, out)
    return out[:limit]


def route_template(path, query=""):
    """路由模板化：把可能承载检查/患者标识的路径段替换为占位符。"""
    segments = []
    for seg in str(path or "/").split("/"):
        if not seg:
            segments.append(seg)
        elif UID_SEG.match(seg):
            segments.append(":uid")
        elif UUID_SEG.match(seg):
            segments.append(":uuid")
        elif any(ch.isdigit() for ch in seg) or len(seg) > 24:
            segments.append(":id")
        else:
            segments.append(seg)

    kept = []
    for pair in str(query or "").lstrip("?").split("&"):
        if "=" not in pair:
            continue
        key, _, value = pair.partition("=")
        if key in QUERY_ALLOWED and re.fullmatch(r"[A-Za-z0-9_-]{1,16}", value or ""):
            kept.append("%s=%s" % (key, value))
    return "/".join(segments) + ("?" + "&".join(kept) if kept else "")


def hash_id(value, salt="pacs-rum"):
    """工位标识的不可逆哈希前 8 位 —— 可定位问题终端，但不可还原身份。"""
    if not value:
        return "00000000"
    return hashlib.sha256((salt + str(value)).encode("utf-8")).hexdigest()[:8]


def parse_ua(ua):
    """只提取浏览器与 OS 家族，原始 UA 串解析后即丢弃。"""
    ua = ua or ""
    browser, major = "other", 0
    for name, pattern in (("Edge", r"Edg/(\d+)"), ("Chrome", r"Chrome/(\d+)"),
                          ("Firefox", r"Firefox/(\d+)"), ("Safari", r"Version/(\d+).*Safari")):
        m = re.search(pattern, ua)
        if m:
            browser, major = name, int(m.group(1))
            break
    os_name = "other"
    for name, token in (("Windows", "Windows"), ("macOS", "Mac OS"),
                        ("Linux", "Linux"), ("iOS", "iPhone"), ("Android", "Android")):
        if token in ua:
            os_name = name
            break
    return browser, major, os_name


def sanitize_batch(raw, tenant_from_token, recv_ts=None):
    """把一次上报的原始 JSON 规范化为可入库的事件列表。任何异常字段被丢弃而非报错。"""
    recv_ts = recv_ts or time.time()
    events_out = []

    ctx = {k: v for k, v in (raw.get("ctx") or {}).items() if k in CTX_ALLOWED}
    # 租户以 Token 为准，绝不信任客户端自报，防止跨租户投毒
    ctx["tenant"] = tenant_from_token
    ctx["workstationId"] = hash_id(ctx.get("workstationId"))
    bucket = ctx.get("studySizeBucket", "unknown")
    if bucket not in STUDY_SIZE_BUCKETS:
        bucket = "unknown"

    env = {k: v for k, v in (raw.get("env") or {}).items() if k in ENV_ALLOWED}
    browser, browser_major, os_name = parse_ua(env.get("ua"))

    route = raw.get("route") or ""
    if "://" in route or route.startswith("/"):
        path, _, query = route.partition("?")
        route = route_template(path, query)
    else:
        route = ""

    client_ts = raw.get("clientTs")
    clock_skew = int((client_ts / 1000.0 - recv_ts)) if isinstance(client_ts, (int, float)) else 0

    for evt in (raw.get("events") or [])[:MAX_EVENTS_PER_BATCH]:
        if not isinstance(evt, dict):
            continue
        etype, metric = evt.get("e"), evt.get("m")
        if etype not in EVENT_TYPES or metric not in METRIC_ALLOWED:
            continue
        value = evt.get("v", 1)
        if not isinstance(value, (int, float)) or value != value or abs(value) > 1e7:
            continue

        events_out.append({
            "ts": recv_ts,
            "event_type": etype,
            "tenant": ctx["tenant"],
            "campus": scrub(ctx.get("campus", ""), 32),
            "dept_type": scrub(ctx.get("deptType", ""), 32),
            "workstation_id": ctx["workstationId"],
            "session_id": scrub(raw.get("sid", ""), 36),
            "browser": browser,
            "browser_major": browser_major,
            "os": os_name,
            "gpu": scrub(env.get("gpu", ""), 64),
            "screen_w": int(env.get("screenW") or 0),
            "screen_h": int(env.get("screenH") or 0),
            "dpr": float(env.get("dpr") or 1),
            "net_type": scrub(env.get("netType", ""), 16),
            "downlink_mbps": float(env.get("downlink") or 0),
            "modality_type": scrub(ctx.get("modalityType", ""), 16),
            "study_size_bucket": bucket,
            "prefetched": 1 if ctx.get("prefetched") else 0,
            "metric": metric,
            "value": float(value),
            # 错误类事件的自由文本必须再脱敏一次
            "error_type": scrub(evt.get("name", ""), 40) if etype == "error" else "",
            "error_msg": scrub(evt.get("msg", "")) if etype == "error" else "",
            "route_template": route,
            "clock_skew_ms": clock_skew * 1000,
        })
    return events_out


# ── 聚合 ───────────────────────────────────────────────────────────────────
def percentile(sorted_values, q):
    """最近秩法分位数：rank = ceil(q * n)，取第 rank 个值。sorted_values 必须已排序。

    注意不要用 round()：Python 的银行家舍入会让 n=100、q=0.95 时算出第 96 个值。
    """
    n = len(sorted_values)
    if n == 0:
        return 0.0
    idx = max(0, min(n - 1, math.ceil(q * n) - 1))
    return float(sorted_values[idx])


class Aggregator:
    """1 分钟滚动窗口聚合：按 (tenant, metric, bucket) 计算 count/P50/P95/P99。

    同时按 SLI-12（阅片器前端稳定性 = 1 - 含错误会话数/总会话数）的定义，
    额外跟踪"发生过错误的会话"这一集合 —— 只统计错误事件总数不足以算出
    SLI-12，必须知道错误落在了多少个不同会话上。
    """

    def __init__(self):
        self._lock = threading.Lock()
        self._values = defaultdict(list)
        self._errors = defaultdict(int)
        self._sessions = defaultdict(set)
        self._error_sessions = defaultdict(set)

    def add(self, events):
        with self._lock:
            for e in events:
                key = (e["tenant"], e["metric"], e["study_size_bucket"])
                if e["event_type"] == "error":
                    self._errors[(e["tenant"], e["metric"])] += 1
                    if e["session_id"]:
                        self._error_sessions[e["tenant"]].add(e["session_id"])
                else:
                    self._values[key].append(e["value"])
                if e["session_id"]:
                    self._sessions[e["tenant"]].add(e["session_id"])

    def flush(self, now=None):
        """产出 zabbix_sender 行：<host> <key> <ts> <value>"""
        now = int(now or time.time())
        with self._lock:
            values, errors, sessions, err_sessions = (
                self._values, self._errors, self._sessions, self._error_sessions)
            self._values, self._errors = defaultdict(list), defaultdict(int)
            self._sessions, self._error_sessions = defaultdict(set), defaultdict(set)

        lines = []

        # 全局（跨分桶）聚合：不带后缀的 Key，是 SLI-11/12 与 TRG-R01/R05 等
        # 触发器实际引用的对象。分桶聚合只用于"按检查规模下钻"这一类场景，
        # 二者都要产出 —— 否则模板里定义的全局监控项永远收不到数据。
        global_values = defaultdict(list)
        for (tenant, metric, bucket), vals in values.items():
            global_values[(tenant, metric)].extend(vals)

        for (tenant, metric), vals in global_values.items():
            if not vals:
                continue
            vals.sort()
            host = "tenant-%s" % tenant
            lines.append("%s pacs.rum.%s.count %d %d" % (host, metric, now, len(vals)))
            for q, name in ((0.5, "p50"), (0.95, "p95"), (0.99, "p99")):
                lines.append("%s pacs.rum.%s.%s %d %.3f" % (host, metric, name, now, percentile(vals, q)))

        for (tenant, metric, bucket), vals in values.items():
            if not vals:
                continue
            vals.sort()
            host = "tenant-%s" % tenant
            # 分桶恒定加后缀（含 "unknown"）：与全局 Key 用是否有后缀严格区分，不再复用 "unknown → 不带后缀"
            lines.append("%s pacs.rum.%s.count[%s] %d %d" % (host, metric, bucket, now, len(vals)))
            for q, name in ((0.5, "p50"), (0.95, "p95"), (0.99, "p99")):
                lines.append("%s pacs.rum.%s.%s[%s] %d %.3f"
                             % (host, metric, name, bucket, now, percentile(vals, q)))
        for (tenant, metric), cnt in errors.items():
            lines.append("tenant-%s pacs.rum.error.count[%s] %d %d" % (tenant, metric, now, cnt))
        for tenant, sids in sessions.items():
            # 会话数是所有 RUM 指标的置信度分母，触发器必须引用它
            lines.append("tenant-%s pacs.rum.sessions.count %d %d" % (tenant, now, len(sids)))
        for tenant, sids in err_sessions.items():
            # SLI-12 的分子：本窗口内至少发生过一次错误的会话数
            lines.append("tenant-%s pacs.rum.error_sessions.count %d %d" % (tenant, now, len(sids)))
        return lines


def send_to_zabbix(lines):
    if not lines:
        return 0
    with tempfile.NamedTemporaryFile("w", suffix=".zbx", delete=False, encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")
        path = fh.name
    try:
        proc = subprocess.run([ZBX_SENDER, "-z", ZBX_SERVER, "-T", "-i", path],
                              capture_output=True, text=True, timeout=30)
        if proc.returncode not in (0, 2):
            print("zabbix_sender rc=%s: %s" % (proc.returncode, proc.stderr.strip()), file=sys.stderr)
        return proc.returncode
    except FileNotFoundError:
        print("zabbix_sender not installed; %d lines dropped" % len(lines), file=sys.stderr)
        return 1
    finally:
        import os
        os.unlink(path)


# ── HTTP 层（生产替换为 FastAPI/Gunicorn） ────────────────────────────────
AGG = Aggregator()
STATS = defaultdict(int)


def tenant_from_token(token):
    """校验短期 Token 并取出租户。生产实现应验签（JWT/HMAC）并校验有效期。"""
    if not token or "." not in token:
        return None
    return token.split(".", 1)[0]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):        # 关闭默认访问日志：URL 可能含未脱敏参数
        return

    def _reply(self, code, body=b"{}"):
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.startswith("/metrics"):
            self._reply(200, json.dumps(dict(STATS)).encode())
        else:
            self._reply(404)

    def do_POST(self):
        if not self.path.startswith("/rum/v1/collect"):
            return self._reply(404)
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0 or length > MAX_BODY_BYTES:
            STATS["rejected_size"] += 1
            return self._reply(413)

        token = ""
        if "tk=" in self.path:
            token = self.path.split("tk=", 1)[1].split("&", 1)[0]
        tenant = tenant_from_token(token)
        if not tenant:
            STATS["rejected_auth"] += 1
            return self._reply(401)

        try:
            raw = json.loads(self.rfile.read(length).decode("utf-8"))
            events = sanitize_batch(raw, tenant)
        except Exception:                # noqa: BLE001 - 坏载荷直接丢弃，不影响其他上报
            STATS["rejected_parse"] += 1
            return self._reply(400)

        AGG.add(events)
        STATS["events_accepted"] += len(events)
        STATS["batches"] += 1
        # 生产：此处批量写 ClickHouse（异步、失败重试 3 次后丢弃并计数）
        self._reply(204, b"")


def serve(port):
    def flusher():
        while True:
            time.sleep(AGG_WINDOW_SEC)
            lines = AGG.flush()
            STATS["lines_sent"] += len(lines)
            send_to_zabbix(lines)

    threading.Thread(target=flusher, daemon=True).start()
    print("RUM gateway listening on :%d" % port, file=sys.stderr)
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()


# ── 自测：脱敏与聚合的回归用例（纳入 CI） ─────────────────────────────────
def selftest():
    failures = []
    checks = [0]

    def check(name, got, want):
        checks[0] += 1
        if got != want:
            failures.append("%s\n  got : %r\n  want: %r" % (name, got, want))

    def check_true(name, cond, detail=""):
        checks[0] += 1
        if not cond:
            failures.append("%s %s" % (name, detail))

    # 1. 脱敏
    check("scrub-uid", scrub("studyUID=1.2.840.113619.2.55 done"), "studyUID=<uid> done")
    check("scrub-phone", scrub("call 13800138000"), "call <phone>")
    check("scrub-idcard", scrub("id 330102199001011234"), "id <id>")
    check("scrub-name", scrub("患者:张三"), "患者:<name>")
    check("scrub-email", scrub("dr@hosp.example.com"), "<email>")
    check("scrub-nonstr", scrub(None), "")

    # 2. 路由模板化
    check("route-uid", route_template("/viewer/1.2.840.113619.2.55/series/7", "?studyUID=1.2.3&view=mpr"),
          "/viewer/:uid/series/:id?view=mpr")
    check("route-drop-query", route_template("/worklist", "?patientId=330102199001011234"), "/worklist")
    check("route-uuid", route_template("/s/3f2504e0-4f89-41d3-9a0c-0305e82c3301"), "/s/:uuid")

    # 3. 哈希不可逆且稳定
    h1, h2 = hash_id("WS-3F-012"), hash_id("WS-3F-012")
    check("hash-stable", h1, h2)
    check("hash-len", len(h1), 8)
    check_true("hash-irreversible", "WS-3F-012" not in h1, "原值出现在哈希结果中")

    # 4. 批处理：未知字段被丢弃、租户以 Token 为准、错误消息二次脱敏
    batch = {
        "sid": "s-1", "clientTs": time.time() * 1000,
        "route": "/viewer/1.2.840.1/series/3?studyUID=1.2.3",
        "ctx": {"tenant": "attacker", "patientName": "张三", "studySizeBucket": "500-2000",
                "workstationId": "WS-3F-012", "modalityType": "CT"},
        "env": {"ua": "Mozilla/5.0 Chrome/124.0.0.0 Safari/537.36 Windows NT 10.0", "screenW": 3840},
        "events": [
            {"e": "study_open", "m": "ttfi", "v": 1800},
            {"e": "study_open", "m": "ttfi", "v": 2400},
            {"e": "error", "m": "js", "name": "TypeError", "msg": "failed for 患者:李四 uid 1.2.840.9"},
            {"e": "evil", "m": "ttfi", "v": 1},                 # 非法事件类型
            {"e": "study_open", "m": "secret_metric", "v": 1},  # 非法指标
            {"e": "study_open", "m": "ttfi", "v": "abc"},       # 非法值
        ],
    }
    events = sanitize_batch(batch, "hosp-0312", recv_ts=1000.0)
    check("batch-count", len(events), 3)
    check("batch-tenant", events[0]["tenant"], "hosp-0312")     # 客户端自报的 attacker 被覆盖
    check("batch-route", events[0]["route_template"], "/viewer/:uid/series/:id")
    check("batch-browser", (events[0]["browser"], events[0]["browser_major"]), ("Chrome", 124))
    check("batch-err-scrub", events[2]["error_msg"], "failed for 患者:<name> uid <uid>")
    check_true("batch-whitelist", not any("patientName" in e for e in events), "未知上下文字段泄漏")
    blob = json.dumps(events, ensure_ascii=False)
    for leak in ("张三", "李四", "1.2.840.113619", "WS-3F-012", "attacker"):
        check_true("batch-leak-%s" % leak, leak not in blob, "输出中出现该值")

    # 5. 聚合与分位数
    agg = Aggregator()
    agg.add(sanitize_batch({
        "sid": "s-2", "route": "/viewer",
        "ctx": {"studySizeBucket": "<100"},
        "events": [{"e": "study_open", "m": "ttfi", "v": v} for v in range(1, 101)],
    }, "hosp-0001", recv_ts=1000.0))
    lines = agg.flush(now=1700000000)
    joined = "\n".join(lines)
    check("agg-bucket-count", "tenant-hosp-0001 pacs.rum.ttfi.count[<100] 1700000000 100" in joined, True)
    check("agg-bucket-p50", "pacs.rum.ttfi.p50[<100] 1700000000 50.000" in joined, True)
    check("agg-bucket-p95", "pacs.rum.ttfi.p95[<100] 1700000000 95.000" in joined, True)
    check("agg-bucket-p99", "pacs.rum.ttfi.p99[<100] 1700000000 99.000" in joined, True)
    # 全局（不带后缀）聚合：SLI-11/TRG-R01/TRG-R05 引用的正是这组 Key
    check("agg-global-count", "tenant-hosp-0001 pacs.rum.ttfi.count 1700000000 100" in joined, True)
    check("agg-global-p95", "tenant-hosp-0001 pacs.rum.ttfi.p95 1700000000 95.000" in joined, True)
    check("agg-sessions", "tenant-hosp-0001 pacs.rum.sessions.count 1700000000 1" in joined, True)
    check("agg-error-sessions-none", "pacs.rum.error_sessions.count" not in joined, True)  # 该会话无错误事件

    # SLI-12 数据源：一个会话报错、一个会话正常 → error_sessions.count 必须是 1，而非错误事件总数
    agg3 = Aggregator()
    ok_events = sanitize_batch({"sid": "s-ok", "route": "/viewer",
                                "events": [{"e": "study_open", "m": "ttfi", "v": 900}]},
                               "hosp-0003", recv_ts=3000.0)
    err_events = sanitize_batch({"sid": "s-err", "route": "/viewer",
                                 "events": [{"e": "error", "m": "js", "name": "TypeError", "msg": "x"},
                                            {"e": "error", "m": "webgl_lost"}]},  # 同一会话两次报错
                                "hosp-0003", recv_ts=3000.0)
    agg3.add(ok_events)
    agg3.add(err_events)
    lines3 = agg3.flush(now=1700000200)
    joined3 = "\n".join(lines3)
    check("sli12-error-sessions", "tenant-hosp-0003 pacs.rum.error_sessions.count 1700000200 1" in joined3, True)
    check("sli12-total-sessions", "tenant-hosp-0003 pacs.rum.sessions.count 1700000200 2" in joined3, True)

    # 多分桶场景：全局聚合必须是跨分桶合并后的分位数，而非任一分桶的照抄
    agg2 = Aggregator()
    mixed = (sanitize_batch({"sid": "s-3", "route": "/viewer", "ctx": {"studySizeBucket": "<100"},
                             "events": [{"e": "study_open", "m": "ttfi", "v": v} for v in range(1, 51)]},
                            "hosp-0002", recv_ts=2000.0)
            + sanitize_batch({"sid": "s-4", "route": "/viewer", "ctx": {"studySizeBucket": ">2000"},
                              "events": [{"e": "study_open", "m": "ttfi", "v": v} for v in range(951, 1001)]},
                             "hosp-0002", recv_ts=2000.0))
    agg2.add(mixed)
    lines2 = agg2.flush(now=1700000100)
    joined2 = "\n".join(lines2)
    check("agg-mixed-global-count", "tenant-hosp-0002 pacs.rum.ttfi.count 1700000100 100" in joined2, True)
    check("agg-mixed-global-p50", "tenant-hosp-0002 pacs.rum.ttfi.p50 1700000100 50.000" in joined2, True)
    check("agg-mixed-global-p95", "tenant-hosp-0002 pacs.rum.ttfi.p95 1700000100 995.000" in joined2, True)
    check("agg-mixed-bucket-small", "tenant-hosp-0002 pacs.rum.ttfi.p95[<100] 1700000100 48.000" in joined2, True)
    check("agg-mixed-bucket-large", "tenant-hosp-0002 pacs.rum.ttfi.p95[>2000] 1700000100 998.000" in joined2, True)
    check("agg-mixed-sessions", "tenant-hosp-0002 pacs.rum.sessions.count 1700000100 2" in joined2, True)
    check("percentile-empty", percentile([], 0.95), 0.0)
    check("percentile-single", percentile([7.0], 0.5), 7.0)

    if failures:
        print("SELFTEST FAILED (%d)" % len(failures))
        for f in failures:
            print(" ✗ " + f)
        return 1
    print("SELFTEST PASSED — %d 项断言（脱敏 / 路由模板化 / 哈希不可逆 / 白名单与防泄漏 / 分桶与全局聚合分位数 / SLI-12 错误会话去重）"
          % checks[0])
    return 0


def main():
    parser = argparse.ArgumentParser(description="PACS RUM collection gateway")
    parser.add_argument("--serve", action="store_true")
    parser.add_argument("--port", type=int, default=8081)
    parser.add_argument("--selftest", action="store_true")
    args = parser.parse_args()

    if args.selftest:
        return selftest()
    if args.serve:
        serve(args.port)
        return 0
    parser.print_help()
    return 0


if __name__ == "__main__":
    sys.exit(main())
