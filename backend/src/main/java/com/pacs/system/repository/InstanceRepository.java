package com.pacs.system.repository;

import com.pacs.system.entity.Instance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 实例数据访问层
 */
@Repository
public interface InstanceRepository extends JpaRepository<Instance, Long> {

    /**
     * 根据 SOP UID 查找
     */
    Optional<Instance> findBySopInstanceUid(String sopInstanceUid);

    /**
     * 根据 Series UID 查找所有实例
     */
    List<Instance> findBySeriesInstanceUidOrderByInstanceNumber(String seriesInstanceUid);

    /**
     * 统计实例数量
     */
    long countBySeriesInstanceUid(String seriesInstanceUid);
}
