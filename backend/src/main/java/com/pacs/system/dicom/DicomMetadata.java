package com.pacs.system.dicom;

import lombok.Data;

/**
 * DICOM 元数据
 */
@Data
public class DicomMetadata {

    // 患者信息
    private String patientId;
    private String patientName;
    private String patientSex;
    private String patientBirthDate;
    
    // 检查信息
    private String studyInstanceUID;
    private String studyDate;
    private String studyTime;
    private String studyDescription;
    private String accessionNumber;
    private String modalitiesInStudy;
    
    // 序列信息
    private String seriesInstanceUID;
    private Integer seriesNumber;
    private String seriesDescription;
    private String modality;
    private String seriesDate;
    private String seriesTime;
    private String bodyPartExamined;
    
    // 实例信息
    private String sopInstanceUID;
    private String sopClassUID;
    private Integer instanceNumber;
    
    // 设备信息
    private String stationName;
    private String manufacturer;
    private String institutionName;
    
    // 图像信息
    private Integer rows;
    private Integer columns;
    private Integer samplesPerPixel;
    private Integer bitsAllocated;
    
    /**
     * 获取模态类型中文描述
     */
    public String getModalityName() {
        if (modality == null) {
            return "未知";
        }
        return switch (modality.toUpperCase()) {
            case "CT" -> "计算机断层扫描";
            case "MR" -> "磁共振成像";
            case "CR" -> "计算机 X 线摄影";
            case "DR" -> "数字 X 线摄影";
            case "US" -> "超声";
            case "NM" -> "核医学";
            case "MG" -> "乳腺 X 线";
            case "DX" -> "数字 X 射线";
            case "RF" -> "射频成像";
            case "XA" -> "X 射线血管造影";
            case "PT" -> "正电子发射断层扫描";
            case "OT" -> "其他";
            default -> modality;
        };
    }
}
