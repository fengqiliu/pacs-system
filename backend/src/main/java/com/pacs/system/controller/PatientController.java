package com.pacs.system.controller;

import com.pacs.system.dto.ApiResponse;
import com.pacs.system.dto.PatientDTO;
import com.pacs.system.entity.Patient;
import com.pacs.system.service.PatientService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

/**
 * 患者管理控制器
 */
@RestController
@RequestMapping("/patients")
@RequiredArgsConstructor
public class PatientController {

    private final PatientService patientService;

    /**
     * 分页查询患者列表
     */
    @GetMapping
    public ApiResponse<Page<PatientDTO>> getPatients(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(patientService.getPatients(page, size, keyword));
    }

    /**
     * 根据 ID 获取患者详情
     */
    @GetMapping("/{id}")
    public ApiResponse<PatientDTO> getPatient(@PathVariable Long id) {
        return ApiResponse.ok(patientService.getPatientById(id));
    }

    /**
     * 根据患者 ID 获取
     */
    @GetMapping("/pid/{patientId}")
    public ApiResponse<PatientDTO> getPatientByPatientId(@PathVariable String patientId) {
        return ApiResponse.ok(patientService.getPatientByPatientId(patientId));
    }

    /**
     * 创建或更新患者
     */
    @PostMapping
    public ApiResponse<PatientDTO> savePatient(@RequestBody Patient patient) {
        return ApiResponse.ok(patientService.savePatient(patient), "患者信息已保存");
    }

    /**
     * 删除患者
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deletePatient(@PathVariable Long id) {
        patientService.deletePatient(id);
        return ApiResponse.ok(null, "患者已删除");
    }
}
