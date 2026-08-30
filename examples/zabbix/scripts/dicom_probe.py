#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
DICOM 服务主动拨测脚本（Zabbix External check）

用途
    对 PACS 的 DICOM SCP 端点执行 C-ECHO / C-FIND / C-STORE / C-MOVE 拨测，
    以单个 JSON 返回全部结果，由 Zabbix 主项采集、依赖项拆分为多个监控项。

Zabbix 配置示例（模板 T-BIZ-DICOM-Endpoint）
    监控项类型：External check
    Key: dicom_probe.py[-H,{$DICOM.HOST},-P,{$DICOM.PORT},-A,{$DICOM.AET},
                        -c,{$DICOM.CALLING_AET},--checks,{$DICOM.CHECKS}]
    类型：Text，间隔 {$DICOM.PROBE.INTERVAL}，超时 30s（Zabbix 7.0 支持按项超时）

合规约束
    - 只使用合成测试数据（PatientID/PatientName 固定为 ZBXPROBE），
      绝不查询或推送真实患者影像；
    - 输出 JSON 中不包含任何患者标识字段。

依赖
    pip install pynetdicom pydicom
    未安装依赖时脚本仍可运行，自动降级为 TCP 端口探测。

退出码
    始终为 0（保证 Zabbix 拿到 JSON 而非 "unsupported"），失败信息在 JSON 内。
"""

import argparse
import json
import os
import socket
import sys
import time

PROBE_VERSION = "1.0.0"
DEFAULT_CALLING_AET = "ZBX_PROBE"
# 合成测试数据的固定标识（被测 PACS 需为该 PatientID 预置一条测试 Study）
PROBE_PATIENT_ID = "ZBXPROBE"

try:
    from pydicom.dataset import Dataset
    from pydicom import dcmread
    from pynetdicom import AE
    from pynetdicom.sop_class import (
        Verification,
        StudyRootQueryRetrieveInformationModelFind,
        StudyRootQueryRetrieveInformationModelMove,
    )
    HAVE_PYNETDICOM = True
except ImportError:  # 降级模式
    HAVE_PYNETDICOM = False


def _now_ms():
    return time.time() * 1000.0


def _result(success, rtt_ms, status=None, error=None, extra=None):
    """统一的单项结果结构。status 采用 DICOM 状态码（0 表示 Success）。"""
    item = {
        "success": 1 if success else 0,
        "rtt_ms": round(rtt_ms, 2),
        "status": status if status is not None else (0 if success else -1),
        "error": error or "",
    }
    if extra:
        item.update(extra)
    return item


def check_tcp(host, port, timeout):
    """TCP 端口连通性 —— 用于区分“网络不通”与“DICOM 服务异常”。"""
    started = _now_ms()
    try:
        with socket.create_connection((host, int(port)), timeout=timeout):
            return _result(True, _now_ms() - started)
    except Exception as exc:  # noqa: BLE001 - 探测脚本需捕获所有异常
        return _result(False, _now_ms() - started, error=str(exc))


def _associate(host, port, called_aet, calling_aet, contexts, timeout):
    ae = AE(ae_title=calling_aet)
    ae.acse_timeout = timeout
    ae.dimse_timeout = timeout
    ae.network_timeout = timeout
    for ctx in contexts:
        ae.add_requested_context(ctx)
    return ae.associate(host, int(port), ae_title=called_aet)


def check_cecho(host, port, called_aet, calling_aet, timeout):
    started = _now_ms()
    assoc = None
    try:
        assoc = _associate(host, port, called_aet, calling_aet, [Verification], timeout)
        if not assoc.is_established:
            return _result(False, _now_ms() - started, error="association rejected/aborted")
        status = assoc.send_c_echo()
        code = int(status.Status) if status else -1
        return _result(code == 0x0000, _now_ms() - started, status=code)
    except Exception as exc:  # noqa: BLE001
        return _result(False, _now_ms() - started, error=str(exc))
    finally:
        if assoc is not None and assoc.is_established:
            assoc.release()


def check_cfind(host, port, called_aet, calling_aet, timeout):
    """按测试 PatientID 做 STUDY 级 C-FIND，验证查询链路与元数据库。"""
    started = _now_ms()
    assoc = None
    try:
        assoc = _associate(
            host, port, called_aet, calling_aet,
            [StudyRootQueryRetrieveInformationModelFind], timeout,
        )
        if not assoc.is_established:
            return _result(False, _now_ms() - started, error="association rejected/aborted")

        query = Dataset()
        query.QueryRetrieveLevel = "STUDY"
        query.PatientID = PROBE_PATIENT_ID
        query.StudyInstanceUID = ""
        query.StudyDate = ""
        query.ModalitiesInStudy = ""

        matched, last_code = 0, 0
        for status, identifier in assoc.send_c_find(
            query, StudyRootQueryRetrieveInformationModelFind
        ):
            if not status:
                last_code = -1
                break
            last_code = int(status.Status)
            # 0xFF00/0xFF01 = Pending（有一条匹配记录）
            if last_code in (0xFF00, 0xFF01) and identifier is not None:
                matched += 1
        ok = last_code == 0x0000
        return _result(ok, _now_ms() - started, status=last_code, extra={"matched": matched})
    except Exception as exc:  # noqa: BLE001
        return _result(False, _now_ms() - started, error=str(exc))
    finally:
        if assoc is not None and assoc.is_established:
            assoc.release()


def check_cstore(host, port, called_aet, calling_aet, timeout, dataset_path):
    """推送一张合成测试影像，验证接收链路端到端可写。"""
    started = _now_ms()
    if not dataset_path or not os.path.isfile(dataset_path):
        return _result(False, 0.0, error="probe dataset not found: %s" % dataset_path)
    assoc = None
    try:
        ds = dcmread(dataset_path)
        assoc = _associate(
            host, port, called_aet, calling_aet, [ds.SOPClassUID], timeout
        )
        if not assoc.is_established:
            return _result(False, _now_ms() - started, error="association rejected/aborted")
        status = assoc.send_c_store(ds)
        code = int(status.Status) if status else -1
        return _result(code == 0x0000, _now_ms() - started, status=code)
    except Exception as exc:  # noqa: BLE001
        return _result(False, _now_ms() - started, error=str(exc))
    finally:
        if assoc is not None and assoc.is_established:
            assoc.release()


def check_cmove(host, port, called_aet, calling_aet, timeout, move_dest_aet):
    """请求把测试 Study 移动到指定目的 AE，验证检索链路。"""
    started = _now_ms()
    if not move_dest_aet:
        return _result(False, 0.0, error="move destination AE not configured")
    assoc = None
    try:
        assoc = _associate(
            host, port, called_aet, calling_aet,
            [StudyRootQueryRetrieveInformationModelMove], timeout,
        )
        if not assoc.is_established:
            return _result(False, _now_ms() - started, error="association rejected/aborted")

        query = Dataset()
        query.QueryRetrieveLevel = "STUDY"
        query.PatientID = PROBE_PATIENT_ID
        query.StudyInstanceUID = ""

        completed, failed, last_code = 0, 0, 0
        for status, _ in assoc.send_c_move(
            query, move_dest_aet, StudyRootQueryRetrieveInformationModelMove
        ):
            if not status:
                last_code = -1
                break
            last_code = int(status.Status)
            completed = int(getattr(status, "NumberOfCompletedSuboperations", completed) or completed)
            failed = int(getattr(status, "NumberOfFailedSuboperations", failed) or failed)
        ok = last_code == 0x0000 and failed == 0
        return _result(
            ok, _now_ms() - started, status=last_code,
            extra={"completed": completed, "failed": failed},
        )
    except Exception as exc:  # noqa: BLE001
        return _result(False, _now_ms() - started, error=str(exc))
    finally:
        if assoc is not None and assoc.is_established:
            assoc.release()


def main():
    parser = argparse.ArgumentParser(description="DICOM probe for Zabbix")
    parser.add_argument("-H", "--host", required=True, help="被测 SCP 地址")
    parser.add_argument("-P", "--port", required=True, type=int, help="被测 SCP 端口")
    parser.add_argument("-A", "--aet", required=True, help="被测 SCP AE Title")
    parser.add_argument("-c", "--calling-aet", default=DEFAULT_CALLING_AET, help="拨测方 AE Title")
    parser.add_argument("-t", "--timeout", type=float, default=10.0, help="单次操作超时（秒）")
    parser.add_argument("--checks", default="tcp,cecho",
                        help="逗号分隔：tcp,cecho,cfind,cstore,cmove")
    parser.add_argument("--dataset", default="/etc/zabbix/probe/probe.dcm",
                        help="C-STORE 使用的合成测试 DICOM 文件")
    parser.add_argument("--move-dest", default="", help="C-MOVE 目的 AE Title")
    args = parser.parse_args()

    started = _now_ms()
    out = {
        "ts": int(time.time()),
        "probe_version": PROBE_VERSION,
        "target": {"host": args.host, "port": args.port, "aet": args.aet},
        "degraded": 0,
    }

    requested = [c.strip().lower() for c in args.checks.split(",") if c.strip()]

    # TCP 探测始终可用，作为"链路 vs 服务"的判据
    if "tcp" in requested or not HAVE_PYNETDICOM:
        out["tcp"] = check_tcp(args.host, args.port, args.timeout)

    if not HAVE_PYNETDICOM:
        out["degraded"] = 1
        out["error"] = "pynetdicom/pydicom not installed - DICOM checks skipped"
        # 降级时用 TCP 结果填充 cecho，保证依赖项不中断（status=-2 标识降级）
        tcp = out.get("tcp", _result(False, 0.0, error="no tcp result"))
        out["cecho"] = _result(bool(tcp["success"]), tcp["rtt_ms"], status=-2,
                               error="degraded: tcp-only probe")
        out["duration_ms"] = round(_now_ms() - started, 2)
        print(json.dumps(out, ensure_ascii=False))
        return 0

    if "cecho" in requested:
        out["cecho"] = check_cecho(args.host, args.port, args.aet, args.calling_aet, args.timeout)
    if "cfind" in requested:
        out["cfind"] = check_cfind(args.host, args.port, args.aet, args.calling_aet, args.timeout)
    if "cstore" in requested:
        out["cstore"] = check_cstore(args.host, args.port, args.aet, args.calling_aet,
                                     args.timeout, args.dataset)
    if "cmove" in requested:
        out["cmove"] = check_cmove(args.host, args.port, args.aet, args.calling_aet,
                                   args.timeout, args.move_dest)

    out["duration_ms"] = round(_now_ms() - started, 2)
    print(json.dumps(out, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:  # noqa: BLE001 - 兜底，保证输出可解析
        print(json.dumps({
            "ts": int(time.time()),
            "probe_version": PROBE_VERSION,
            "fatal": str(exc),
            "cecho": {"success": 0, "rtt_ms": 0, "status": -1, "error": str(exc)},
        }, ensure_ascii=False))
        sys.exit(0)
