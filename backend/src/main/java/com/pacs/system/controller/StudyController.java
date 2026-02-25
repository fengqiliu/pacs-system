package com.pacs.system.controller;

import com.pacs.system.dto.ApiResponse;
import com.pacs.system.dto.StudyDTO;
import com.pacs.system.service.StudyService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

/**
 * 检查管理控制器
 */
@RestController
@RequestMapping("/studies")
@RequiredArgsConstructor
public class StudyController {

    private final StudyService studyService;

    /**
     * 分页查询检查列表
     */
    @GetMapping
    public ApiResponse<Page<StudyDTO>> getStudies(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String patientId,
            @RequestParam(required = false) String patientName,
            @RequestParam(required = false) String studyDate,
            @RequestParam(required = false) String modality,
            @RequestParam(required = false) String reportStatus) {
        
        StudyService.StudyQuery query = new StudyService.StudyQuery();
        query.setPatientId(patientId);
        query.setPatientName(patientName);
        query.setStudyDate(studyDate);
        query.setModality(modality);
        if (reportStatus != null) {
            query.setReportStatus(com.pacs.system.entity.Study.ReportStatus.valueOf(reportStatus));
        }
        
        return ApiResponse.ok(studyService.getStudies(page, size, query));
    }

    /**
     * 根据 ID 获取检查详情
     */
    @GetMapping("/{id}")
    public ApiResponse<StudyDTO> getStudy(@PathVariable Long id) {
        return ApiResponse.ok(studyService.getStudyById(id));
    }

    /**
     * 根据 Study UID 获取检查详情
     */
    @GetMapping("/uid/{studyInstanceUid}")
    public ApiResponse<StudyDTO> getStudyByUid(@PathVariable String studyInstanceUid) {
        return ApiResponse.ok(studyService.getStudyByUid(studyInstanceUid));
    }

    /**
     * 获取患者的所有检查
     */
    @GetMapping("/patient/{patientId}")
    public ApiResponse<java.util.List<StudyDTO>> getStudiesByPatientId(@PathVariable String patientId) {
        return ApiResponse.ok(studyService.getStudiesByPatientId(patientId));
    }

    /**
     * 更新报告
     */
    @PutMapping("/{id}/report")
    public ApiResponse<StudyDTO> updateReport(
            @PathVariable Long id,
            @RequestBody ReportRequest request) {
        return ApiResponse.ok(studyService.updateReport(id, request.getReportContent()));
    }

    /**
     * 提交报告
     */
    @PostMapping("/{id}/submit")
    public ApiResponse<StudyDTO> submitReport(
            @PathVariable Long id,
            @RequestParam String doctorName) {
        return ApiResponse.ok(studyService.submitReport(id, doctorName), "报告已提交");
    }

    @lombok.Data
    public static class ReportRequest {
        private String reportContent;
    }
}
