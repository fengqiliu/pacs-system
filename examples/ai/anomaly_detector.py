#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
云 PACS 指标异常检测服务（参考实现，仅依赖标准库）

核心设计（见 docs/appendix/F-二期RUM与AI异常检测设计.md 第二部分）
    ADR-12：**本服务不发告警**。它只把"异常分数 / 期望上下界 / 模型状态"
    写回 Zabbix 的 Trapper 监控项，由普通触发器裁决是否告警 ——
    从而完整继承依赖抑制、维护窗口、升级与自愈机制，且可一键退回静态阈值。

实现的三种检测（对应方案 L1/L2 + 缓慢劣化）
    1. seasonal   季节朴素基线 + 稳健 z 分数（MAD）：应对强周期业务量指标
    2. peer_group 群体离群：100 家医院同一指标互为参照，新医院零训练即可用
    3. drift      缓慢劣化：近期中位数相对基线中位数的漂移，捕捉"never crossed the threshold"

为什么用中位数 / MAD 而不是均值 / 标准差
    故障样本本身会污染均值与标准差，导致"越故障越不告警"。中位数与 MAD 对
    最多 50% 的污染仍稳健，这在运维时序上是必需的。

用法
    ./anomaly_detector.py --selftest                 # 合成数据自测（无外部依赖）
    ./anomaly_detector.py --score --input series.json --send
    输入 JSON 见 SAMPLE_INPUT 说明。
"""

import argparse
import json
import math
import os
import subprocess
import sys
import tempfile
import time

# ── 参数 ───────────────────────────────────────────────────────────────────
Z_LOW = 2.0             # 分数起点：|z| ≤ 2 记 0 分
Z_HIGH = 8.0            # 分数满点：|z| ≥ 8 记 100 分
BOUND_K = 3.5           # 期望区间宽度（σ 倍数）
MAD_TO_SIGMA = 0.6745   # Φ⁻¹(0.75)：MAD → σ 的换算常数
MIN_SEASONS = 2         # 少于 2 个完整周期视为预热中
MIN_PEERS = 5           # 群体离群所需的最小同类对象数

STATUS_OK, STATUS_WARMUP, STATUS_INVALID = 0, 1, 2

ZBX_SERVER = os.environ.get("ZBX_SERVER", "127.0.0.1")
ZBX_SENDER = os.environ.get("ZBX_SENDER_BIN", "/usr/bin/zabbix_sender")


# ── 稳健统计 ───────────────────────────────────────────────────────────────
def median(values):
    if not values:
        return 0.0
    s = sorted(values)
    n = len(s)
    mid = n // 2
    return float(s[mid]) if n % 2 else (s[mid - 1] + s[mid]) / 2.0


def mad(values, center=None):
    """中位绝对偏差。返回 0 表示序列几乎恒定，调用方需设下限避免除零。"""
    if not values:
        return 0.0
    c = median(values) if center is None else center
    return median([abs(v - c) for v in values])


def sigma_from_mad(mad_value, expected):
    """MAD → σ，并设一个与量级相关的下限，防止恒定序列上 z 爆炸为无穷。"""
    sigma = mad_value / MAD_TO_SIGMA
    floor = max(1e-9, abs(expected) * 0.01)   # 至少允许 1% 的正常波动
    return max(sigma, floor)


def robust_z(actual, expected, sigma):
    return (actual - expected) / sigma if sigma > 0 else 0.0


def score_from_z(z):
    """|z| 映射到 0~100 的异常分数，供 Zabbix 触发器用固定阈值判定。"""
    a = abs(z)
    if a <= Z_LOW:
        return 0.0
    if a >= Z_HIGH:
        return 100.0
    return round((a - Z_LOW) / (Z_HIGH - Z_LOW) * 100.0, 1)


# ── 检测 1：季节基线 ───────────────────────────────────────────────────────
def detect_seasonal(series, period, exclude=None):
    """
    series : 等间隔的数值列表，最后一个元素是当前待判定点
    period : 季节周期的点数（如 5 分钟粒度的周季节 = 2016）
    exclude: 需要剔除的下标集合（维护窗口、已确认故障时段）—— 绝不用故障数据训练"正常基线"

    返回 dict：expected / lower / upper / z / score / status
    """
    exclude = exclude or set()
    n = len(series)
    if n == 0:
        return {"status": STATUS_INVALID, "reason": "empty series"}
    actual = series[-1]
    if actual is None:
        return {"status": STATUS_INVALID, "reason": "missing current value"}

    cur_idx = n - 1
    # 同相位历史：t-period, t-2*period, ...
    phase_history = []
    k = cur_idx - period
    while k >= 0:
        if k not in exclude and series[k] is not None:
            phase_history.append(series[k])
        k -= period

    if len(phase_history) < MIN_SEASONS:
        return {"status": STATUS_WARMUP, "seasons": len(phase_history),
                "reason": "need >= %d seasons" % MIN_SEASONS}

    expected = median(phase_history)

    # 残差尺度：用全序列上"同相位预测"的历史残差估计，而非仅当前相位的少量样本
    residuals = []
    for i in range(period, cur_idx):
        if i in exclude or series[i] is None:
            continue
        peers = []
        j = i - period
        while j >= 0:
            if j not in exclude and series[j] is not None:
                peers.append(series[j])
            j -= period
        if peers:
            residuals.append(series[i] - median(peers))
    scale_src = residuals if len(residuals) >= 10 else [v - expected for v in phase_history]
    sigma = sigma_from_mad(mad(scale_src), expected)

    z = robust_z(actual, expected, sigma)
    return {
        "status": STATUS_OK,
        "actual": round(actual, 4),
        "expected": round(expected, 4),
        "lower": round(expected - BOUND_K * sigma, 4),
        "upper": round(expected + BOUND_K * sigma, 4),
        "sigma": round(sigma, 4),
        "z": round(z, 3),
        "score": score_from_z(z),
        "seasons": len(phase_history),
    }


# ── 检测 2：群体离群 ───────────────────────────────────────────────────────
def detect_peer_group(current_by_host):
    """
    current_by_host: {host: value} —— 同一指标在一组同类对象上的当前值。
    无需训练，新医院纳管后立即可用；这正是多租户场景最划算的一层。
    """
    hosts = {h: v for h, v in (current_by_host or {}).items() if isinstance(v, (int, float))}
    if len(hosts) < MIN_PEERS:
        return {h: {"status": STATUS_WARMUP, "reason": "peers < %d" % MIN_PEERS} for h in hosts}

    values = list(hosts.values())
    center = median(values)
    sigma = sigma_from_mad(mad(values, center), center)

    out = {}
    for host, value in hosts.items():
        z = robust_z(value, center, sigma)
        rank = sum(1 for v in values if v < value) / float(len(values))
        out[host] = {
            "status": STATUS_OK,
            "actual": round(value, 4),
            "peer_median": round(center, 4),
            "lower": round(center - BOUND_K * sigma, 4),
            "upper": round(center + BOUND_K * sigma, 4),
            "z": round(z, 3),
            "score": score_from_z(z),
            "percentile": round(rank * 100, 1),
            "peers": len(values),
        }
    return out


# ── 检测 3：缓慢劣化 ───────────────────────────────────────────────────────
def detect_drift(series, recent_points, baseline_points, min_rel=0.25):
    """
    近期中位数 vs 基线中位数的相对漂移。
    专门捕捉"三周从 1.2s 漂到 2.4s、始终没越过 3s 阈值"这类静态阈值必然漏报的劣化。
    """
    if len(series) < recent_points + baseline_points:
        return {"status": STATUS_WARMUP, "reason": "insufficient history"}
    recent = [v for v in series[-recent_points:] if v is not None]
    baseline = [v for v in series[-(recent_points + baseline_points):-recent_points] if v is not None]
    if not recent or not baseline:
        return {"status": STATUS_INVALID, "reason": "no valid points"}

    r_med, b_med = median(recent), median(baseline)
    rel = (r_med - b_med) / b_med if b_med else 0.0
    # 分数：相对漂移 min_rel 起步，3×min_rel 满分
    score = 0.0
    if abs(rel) > min_rel:
        score = round(min(100.0, (abs(rel) - min_rel) / (2 * min_rel) * 100.0), 1)
    return {
        "status": STATUS_OK,
        "recent_median": round(r_med, 4),
        "baseline_median": round(b_med, 4),
        "relative_drift_pct": round(rel * 100, 2),
        "score": score,
    }


# ── 输出：写回 Zabbix ──────────────────────────────────────────────────────
def to_sender_lines(host, metric, result, detector="seasonal", ts=None):
    """
    产出 4 个 Trapper 值。model.status 是关键：
    预热中(1)或模型失效(2)时，触发器必须拒绝告警，否则模型一坏就是一场告警风暴。
    """
    ts = int(ts or time.time())
    status = result.get("status", STATUS_INVALID)
    lines = ["%s pacs.ai.model.status[%s,%s] %d %d" % (host, metric, detector, ts, status)]
    if status != STATUS_OK:
        return lines
    lines.append("%s pacs.ai.anomaly.score[%s,%s] %d %.1f"
                 % (host, metric, detector, ts, result.get("score", 0.0)))
    if "upper" in result:
        lines.append("%s pacs.ai.expect.upper[%s,%s] %d %.4f" % (host, metric, detector, ts, result["upper"]))
        lines.append("%s pacs.ai.expect.lower[%s,%s] %d %.4f" % (host, metric, detector, ts, result["lower"]))
    return lines


def explain(host, metric, result, detector="seasonal", context=None):
    """
    可解释性五要素（方案 F.16）：实际值与期望区间、偏离程度、判定依据、同类对比、时间上下文。
    缺任何一项都不允许上线 —— 医疗运维不接受黑箱告警。
    """
    if result.get("status") != STATUS_OK:
        return "模型状态：%s（%s）" % (result.get("status"), result.get("reason", ""))
    ctx = context or {}
    parts = ["[%s] %s · %s" % (host, metric, detector)]
    if detector == "peer_group":
        parts.append("当前 %.2f，同类对象（n=%d）中位数 %.2f，处于第 %.0f 百分位"
                     % (result["actual"], result["peers"], result["peer_median"], result["percentile"]))
    else:
        parts.append("当前 %.2f，期望区间 [%.2f, %.2f]（期望值 %.2f）"
                     % (result["actual"], result["lower"], result["upper"], result["expected"]))
        parts.append("基于最近 %d 个同相位周期" % result.get("seasons", 0))
    parts.append("稳健 z 分数 %.2f → 异常分数 %.0f" % (result["z"], result["score"]))
    if ctx.get("recent_change"):
        parts.append("时间上下文：%s" % ctx["recent_change"])
    if ctx.get("maintenance"):
        parts.append("注意：处于维护窗口内")
    return "；".join(parts)


def send(lines):
    if not lines:
        return 0
    with tempfile.NamedTemporaryFile("w", suffix=".zbx", delete=False, encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")
        path = fh.name
    try:
        proc = subprocess.run([ZBX_SENDER, "-z", ZBX_SERVER, "-T", "-i", path],
                              capture_output=True, text=True, timeout=60)
        if proc.returncode not in (0, 2):
            print("zabbix_sender rc=%s: %s" % (proc.returncode, proc.stderr.strip()), file=sys.stderr)
        return 0 if proc.returncode in (0, 2) else proc.returncode
    except FileNotFoundError:
        print("zabbix_sender not installed; %d lines dropped" % len(lines), file=sys.stderr)
        return 1
    finally:
        os.unlink(path)


SAMPLE_INPUT = """输入 JSON 结构：
{
  "period": 2016,                       // 季节周期点数（5min 粒度的一周）
  "recent_points": 2016, "baseline_points": 8064,
  "series": {                           // 每个对象的等间隔时序，最后一点为当前值
     "tenant-hosp-0312": {"pacs.view.ttfi.p95": [1.1, 1.2, ...]},
     "tenant-hosp-0455": {"pacs.view.ttfi.p95": [...]}
  },
  "exclude": {"tenant-hosp-0312": [12, 13]}   // 维护窗口/已确认故障的下标
}"""


def run_scoring(payload):
    period = int(payload.get("period") or 0)
    recent_points = int(payload.get("recent_points") or 0)
    baseline_points = int(payload.get("baseline_points") or 0)
    exclude_map = payload.get("exclude") or {}
    lines, notes = [], []

    peer_input = {}
    for host, metrics in (payload.get("series") or {}).items():
        for metric, series in metrics.items():
            excl = set(exclude_map.get(host, []))
            if period > 0:
                res = detect_seasonal(series, period, excl)
                lines += to_sender_lines(host, metric, res, "seasonal")
                if res.get("score", 0) > 0:
                    notes.append(explain(host, metric, res, "seasonal"))
            if recent_points and baseline_points:
                drift = detect_drift(series, recent_points, baseline_points)
                lines += to_sender_lines(host, metric, drift, "drift")
            if series and series[-1] is not None:
                peer_input.setdefault(metric, {})[host] = series[-1]

    for metric, current in peer_input.items():
        for host, res in detect_peer_group(current).items():
            lines += to_sender_lines(host, metric, res, "peer_group")
            if res.get("score", 0) > 0:
                notes.append(explain(host, metric, res, "peer_group"))
    return lines, notes


# ── 自测：合成数据回归 ─────────────────────────────────────────────────────
def selftest():
    failures = []
    checks = [0]

    def check(name, cond, detail=""):
        checks[0] += 1
        if not cond:
            failures.append("%s %s" % (name, detail))

    # 构造 6 周、5 分钟粒度过重会拖慢自测，用"小时粒度 + 周周期"等价验证
    period = 24 * 7
    weeks = 6

    def synth(n, anomaly_at=None, anomaly_factor=1.0, drift_from=None, drift_factor=1.0):
        out = []
        for i in range(n):
            hour, dow = i % 24, (i // 24) % 7
            base = 100.0
            base *= 0.15 if hour < 7 else (1.0 if hour < 18 else 0.4)     # 日周期
            base *= 0.25 if dow >= 5 else 1.0                              # 周周期
            base *= 1 + 0.02 * math.sin(i / 3.0)                           # 温和噪声（确定性，保证可复现）
            if drift_from is not None and i >= drift_from:
                base *= 1 + (drift_factor - 1) * (i - drift_from) / float(n - drift_from)
            if anomaly_at is not None and i == anomaly_at:
                base *= anomaly_factor
            out.append(round(base, 3))
        return out

    n = period * weeks

    # 1. 正常点不应报异常
    normal = synth(n)
    r = detect_seasonal(normal, period)
    check("seasonal-normal-status", r["status"] == STATUS_OK, r)
    check("seasonal-normal-score", r["score"] == 0.0, r)
    check("seasonal-bounds", r["lower"] < r["actual"] < r["upper"], r)

    # 2. 业务量骤降 80% 必须报高分（工作时段的"静默故障"）
    idx = n - 1
    while not (10 <= idx % 24 <= 16 and (idx // 24) % 7 < 5):   # 落在工作日白天
        idx -= 1
    dropped = synth(n)[:idx + 1]
    dropped[-1] = round(dropped[-1] * 0.2, 3)
    r2 = detect_seasonal(dropped, period)
    check("seasonal-drop-status", r2["status"] == STATUS_OK, r2)
    check("seasonal-drop-score", r2["score"] >= 80, r2)
    check("seasonal-drop-direction", r2["z"] < 0, r2)

    # 3. 数据不足 → 预热中，绝不能出分
    r3 = detect_seasonal(synth(period + 5), period)
    check("seasonal-warmup", r3["status"] == STATUS_WARMUP, r3)
    check("seasonal-warmup-nolines",
          to_sender_lines("h", "m", r3) == ["h pacs.ai.model.status[m,seasonal] %d 1" % int(time.time())]
          or len(to_sender_lines("h", "m", r3)) == 1, r3)

    # 4. 恒定序列不得因 MAD=0 而 z 爆炸
    r4 = detect_seasonal([50.0] * (period * 3), period)
    check("seasonal-constant", r4["status"] == STATUS_OK and r4["score"] == 0.0, r4)
    flat = [50.0] * (period * 3 - 1) + [50.4]        # 0.8% 波动，仍在 1% 下限内
    r5 = detect_seasonal(flat, period)
    check("seasonal-constant-small-change", r5["score"] == 0.0, r5)

    # 5. 群体离群：20 家医院 TTFI 约 1.8s，一家 6.5s
    peers = {"tenant-%03d" % i: 1.8 + 0.05 * ((i % 7) - 3) for i in range(20)}
    peers["tenant-bad"] = 6.5
    pg = detect_peer_group(peers)
    check("peer-bad-score", pg["tenant-bad"]["score"] >= 90, pg["tenant-bad"])
    check("peer-bad-pct", pg["tenant-bad"]["percentile"] >= 95, pg["tenant-bad"])
    check("peer-normal-score", all(v["score"] == 0.0 for k, v in pg.items() if k != "tenant-bad"),
          {k: v["score"] for k, v in pg.items() if v["score"] > 0})
    check("peer-warmup", all(v["status"] == STATUS_WARMUP
                             for v in detect_peer_group({"a": 1.0, "b": 1.1}).values()))

    # 6. 缓慢劣化：静态阈值完全漏报的场景
    slow = synth(n, drift_from=n - period * 3, drift_factor=2.0)
    d = detect_drift(slow, recent_points=period, baseline_points=period * 3)
    check("drift-detected", d["status"] == STATUS_OK and d["score"] > 0, d)
    check("drift-positive", d["relative_drift_pct"] > 25, d)
    d2 = detect_drift(synth(n), recent_points=period, baseline_points=period * 3)
    check("drift-stable", d2["score"] == 0.0, d2)

    # 7. 写回格式与状态守卫
    lines_ok = to_sender_lines("tenant-hosp-0312", "pacs.ingest.study.rate", r2, "seasonal", ts=1700000000)
    check("lines-count", len(lines_ok) == 4, lines_ok)
    check("lines-status", "pacs.ai.model.status[pacs.ingest.study.rate,seasonal] 1700000000 0" in lines_ok[0], lines_ok)
    check("lines-score", any("pacs.ai.anomaly.score" in l for l in lines_ok), lines_ok)
    check("lines-bounds", sum("pacs.ai.expect" in l for l in lines_ok) == 2, lines_ok)
    invalid_lines = to_sender_lines("h", "m", {"status": STATUS_INVALID}, "seasonal", ts=1700000000)
    check("lines-invalid-guard", len(invalid_lines) == 1 and invalid_lines[0].endswith(" 2"), invalid_lines)

    # 8. 可解释性五要素齐备
    text = explain("tenant-hosp-0312", "pacs.ingest.study.rate", r2, "seasonal",
                   {"recent_change": "2 小时前 dicom-gateway 发版 v2.14.3"})
    for token in ("期望区间", "同相位周期", "z 分数", "异常分数", "时间上下文"):
        check("explain-%s" % token, token in text, text)

    # 9. 端到端打分入口
    payload = {"period": period, "recent_points": period, "baseline_points": period * 3,
               "series": {"tenant-a": {"pacs.view.ttfi.p95": dropped}}}
    e2e_lines, e2e_notes = run_scoring(payload)
    check("e2e-lines", len(e2e_lines) >= 5, e2e_lines[:3])
    check("e2e-notes", len(e2e_notes) >= 1, e2e_notes)

    if failures:
        print("SELFTEST FAILED (%d)" % len(failures))
        for f in failures:
            print(" ✗ %s" % (f,))
        return 1
    print("SELFTEST PASSED — %d 项断言（季节基线 / 群体离群 / 缓慢劣化 / 状态守卫 / 写回格式 / 可解释性 / 端到端）"
          % checks[0])
    return 0


def main():
    parser = argparse.ArgumentParser(description="PACS metric anomaly detector",
                                     epilog=SAMPLE_INPUT,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--selftest", action="store_true")
    parser.add_argument("--score", action="store_true")
    parser.add_argument("--input", help="输入 JSON 文件；'-' 表示标准输入")
    parser.add_argument("--send", action="store_true", help="推送到 Zabbix（否则打印）")
    args = parser.parse_args()

    if args.selftest:
        return selftest()
    if not args.score:
        parser.print_help()
        return 0

    src = sys.stdin if (args.input in (None, "-")) else open(args.input, encoding="utf-8")
    payload = json.load(src)
    lines, notes = run_scoring(payload)
    for note in notes:
        print(note, file=sys.stderr)
    if args.send:
        return send(lines)
    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    sys.exit(main())
