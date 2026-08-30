#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成 C-STORE 拨测用的合成 DICOM 文件（绝不使用真实患者数据）。

用法：
    pip install pydicom numpy
    ./make_probe_dataset.py --out ./probe-data/probe.dcm

产物特征：
    PatientID   = ZBXPROBE
    PatientName = ZBXPROBE^TEST
    像素        = 64x64 合成灰阶渐变
    UID         = 每次生成新的随机 UID（避免与既有数据冲突）
"""

import argparse
import datetime

from pydicom.dataset import Dataset, FileMetaDataset
from pydicom.uid import ExplicitVRLittleEndian, generate_uid, SecondaryCaptureImageStorage

PROBE_PATIENT_ID = "ZBXPROBE"


def build(out_path):
    try:
        import numpy as np
    except ImportError:
        raise SystemExit("numpy is required: pip install numpy")

    now = datetime.datetime.now()

    meta = FileMetaDataset()
    meta.MediaStorageSOPClassUID = SecondaryCaptureImageStorage
    meta.MediaStorageSOPInstanceUID = generate_uid()
    meta.TransferSyntaxUID = ExplicitVRLittleEndian
    meta.ImplementationVersionName = "ZBX_PROBE_1_0"

    ds = Dataset()
    ds.file_meta = meta
    ds.preamble = b"\0" * 128

    # 患者与检查标识：全部为合成常量，不含任何真实信息
    ds.PatientID = PROBE_PATIENT_ID
    ds.PatientName = "ZBXPROBE^TEST"
    ds.PatientBirthDate = ""
    ds.PatientSex = "O"
    ds.AccessionNumber = "ZBXPROBE"
    ds.StudyDescription = "Zabbix synthetic probe study"
    ds.SeriesDescription = "Zabbix synthetic probe series"
    ds.Modality = "OT"

    ds.StudyInstanceUID = generate_uid()
    ds.SeriesInstanceUID = generate_uid()
    ds.SOPInstanceUID = meta.MediaStorageSOPInstanceUID
    ds.SOPClassUID = SecondaryCaptureImageStorage
    ds.StudyDate = now.strftime("%Y%m%d")
    ds.StudyTime = now.strftime("%H%M%S")
    ds.SeriesNumber = 1
    ds.InstanceNumber = 1

    # 64x64 合成灰阶渐变
    rows = cols = 64
    gradient = np.tile(np.linspace(0, 255, cols, dtype="uint8"), (rows, 1))
    ds.Rows, ds.Columns = rows, cols
    ds.SamplesPerPixel = 1
    ds.PhotometricInterpretation = "MONOCHROME2"
    ds.BitsAllocated = 8
    ds.BitsStored = 8
    ds.HighBit = 7
    ds.PixelRepresentation = 0
    ds.PixelData = gradient.tobytes()

    ds.is_little_endian = True
    ds.is_implicit_VR = False
    ds.save_as(out_path, write_like_original=False)
    print("wrote %s (StudyInstanceUID=%s)" % (out_path, ds.StudyInstanceUID))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="./probe-data/probe.dcm")
    args = parser.parse_args()
    build(args.out)
