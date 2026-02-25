package com.pacs.system.service;

import com.pacs.system.config.BusinessException;
import com.pacs.system.dto.*;
import com.pacs.system.entity.*;
import com.pacs.system.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 检查服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StudyService {

    private final StudyRepository studyRepository;
    private final SeriesRepository seriesRepository;
    private final InstanceRepository instanceRepository;

    /**
     * 分页查询检查列表
     */
    public Page<StudyDTO> getStudies(int page, int size, StudyQuery query) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "studyDate"));
        
        Page<Study> studyPage = studyRepository.searchStudies(
                query.getPatientId(),
                query.getPatientName(),
                query.getStudyDate(),
                query.getModality(),
                query.getReportStatus(),
                pageable
        );

        return studyPage.map(this::convertToDTO);
    }

    /**
     * 根据 ID 获取检查详情
     */
    public StudyDTO getStudyById(Long id) {
        Study study = studyRepository.findById(id)
                .orElseThrow(() -> new BusinessException(SysErrorCode.STD_NOT_FOUND));
        return convertToDTO(study);
    }

    /**
     * 根据 Study UID 获取检查详情
     */
    public StudyDTO getStudyByUid(String studyInstanceUid) {
        Study study = studyRepository.findByStudyInstanceUid(studyInstanceUid)
                .orElseThrow(() -> new BusinessException(SysErrorCode.STD_NOT_FOUND));
        return convertToDTO(study);
    }

    /**
     * 获取患者的所有检查
     */
    public List<StudyDTO> getStudiesByPatientId(String patientId) {
        List<Study> studies = studyRepository.findByPatientIdOrderByStudyDateDesc(patientId);
        return studies.stream().map(this::convertToDTO).collect(Collectors.toList());
    }

    /**
     * 更新报告
     */
    @Transactional
    public StudyDTO updateReport(Long id, String reportContent) {
        Study study = studyRepository.findById(id)
                .orElseThrow(() -> new BusinessException(SysErrorCode.STD_NOT_FOUND));
        
        study.setReportContent(reportContent);
        study.setReportStatus(Study.ReportStatus.DRAFT);
        
        Study saved = studyRepository.save(study);
        log.info("检查报告已更新：{}", id);
        return convertToDTO(saved);
    }

    /**
     * 提交报告
     */
    @Transactional
    public StudyDTO submitReport(Long id, String doctorName) {
        Study study = studyRepository.findById(id)
                .orElseThrow(() -> new BusinessException(SysErrorCode.STD_NOT_FOUND));
        
        study.setReportStatus(Study.ReportStatus.AUDITED);
        study.setAuditDoctor(doctorName);
        study.setAuditTime(java.time.LocalDateTime.now());
        
        Study saved = studyRepository.save(study);
        log.info("检查报告已提交：{}", id);
        return convertToDTO(saved);
    }

    /**
     * 转换为 DTO
     */
    private StudyDTO convertToDTO(Study study) {
        StudyDTO dto = new StudyDTO();
        dto.setId(study.getId());
        dto.setStudyInstanceUid(study.getStudyInstanceUid());
        dto.setPatientId(study.getPatientId());
        dto.setPatientName(study.getPatientName());
        dto.setPatientSex(study.getPatientSex());
        dto.setPatientBirthDate(study.getPatientBirthDate());
        dto.setStudyDate(study.getStudyDate());
        dto.setStudyTime(study.getStudyTime());
        dto.setStudyDescription(study.getStudyDescription());
        dto.setInstitutionName(study.getInstitutionName());
        dto.setModalitiesInStudy(study.getModalitiesInStudy());
        dto.setAccessionNumber(study.getAccessionNumber());
        dto.setRequestingPhysician(study.getRequestingPhysician());
        dto.setPerformingPhysician(study.getPerformingPhysician());
        dto.setReportStatus(study.getReportStatus().name());
        dto.setReportContent(study.getReportContent());
        dto.setAuditDoctor(study.getAuditDoctor());
        dto.setAuditTime(study.getAuditTime());
        dto.setCreatedAt(study.getCreatedAt());

        // 加载序列列表
        List<Series> seriesList = seriesRepository.findByStudyInstanceUidOrderBySeriesNumber(
                study.getStudyInstanceUid());
        dto.setSeriesList(seriesList.stream().map(this::convertSeriesToDTO).collect(Collectors.toList()));

        return dto;
    }

    /**
     * 转换为 Series DTO
     */
    private SeriesDTO convertSeriesToDTO(Series series) {
        SeriesDTO dto = new SeriesDTO();
        dto.setId(series.getId());
        dto.setSeriesInstanceUid(series.getSeriesInstanceUid());
        dto.setStudyInstanceUid(series.getStudyInstanceUid());
        dto.setSeriesNumber(series.getSeriesNumber());
        dto.setSeriesDescription(series.getSeriesDescription());
        dto.setModality(series.getModality());
        dto.setModalityName(series.getModalityName());
        dto.setSeriesDate(series.getSeriesDate());
        dto.setSeriesTime(series.getSeriesTime());
        dto.setBodyPartExamined(series.getBodyPartExamined());
        dto.setManufacturer(series.getManufacturer());
        dto.setStationName(series.getStationName());
        dto.setInstanceCount(series.getInstanceCount());
        dto.setCreatedAt(series.getCreatedAt());

        // 加载实例列表
        List<Instance> instances = instanceRepository.findBySeriesInstanceUidOrderByInstanceNumber(
                series.getSeriesInstanceUid());
        dto.setInstances(instances.stream().map(this::convertInstanceToDTO).collect(Collectors.toList()));

        return dto;
    }

    /**
     * 转换为 Instance DTO
     */
    private InstanceDTO convertInstanceToDTO(Instance instance) {
        InstanceDTO dto = new InstanceDTO();
        dto.setId(instance.getId());
        dto.setSopInstanceUid(instance.getSopInstanceUid());
        dto.setSopClassUid(instance.getSopClassUid());
        dto.setSeriesInstanceUid(instance.getSeriesInstanceUid());
        dto.setInstanceNumber(instance.getInstanceNumber());
        dto.setFilePath(instance.getFilePath());
        dto.setFileSize(instance.getFileSize());
        dto.setRows(instance.getRows());
        dto.setColumns(instance.getColumns());
        dto.setSamplesPerPixel(instance.getSamplesPerPixel());
        dto.setBitsAllocated(instance.getBitsAllocated());
        dto.setThumbnailPath(instance.getThumbnailPath());
        dto.setCreatedAt(instance.getCreatedAt());

        // 格式化文件大小
        if (instance.getFileSize() != null) {
            dto.setFileSizeFormatted(formatFileSize(instance.getFileSize()));
        }

        // 图像尺寸
        if (instance.getRows() != null && instance.getColumns() != null) {
            dto.setDimension(instance.getColumns() + " x " + instance.getRows());
        }

        return dto;
    }

    /**
     * 格式化文件大小
     */
    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.2f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
        return String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    /**
     * 检查查询条件
     */
    @lombok.Data
    public static class StudyQuery {
        private String patientId;
        private String patientName;
        private String studyDate;
        private String modality;
        private Study.ReportStatus reportStatus;
    }
}
