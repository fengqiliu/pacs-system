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
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 患者服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PatientService {

    private final PatientRepository patientRepository;
    private final StudyRepository studyRepository;

    /**
     * 分页查询患者列表
     */
    public Page<PatientDTO> getPatients(int page, int size, String keyword) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        
        Page<Patient> patientPage;
        if (StringUtils.hasText(keyword)) {
            patientPage = patientRepository.searchPatients(keyword, keyword, null, pageable);
        } else {
            patientPage = patientRepository.findAll(pageable);
        }

        return patientPage.map(this::convertToDTO);
    }

    /**
     * 根据 ID 获取患者详情
     */
    public PatientDTO getPatientById(Long id) {
        Patient patient = patientRepository.findById(id)
                .orElseThrow(() -> new BusinessException(SysErrorCode.PAT_NOT_FOUND));
        return convertToDTO(patient);
    }

    /**
     * 根据患者 ID 获取
     */
    public PatientDTO getPatientByPatientId(String patientId) {
        Patient patient = patientRepository.findByPatientId(patientId)
                .orElseThrow(() -> new BusinessException(SysErrorCode.PAT_NOT_FOUND));
        return convertToDTO(patient);
    }

    /**
     * 创建或更新患者
     */
    @Transactional
    public PatientDTO savePatient(Patient patient) {
        Patient saved = patientRepository.save(patient);
        log.info("患者已保存：{}", saved.getPatientId());
        return convertToDTO(saved);
    }

    /**
     * 删除患者
     */
    @Transactional
    public void deletePatient(Long id) {
        if (!patientRepository.existsById(id)) {
            throw new BusinessException(SysErrorCode.PAT_NOT_FOUND);
        }
        patientRepository.deleteById(id);
        log.info("患者已删除：{}", id);
    }

    /**
     * 转换为 DTO
     */
    private PatientDTO convertToDTO(Patient patient) {
        PatientDTO dto = new PatientDTO();
        dto.setId(patient.getId());
        dto.setPatientId(patient.getPatientId());
        dto.setPatientName(patient.getPatientName());
        dto.setPatientSex(patient.getPatientSex());
        dto.setPatientBirthDate(patient.getPatientBirthDate());
        dto.setPatientAge(patient.getPatientAge());
        dto.setPhone(patient.getPhone());
        dto.setAddress(patient.getAddress());

        // 统计检查数量
        long studyCount = studyRepository.findByPatientId(patient.getPatientId()).size();
        dto.setStudyCount(studyCount);

        return dto;
    }
}
