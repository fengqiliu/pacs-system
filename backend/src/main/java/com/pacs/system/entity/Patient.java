package com.pacs.system.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 患者实体
 */
@Data
@Entity
@Table(name = "patient", indexes = {
    @Index(name = "idx_patient_id", columnList = "patientId"),
    @Index(name = "idx_patient_name", columnList = "patientName"),
    @Index(name = "idx_patient_birth_date", columnList = "patientBirthDate")
})
public class Patient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 患者 ID */
    @Column(name = "patient_id", length = 64, nullable = false)
    private String patientId;

    /** 患者姓名 */
    @Column(name = "patient_name", length = 256)
    private String patientName;

    /** 患者姓名拼音 */
    @Column(name = "patient_name_pinyin", length = 256)
    private String patientNamePinyin;

    /** 性别 */
    @Column(name = "patient_sex", length = 8)
    private String patientSex;

    /** 出生日期 */
    @Column(name = "patient_birth_date", length = 16)
    private String patientBirthDate;

    /** 年龄 */
    @Column(name = "patient_age", length = 16)
    private String patientAge;

    /** 电话号码 */
    @Column(name = "phone", length = 32)
    private String phone;

    /** 地址 */
    @Column(name = "address", length = 512)
    private String address;

    /** 身份证号 */
    @Column(name = "id_card", length = 64)
    private String idCard;

    /** 医保卡号 */
    @Column(name = "insurance_card", length = 64)
    private String insuranceCard;

    /** 创建时间 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
