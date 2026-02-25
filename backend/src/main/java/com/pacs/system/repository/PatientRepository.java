package com.pacs.system.repository;

import com.pacs.system.entity.Patient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 患者数据访问层
 */
@Repository
public interface PatientRepository extends JpaRepository<Patient, Long> {

    /**
     * 根据患者 ID 查找
     */
    Optional<Patient> findByPatientId(String patientId);

    /**
     * 根据姓名查找
     */
    Page<Patient> findByPatientNameContaining(String patientName, Pageable pageable);

    /**
     * 搜索患者
     */
    @Query("SELECT p FROM Patient p WHERE " +
           "(:patientId IS NULL OR p.patientId LIKE %:patientId%) AND " +
           "(:patientName IS NULL OR p.patientName LIKE %:patientName%) AND " +
           "(:phone IS NULL OR p.phone LIKE %:phone%)")
    Page<Patient> searchPatients(
            @Param("patientId") String patientId,
            @Param("patientName") String patientName,
            @Param("phone") String phone,
            Pageable pageable);
}
