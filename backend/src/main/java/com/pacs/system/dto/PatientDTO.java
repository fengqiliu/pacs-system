package com.pacs.system.dto;

import lombok.Data;

import java.util.List;

/**
 * 患者 DTO
 */
@Data
public class PatientDTO {

    private Long id;
    private String patientId;
    private String patientName;
    private String patientSex;
    private String patientBirthDate;
    private String patientAge;
    private String phone;
    private String address;

    /** 检查数量 */
    private Long studyCount;
}
