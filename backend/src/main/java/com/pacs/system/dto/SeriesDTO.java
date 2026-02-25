package com.pacs.system.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 序列 DTO
 */
@Data
public class SeriesDTO {

    private Long id;
    private String seriesInstanceUid;
    private String studyInstanceUid;
    private Integer seriesNumber;
    private String seriesDescription;
    private String modality;
    private String modalityName;
    private String seriesDate;
    private String seriesTime;
    private String bodyPartExamined;
    private String manufacturer;
    private String stationName;
    private Integer instanceCount;
    private LocalDateTime createdAt;

    /** 实例列表 */
    private List<InstanceDTO> instances;
}
