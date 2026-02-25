package com.pacs.system.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 检查实体 (Study)
 */
@Data
@Entity
@Table(name = "study", indexes = {
    @Index(name = "idx_study_uid", columnList = "studyInstanceUid"),
    @Index(name = "idx_patient_id", columnList = "patientId"),
    @Index(name = "idx_study_date", columnList = "studyDate"),
    @Index(name = "idx_accession_number", columnList = "accessionNumber")
})
public class Study {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Study Instance UID */
    @Column(name = "study_instance_uid", length = 128, nullable = false, unique = true)
    private String studyInstanceUid;

    /** 患者 ID */
    @Column(name = "patient_id", length = 64, nullable = false)
    private String patientId;

    /** 患者姓名 */
    @Column(name = "patient_name", length = 256)
    private String patientName;

    /** 患者性别 */
    @Column(name = "patient_sex", length = 8)
    private String patientSex;

    /** 患者出生日期 */
    @Column(name = "patient_birth_date", length = 16)
    private String patientBirthDate;

    /** 检查日期 */
    @Column(name = "study_date", length = 16)
    private String studyDate;

    /** 检查时间 */
    @Column(name = "study_time", length = 16)
    private String studyTime;

    /** 检查描述 */
    @Column(name = "study_description", length = 512)
    private String studyDescription;

    /** 检查机构名称 */
    @Column(name = "institution_name", length = 256)
    private String institutionName;

    /** 模态类型 */
    @Column(name = "modalities_in_study", length = 64)
    private String modalitiesInStudy;

    /** 申请号 */
    @Column(name = "accession_number", length = 128)
    private String accessionNumber;

    /** 申请医生 */
    @Column(name = "requesting_physician", length = 256)
    private String requestingPhysician;

    /** 执行医生 */
    @Column(name = "performing_physician", length = 256)
    private String performingPhysician;

    /** 报告状态：0-未报告，1-已草稿，2-已审核，3-已发布 */
    @Column(name = "report_status", nullable = false)
    @Enumerated(EnumType.ORDINAL)
    private ReportStatus reportStatus = ReportStatus.DRAFT;

    /** 报告内容 */
    @Column(name = "report_content", columnDefinition = "TEXT")
    private String reportContent;

    /** 审核医生 */
    @Column(name = "audit_doctor", length = 128)
    private String auditDoctor;

    /** 审核时间 */
    @Column(name = "audit_time")
    private LocalDateTime auditTime;

    /** 状态：0-正常，1-已删除 */
    @Column(name = "status", nullable = false)
    private Integer status = 0;

    /** 创建时间 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum ReportStatus {
        /** 未报告 */
        NONE,
        /** 已草稿 */
        DRAFT,
        /** 已审核 */
        AUDITED,
        /** 已发布 */
        PUBLISHED
    }
}
