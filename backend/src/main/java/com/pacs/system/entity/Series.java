package com.pacs.system.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 序列实体 (Series)
 */
@Data
@Entity
@Table(name = "series", indexes = {
    @Index(name = "idx_series_uid", columnList = "seriesInstanceUid"),
    @Index(name = "idx_study_uid", columnList = "studyInstanceUid"),
    @Index(name = "idx_modality", columnList = "modality")
})
public class Series {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Series Instance UID */
    @Column(name = "series_instance_uid", length = 128, nullable = false, unique = true)
    private String seriesInstanceUid;

    /** Study Instance UID */
    @Column(name = "study_instance_uid", length = 128, nullable = false)
    private String studyInstanceUid;

    /** 序列号 */
    @Column(name = "series_number")
    private Integer seriesNumber;

    /** 序列描述 */
    @Column(name = "series_description", length = 512)
    private String seriesDescription;

    /** 模态类型 */
    @Column(name = "modality", length = 16, nullable = false)
    private String modality;

    /** 序列日期 */
    @Column(name = "series_date", length = 16)
    private String seriesDate;

    /** 序列时间 */
    @Column(name = "series_time", length = 16)
    private String seriesTime;

    /** 检查部位 */
    @Column(name = "body_part_examined", length = 128)
    private String bodyPartExamined;

    /** 制造商 */
    @Column(name = "manufacturer", length = 256)
    private String manufacturer;

    /** 设备名称 */
    @Column(name = "station_name", length = 256)
    private String stationName;

    /** 图像数量 */
    @Column(name = "instance_count", nullable = false)
    private Integer instanceCount = 0;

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
}
