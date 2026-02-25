package com.pacs.system.repository;

import com.pacs.system.entity.Study;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 检查数据访问层
 */
@Repository
public interface StudyRepository extends JpaRepository<Study, Long> {

    /**
     * 根据 Study UID 查找
     */
    Optional<Study> findByStudyInstanceUid(String studyInstanceUid);

    /**
     * 根据患者 ID 查找所有检查
     */
    List<Study> findByPatientIdOrderByStudyDateDesc(String patientId);

    /**
     * 根据患者 ID 分页查找
     */
    Page<Study> findByPatientIdOrderByStudyDateDesc(String patientId, Pageable pageable);

    /**
     * 搜索检查
     */
    @Query("SELECT s FROM Study s WHERE " +
           "(:patientId IS NULL OR s.patientId LIKE %:patientId%) AND " +
           "(:patientName IS NULL OR s.patientName LIKE %:patientName%) AND " +
           "(:studyDate IS NULL OR s.studyDate = :studyDate) AND " +
           "(:modality IS NULL OR s.modalitiesInStudy LIKE %:modality%) AND " +
           "(:reportStatus IS NULL OR s.reportStatus = :reportStatus) AND " +
           "s.status = 0")
    Page<Study> searchStudies(
            @Param("patientId") String patientId,
            @Param("patientName") String patientName,
            @Param("studyDate") String studyDate,
            @Param("modality") String modality,
            @Param("reportStatus") Study.ReportStatus reportStatus,
            Pageable pageable);

    /**
     * 统计检查数量
     */
    long countByStatus(int status);

    /**
     * 按日期范围查询
     */
    @Query("SELECT s FROM Study s WHERE s.studyDate BETWEEN :startDate AND :endDate AND s.status = 0 ORDER BY s.studyDate DESC")
    Page<Study> findByDateRange(
            @Param("startDate") String startDate,
            @Param("endDate") String endDate,
            Pageable pageable);
}
