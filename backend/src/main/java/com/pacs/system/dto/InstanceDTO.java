package com.pacs.system.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 实例 DTO
 */
@Data
public class InstanceDTO {

    private Long id;
    private String sopInstanceUid;
    private String sopClassUid;
    private String seriesInstanceUid;
    private Integer instanceNumber;
    private String filePath;
    private Long fileSize;
    private Integer rows;
    private Integer columns;
    private Integer samplesPerPixel;
    private Integer bitsAllocated;
    private String thumbnailPath;
    private LocalDateTime createdAt;

    /** 文件大小 (格式化) */
    private String fileSizeFormatted;

    /** 图像尺寸 */
    private String dimension;
}
