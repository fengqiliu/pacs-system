package com.pacs.system.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 检查 DTO
 */
@Data
public class StudyDTO {

    private Long id;
    private String studyInstanceUid;
    private String patientId;
    private String patientName;
    private String patientSex;
    private String patientBirthDate;
    private String studyDate;
    private String studyTime;
    private String studyDescription;
    private String institutionName;
    private String modalitiesInStudy;
    private String accessionNumber;
    private String requestingPhysician;
    private String performingPhysician;
    private String reportStatus;
    private String reportContent;
    private String auditDoctor;
    private LocalDateTime auditTime;
    private LocalDateTime createdAt;

    /** 序列列表 */
    private List<SeriesDTO> seriesList;
}
