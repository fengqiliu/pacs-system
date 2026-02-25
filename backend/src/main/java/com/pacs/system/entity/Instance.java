package com.pacs.system.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 实例实体 (Instance)
 * 代表单个 DICOM 文件/图像
 */
@Data
@Entity
@Table(name = "instance", indexes = {
    @Index(name = "idx_sop_uid", columnList = "sopInstanceUid"),
    @Index(name = "idx_series_uid", columnList = "seriesInstanceUid"),
    @Index(name = "idx_file_path", columnList = "filePath")
})
public class Instance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** SOP Instance UID */
    @Column(name = "sop_instance_uid", length = 128, nullable = false, unique = true)
    private String sopInstanceUid;

    /** SOP Class UID */
    @Column(name = "sop_class_uid", length = 128)
    private String sopClassUid;

    /** Series Instance UID */
    @Column(name = "series_instance_uid", length = 128, nullable = false)
    private String seriesInstanceUid;

    /** 实例号 */
    @Column(name = "instance_number")
    private Integer instanceNumber;

    /** 文件存储路径 */
    @Column(name = "file_path", length = 1024)
    private String filePath;

    /** 文件大小 (字节) */
    @Column(name = "file_size")
    private Long fileSize;

    /** 图像行数 (高度) */
    @Column(name = "rows")
    private Integer rows;

    /** 图像列数 (宽度) */
    @Column(name = "columns")
    private Integer columns;

    /** 每样本像素数 */
    @Column(name = "samples_per_pixel")
    private Integer samplesPerPixel;

    /** 每样本位数 */
    @Column(name = "bits_allocated")
    private Integer bitsAllocated;

    /** 缩略图路径 */
    @Column(name = "thumbnail_path", length = 1024)
    private String thumbnailPath;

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
